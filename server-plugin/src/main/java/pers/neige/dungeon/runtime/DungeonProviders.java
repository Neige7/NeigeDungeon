package pers.neige.dungeon.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.NonNull;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.api.ChallengeStatus;
import pers.neige.dungeon.runtime.encounter.EncounterPlan;

/** 所有注册、注销与回调都在主线程。提供者只能返回为本局新建的对象。 */
public final class DungeonProviders {
    @FunctionalInterface public interface Mob {
        @NonNull LivingEntity spawn(@NonNull String type, @NonNull Location at) throws Exception;
        default boolean supports(@NonNull String type) throws Exception { return true; }
    }

    /** 每组怪物创建一次快照。round 是该波次的轮次，玩法层数由关卡自己的 numbers 管理。 */
    public record WaveContext(@NonNull ChallengeStatus challenge, @NonNull String wave, int round,
                              @NonNull Map<String, Integer> numbers, @NonNull String argument) {
        public WaveContext {
            numbers = Map.copyOf(numbers);
        }
    }

    @FunctionalInterface public interface WaveMob extends Mob {
        @NonNull LivingEntity spawn(@NonNull String type, @NonNull Location at, @NonNull WaveContext context) throws Exception;
        default void validate(@NonNull String type, @NonNull String argument) {}
        @Override default @NonNull LivingEntity spawn(@NonNull String type, @NonNull Location at) {
            throw new IllegalStateException("生成怪物需要波次上下文");
        }
    }

    @FunctionalInterface public interface Display {
        @NonNull AutoCloseable show(@NonNull UUID instance, @NonNull Location at, @NonNull String content) throws Exception;
    }

    @FunctionalInterface public interface Variable {
        @NonNull String read(@NonNull Player player, @NonNull ChallengeStatus status, @NonNull String key);
        default boolean supports(@NonNull String key) { return true; }
    }

    @FunctionalInterface public interface Action {
        void execute(@NonNull ChallengeStatus challenge, @Nullable UUID actor, @NonNull String argument);

        /** 在主线程检查静态参数，缺省为空串。不得执行动作，非法参数用 IllegalArgumentException 说明原因。 */
        default void validate(@NonNull String argument) {}
    }

    @FunctionalInterface public interface Condition {
        boolean test(@NonNull ChallengeStatus challenge, @Nullable UUID actor);
    }

    @FunctionalInterface public interface Interaction {
        boolean accepts(@NonNull ChallengeStatus challenge, @NonNull UUID actor, @NonNull String device);
    }

    public interface Registration extends AutoCloseable {
        @Override void close();
    }

    private final @NonNull Map<String, Entry<?>> entries = new HashMap<>();
    private record Entry<T>(@NonNull Plugin owner, @NonNull T value, @NonNull String help, @NonNull Object identity,
                            @Nullable Plugin dependency) {
        boolean active() { return owner.isEnabled() && (dependency == null || dependency.isEnabled()); }
    }

    public @NonNull Registration action(@NonNull Plugin owner, @NonNull String name, @NonNull String help, @NonNull Action action) {
        return register("action", owner, name, action, help);
    }

    public @NonNull Registration condition(@NonNull Plugin owner, @NonNull String name, @NonNull String help, @NonNull Condition condition) {
        return register("condition", owner, name, condition, help);
    }

    public @NonNull Registration interaction(@NonNull Plugin owner, @NonNull String name, @NonNull String help, @NonNull Interaction interaction) {
        return register("interaction", owner, name, interaction, help);
    }

    public @NonNull Map<String, String> components() {
        check();
        val result = new java.util.TreeMap<String, String>();
        entries.forEach((key, entry) -> result.put(key, entry.owner.getName() + " " + entry.help));
        return java.util.Collections.unmodifiableMap(result);
    }

    public @NonNull Registration mob(@NonNull Plugin owner, @NonNull String name, @NonNull Mob provider) {
        return register("mob", owner, name, provider, "waves");
    }

    /** 生成器与负责登记实体的插件不同，任一停用时都需在登记服务关闭前回收怪物。 */
    public @NonNull Registration mob(@NonNull Plugin owner, @NonNull String name, @NonNull Mob provider,
                                      @NonNull Plugin dependency) {
        return register("mob", owner, name, provider, "waves", dependency);
    }

    public @NonNull Registration display(@NonNull Plugin owner, @NonNull String name, @NonNull Display provider) {
        return register("display", owner, name, provider, "displays");
    }

    public @NonNull Registration variable(@NonNull Plugin owner, @NonNull String name, @NonNull Variable provider) {
        return register("variable", owner, name, provider, "variables");
    }

    private static void check() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("副本提供者仅限主线程");
    }

    private @NonNull Registration register(@NonNull String kind, @NonNull Plugin owner, @NonNull String name, @NonNull Object value,
                                           @NonNull String help) {
        return register(kind, owner, name, value, help, null);
    }

    private @NonNull Registration register(@NonNull String kind, @NonNull Plugin owner, @NonNull String name, @NonNull Object value,
                                           @NonNull String help, @Nullable Plugin dependency) {
        check();
        val key = kind + ":" + name;
        if (help.isBlank() || help.length() > 256 || help.lines().count() != 1) throw new IllegalArgumentException("组件需要单行帮助");
        val entry = new Entry<>(owner, value, help, new Object(), dependency);
        if (!entry.active() || !name.matches("[a-z][a-z0-9_-]{0,47}")) throw new IllegalArgumentException("提供者不可用 " + name);
        if (entries.putIfAbsent(key, entry) != null) throw new IllegalArgumentException("重复提供者 " + key);
        return () -> {
            check();
            if (entries.get(key) == entry) entries.remove(key);
        };
    }

    @NonNull List<String> release(@NonNull Plugin plugin) {
        val mobs = new ArrayList<String>();
        entries.entrySet().removeIf(item -> {
            val entry = item.getValue();
            if (entry.owner != plugin && entry.dependency != plugin) return false;
            if (item.getKey().startsWith("mob:")) mobs.add(item.getKey());
            return true;
        });
        return mobs;
    }

    void clear() {
        entries.clear();
    }

    /** 一次绑定仅对当前注册有效，撤销后同名的新实现不得接管旧局。 */
    public final class Binding {
        // 排队和回收期间不持有已停用附属的对象或类加载器。
        private final @NonNull Map<String, Object> resolved = new HashMap<>();
        private boolean checked;

        void recheck() {
            checked = false;
        }

        @Nullable String validate(@NonNull EncounterPlan plan, boolean publishing) {
            val error = missing(plan.requirements());
            if (checked || error != null && !publishing) return error;
            // 缺少附属只告警，不能掩盖同一关卡中已注册组件的非法参数。
            for (val call : plan.componentCalls()) {
                if (!resolved.containsKey(call.provider())) continue;
                try {
                    if (call.type() == null) get(call.provider(), Action.class).validate(call.argument());
                    else if (get(call.provider(), Mob.class) instanceof WaveMob provider)
                        provider.validate(call.type(), call.argument());
                    else if (!call.argument().isEmpty()) throw new IllegalArgumentException("此怪物提供者不支持 argument");
                } catch (RuntimeException | LinkageError e) {
                    val reason = e instanceof IllegalArgumentException && e.getMessage() != null
                            ? e.getMessage() : e.getClass().getSimpleName();
                    val message = call.path() + " " + call.provider() + " 参数校验失败 " + reason;
                    if (publishing) throw new IllegalArgumentException(message, e);
                    return message;
                }
            }
            if (error != null) return error;
            String path = "";
            try {
                for (val entry : plan.waves.entrySet()) {
                    for (val pack : entry.getValue().packs()) {
                        if (pack.provider() == null) continue;
                        path = "waves." + entry.getKey() + ".type " + pack.type();
                        if (!get(pack.provider(), Mob.class).supports(pack.type())) return path + " 未注册";
                    }
                }
                for (val entry : plan.variables.entrySet()) {
                    val variable = entry.getValue();
                    path = "variables." + entry.getKey() + " " + variable.key();
                    if (!get(variable.provider(), Variable.class).supports(variable.key())) return path + " 未注册";
                }
            } catch (Exception | LinkageError e) {
                return path + " 校验错误 " + e.getClass().getSimpleName();
            }
            checked = true;
            return missing(plan.requirements());
        }

        /** 其它关卡的校验回调也可能撤销或替换先前检查的组件。 */
        void verifyComponents(@NonNull EncounterPlan plan) {
            for (val requirement : plan.requirements().entrySet()) {
                val key = requirement.getKey();
                val entry = entries.get(key);
                val identity = entry != null && entry.active() ? entry.identity : null;
                if (identity != resolved.get(key))
                    throw new IllegalArgumentException(requirement.getValue() + " 校验期间提供者已变化 " + key);
            }
        }

        private @Nullable String missing(@NonNull Map<String, String> requirements) {
            String problem = null;
            for (val requirement : requirements.entrySet()) {
                val key = requirement.getKey();
                val entry = entries.get(key);
                if (entry != null && entry.active()) {
                    val identity = resolved.putIfAbsent(key, entry.identity);
                    if (identity == null || identity == entry.identity) continue;
                }
                if (problem == null) problem = requirement.getValue() + " 缺少或已撤销提供者 " + key;
                if (checked) break;
            }
            return problem;
        }

        public @NonNull <T> T get(@NonNull String key, @NonNull Class<T> type) {
            val entry = entries.get(key);
            if (entry == null || entry.identity != resolved.get(key) || !entry.active()) throw new IllegalStateException("提供者失效 " + key);
            return type.cast(entry.value);
        }
    }
}
