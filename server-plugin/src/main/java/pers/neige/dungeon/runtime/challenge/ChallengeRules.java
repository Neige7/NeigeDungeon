package pers.neige.dungeon.runtime.challenge;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import lombok.NonNull;
import lombok.val;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.config.Template;
import pers.neige.dungeon.runtime.encounter.EncounterPlan;
import pers.neige.dungeon.runtime.item.ItemRules;

/** 发布时一次校验和编译，已领取的挑战保留原规则。 */
public record ChallengeRules(@NonNull String map, int min, int max, long ticks, int x, int y, int z, int experience,
                      @Nullable Reward actions, @Nullable EncounterPlan encounter, @NonNull PlayPolicy policy) {
    private static final @NonNull Set<String> INTEGERS = Set.of("min-players", "max-players", "timeout-seconds",
            "finish-x", "finish-y", "finish-z", "reward-experience");

    public interface Compiler {
        default void onMain(@NonNull Runnable validation) { validation.run(); }
        @NonNull Reward prepare(@NonNull List<?> actions);
        default @NonNull Reward prepare(@NonNull List<?> actions, @NonNull String path) { return prepare(actions); }
        @NonNull BiPredicate<Player, Launch> admission(@NonNull String source);
        EncounterPlan.@NonNull Test condition(@NonNull String source);
        EncounterPlan.@NonNull Effect actions(@NonNull List<String> definitions);
    }

    @FunctionalInterface public interface Reward {
        @NonNull CompletableFuture<Void> give(@NonNull Player player, @NonNull Launch launch, @NonNull UUID instance);

        default @NonNull CompletableFuture<Void> give(@NonNull Player player, @NonNull Launch launch, @NonNull UUID instance,
                                                        @NonNull Map<String, Object> progress) {
            return give(player, launch, instance);
        }

        /** 保留原三参数奖励和调用方，支持战绩的动作只需实现四参数方法。 */
        @FunctionalInterface interface WithProgress extends Reward {
            @Override default @NonNull CompletableFuture<Void> give(@NonNull Player player, @NonNull Launch launch, @NonNull UUID instance) {
                return give(player, launch, instance, Map.of());
            }

            @Override @NonNull CompletableFuture<Void> give(@NonNull Player player, @NonNull Launch launch, @NonNull UUID instance,
                                                             @NonNull Map<String, Object> progress);
        }
    }

    public static @NonNull ChallengeRules read(@NonNull Template template, @NonNull ConfigurationSection root,
                                        @NonNull Compiler compiler, @Nullable EncounterPlan encounter, @NonNull ItemRules items) {
        val section = EncounterPlan.section(root, "challenge");
        final PlayPolicy policy;
        try {
            policy = root.contains("policy") ? PlayPolicy.read(EncounterPlan.section(root, "policy"), compiler, items) : PlayPolicy.DEFAULT;
        } catch (IllegalArgumentException e) {
            if (e.getMessage() != null && e.getMessage().startsWith("policy.")) throw e;
            throw new IllegalArgumentException("policy " + e.getMessage(), e);
        }
        if (encounter != null && encounter.usesLocalItems() && policy.mode() == null)
            throw new IllegalArgumentException("使用局内物品需要 policy.game-mode");
        for (val key : section.getKeys(false)) {
            if (key.equals("reward-actions")) {
                if (!section.isList(key)) throw new IllegalArgumentException(key + " 需要动作列表");
            } else if (!INTEGERS.contains(key) || !section.isInt(key)) {
                throw new IllegalArgumentException("未知字段或非整数 " + key);
            }
        }
        for (val key : List.of("finish-x", "finish-y", "finish-z", "timeout-seconds")) {
            if (!section.isInt(key)) throw new IllegalArgumentException("缺少整数 " + key);
        }
        int min = section.getInt("min-players", 1), max = section.getInt("max-players", 4);
        int seconds = section.getInt("timeout-seconds"), xp = section.getInt("reward-experience", 0);
        int x = section.getInt("finish-x"), y = section.getInt("finish-y"), z = section.getInt("finish-z");
        if (min < 1 || max < min) throw new IllegalArgumentException("需要 1 ≤ min-players ≤ max-players");
        if (seconds < 1) throw new IllegalArgumentException("timeout-seconds 必须大于零");
        if (xp < 0) throw new IllegalArgumentException("reward-experience 不能小于零");
        if (!template.contains(x >> 4, z >> 4) || y < -63 || y > 318
                || (encounter == null ? x == template.x() && y == template.y() && z == template.z()
                : encounter.spawn.equals(new EncounterPlan.Point(x, y, z)))) {
            throw new IllegalArgumentException("finish-x/y/z 超出地图或与出生点重合");
        }
        val list = section.getList("reward-actions", List.of());
        return new ChallengeRules(template.id(), min, max, seconds * 20L, x, y, z, xp,
                list.isEmpty() ? null : compiler.prepare(list, "challenge.reward-actions"), encounter, policy);
    }

    public boolean reached(@NonNull Location location) {
        return location.getBlockX() == x && location.getBlockY() == y && location.getBlockZ() == z;
    }
}
