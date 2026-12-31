package pers.neige.dungeon.runtime.challenge;

import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import lombok.NonNull;
import lombok.val;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.runtime.item.DungeonItems;
import pers.neige.dungeon.runtime.item.ItemRules;
import pers.neige.engine.data.ItemMatcher;

/** 随玩法一起校验和发布。省略 policy 时沿用基础挑战的默认规则。 */
public record PlayPolicy(int capacity, int revives, long wipe, long reconnect, long cooldown, @Nullable ItemMatcher ticket, int amount,
                  @Nullable BiPredicate<Player, Launch> condition, ChallengeRules.@Nullable Reward revive,
                  @Nullable String price, boolean individual, @Nullable GameMode mode, @NonNull String reviveAt,
                  @Nullable ItemMatcher blockedItems, @NonNull Set<EntityType> blockedProjectiles, @NonNull Set<String> blockedCommands) {
    public static final @NonNull PlayPolicy DEFAULT = new PlayPolicy(0, 0, 0, 0, 0, null, 0, null, null,
            null, false, null, "spawn", null, Set.of(), Set.of());
    private static final @NonNull Set<String> NUMBERS = Set.of("max-instances", "revives", "wipe-seconds",
            "reconnect-seconds", "cooldown-seconds");

    public static @NonNull PlayPolicy read(@NonNull ConfigurationSection section, ChallengeRules.@NonNull Compiler compiler,
                                         @NonNull ItemRules items) {
        for (val key : section.getKeys(false)) {
            if (NUMBERS.contains(key)) {
                if (!section.isInt(key) || section.getInt(key) < 0) throw new IllegalArgumentException(key + " 需要非负整数");
            } else if (key.equals("revive-actions")) {
                if (!section.isList(key)) throw new IllegalArgumentException("revive-actions 需要动作列表");
            } else if (key.equals("continue-on-leave")) {
                if (!section.isBoolean(key)) throw new IllegalArgumentException(key + " 需要布尔值");
            } else if (key.equals("ticket") || key.equals("blocked-items")) {
                val node = section.getConfigurationSection(key);
                val keys = key.equals("ticket") ? Set.of("item-condition", "rule", "name", "amount") : Set.of("item-condition", "rule");
                if (node == null || !keys.containsAll(node.getKeys(false))) throw new IllegalArgumentException(key + " 物品规则配置节无效");
            } else if (Set.of("blocked-projectiles", "blocked-commands").contains(key)) {
                if (!section.isList(key) || section.getList(key).stream().anyMatch(v -> !(v instanceof String s) || s.isBlank()))
                    throw new IllegalArgumentException(key + " 需要字符串列表");
            } else if (!Set.of("entry-condition", "game-mode", "revive-at").contains(key)
                    || !section.isString(key) || section.getString(key).isBlank()) {
                throw new IllegalArgumentException("未知字段或无效文本 " + key);
            }
        }
        int revives = section.getInt("revives"), wipe = section.getInt("wipe-seconds");
        if (revives > 0 && wipe == 0) throw new IllegalArgumentException("有限复活需要正数 wipe-seconds");
        val ticket = section.getConfigurationSection("ticket");
        val blocked = section.getConfigurationSection("blocked-items");
        int amount = ticket == null ? 0 : ticket.getInt("amount");
        if (ticket != null) {
            if (!ticket.isInt("amount") || amount < 1 || amount > 64)
                throw new IllegalArgumentException("ticket.amount 需要 1 至 64 的整数");
            if (ticket.contains("name") && (!ticket.isString("name") || ticket.getString("name").isBlank()))
                throw new IllegalArgumentException("ticket.name 需要非空的显示名称");
        }
        val source = section.getString("entry-condition");
        val actions = section.getList("revive-actions", List.of());
        val condition = source == null ? null : compiler.admission(source);
        val mode = section.contains("game-mode") ? GameMode.valueOf(section.getString("game-mode")) : null;
        if (mode != null && mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE)
            throw new IllegalArgumentException("game-mode 仅支持 SURVIVAL 或 ADVENTURE");
        val at = section.getString("revive-at", "spawn");
        if (!Set.of("spawn", "checkpoint", "death").contains(at)) throw new IllegalArgumentException("revive-at 无效");
        val commands = Set.copyOf(section.getStringList("blocked-commands"));
        for (val cmd : commands) if (!cmd.matches("[a-z0-9_-]+") || cmd.equals("nd") || cmd.equals("neigedungeon"))
            throw new IllegalArgumentException("blocked-commands 需要小写命令根且必须保留离本入口");
        return new PlayPolicy(section.getInt("max-instances"), revives, wipe * 20L,
                section.getInt("reconnect-seconds") * 20L, section.getInt("cooldown-seconds") * 1000L,
                ticket == null ? null : items.single(ticket), amount,
                condition, actions.isEmpty() ? null : compiler.prepare(actions, "policy.revive-actions"),
                ticket == null ? null : ticket.getString("name", "门票"), section.getBoolean("continue-on-leave"), mode, at,
                blocked == null ? null : items.single(blocked),
                Set.copyOf(section.getStringList("blocked-projectiles").stream().map(EntityType::valueOf).toList()), commands);
    }

    public boolean permitted(@NonNull Player player, @NonNull Launch launch) {
        return condition == null || condition.test(player, launch);
    }

    public boolean blocks(@Nullable ItemStack stack) {
        return blockedItems != null && DungeonItems.test(stack, blockedItems);
    }

    /** 只读储物格。扣款时保留每个实际票叠的元数据，全部准备好后一次写入。 */
    public boolean tickets(@NonNull Player player, boolean debit) {
        if (ticket == null) return true;
        val receipts = new java.util.ArrayList<ItemStack>();
        val inventory = player.getInventory();
        val items = inventory.getStorageContents();
        int left = amount;
        for (int slot = 0; slot < items.length; slot++) {
            val item = items[slot];
            if (!DungeonItems.matches(item, ticket, 1, null)) continue;
            int used = Math.min(left, item.getAmount());
            if (debit) {
                val paid = item.clone();
                paid.setAmount(used);
                receipts.add(paid);
                items[slot] = item.clone();
                items[slot].setAmount(item.getAmount() - used);
                if (items[slot].getAmount() == 0) items[slot] = null;
            }
            left -= used;
            if (left == 0) {
                if (debit) {
                    val receipt = Recovery.encode(player, receipts);
                    inventory.setStorageContents(items);
                    Recovery.receipt(player, receipt);
                }
                return true;
            }
        }
        return false;
    }
}
