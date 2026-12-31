package pers.neige.dungeon.integration.neigeitems;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import javax.script.Compilable;
import javax.script.CompiledScript;
import javax.script.ScriptEngine;
import javax.script.ScriptException;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.runtime.challenge.ChallengeRules;
import pers.neige.dungeon.runtime.challenge.Launch;
import pers.neige.dungeon.runtime.encounter.EncounterPlan;
import pers.neige.neigeitems.action.ScriptWithSource;
import pers.neige.neigeitems.manager.HookerManager;

/** 仅服务一个待发布版本。后台不执行脚本，也不创建会注册全局动作的第二个管理器。 */
@RequiredArgsConstructor
public final class ReloadCompiler implements ChallengeRules.Compiler {
    /** 一组脚本只绑定一个已初始化的环境。缓存只保留该环境上一次成功编译的源码。 */
    public record Scripts(@NonNull ScriptEngine engine, @NonNull Map<String, ScriptWithSource> code) {}

    private final @NonNull NeigeRewards manager;
    private final @Nullable Scripts idle;
    private final @NonNull Map<String, ScriptWithSource> scripts = new HashMap<>();
    private final @NonNull List<Runnable> checks = new ArrayList<>();
    private @Nullable CompiledScript library;

    private static @NonNull ScriptEngine engine(@NonNull NeigeRewards manager) {
        val engine = HookerManager.INSTANCE.getNashornHooker().getGlobalEngine();
        engine.put("plugin", manager.getPlugin());
        engine.put("manager", manager);
        return engine;
    }

    /** 启用时准备空闲环境，编辑条件时不必重复初始化脚本库。 */
    public static @NonNull Scripts standby(@NonNull NeigeRewards manager) {
        val engine = engine(manager);
        try {
            engine.eval(manager.library);
            return new Scripts(engine, Map.of());
        } catch (ScriptException e) {
            throw new IllegalStateException("无法初始化 NeigeItems 脚本库", e);
        }
    }

    private @NonNull ScriptWithSource script(@NonNull String source) {
        return scripts.computeIfAbsent(source, key -> {
            try {
                if (idle != null) {
                    val cached = idle.code.get(key);
                    return cached != null ? cached : ScriptWithSource.compile((Compilable) idle.engine, key);
                }
                if (library == null) {
                    library = ((Compilable) engine(manager)).compile(manager.library);
                }
                return ScriptWithSource.compile((Compilable) library.getEngine(), key);
            } catch (ScriptException e) {
                throw new IllegalArgumentException("条件编译失败", e);
            }
        });
    }

    @Override public @NonNull BiPredicate<Player, Launch> admission(@NonNull String source) {
        return manager.admission(script(source));
    }

    @Override public EncounterPlan.@NonNull Test condition(@NonNull String source) {
        return manager.condition(script(source));
    }

    @Override public EncounterPlan.@NonNull Effect actions(@NonNull List<String> definitions) {
        // 局内动作仅构造 RawStringAction，实际处理器在执行时解析。
        return manager.actions(definitions);
    }

    @Override public ChallengeRules.@NonNull Reward prepare(@NonNull List<?> definitions) {
        return prepare(definitions, "challenge.reward-actions");
    }

    @Override public ChallengeRules.@NonNull Reward prepare(@NonNull List<?> definitions, @NonNull String path) {
        // 任意复合奖励可能调用附属的动作解析器，交回主线程绑定。
        val target = new ChallengeRules.Reward[1];
        onMain(() -> target[0] = manager.prepare(definitions, path));
        return (ChallengeRules.Reward.WithProgress) (player, launch, instance, progress) ->
                target[0].give(player, launch, instance, progress);
    }

    @Override public void onMain(@NonNull Runnable validation) {
        checks.add(validation);
    }

    public @NonNull List<Runnable> takeChecks() {
        val result = List.copyOf(checks);
        checks.clear();
        return result;
    }

    public @Nullable Scripts bind() {
        if (scripts.isEmpty()) return null;
        if (library != null) {
            try {
                // NeigeItems 的 lib.js 在初始化时访问 Bukkit，必须在主线程执行。
                library.eval();
            } catch (ScriptException e) {
                throw new IllegalStateException("无法初始化 NeigeItems 脚本库", e);
            }
        }
        return new Scripts(library != null ? library.getEngine() : idle.engine, Map.copyOf(scripts));
    }
}
