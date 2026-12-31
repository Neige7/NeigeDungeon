package pers.neige.dungeon.runtime.encounter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.runtime.DungeonProviders;
import pers.neige.dungeon.runtime.DungeonService;

/** 轮次在最后一条死亡结算或主动清除后才释放。显示名和历史仇恨都不作为击杀凭证。 */
@RequiredArgsConstructor
final class EncounterCombat {
    private record Owned(@NonNull String wave, EncounterPlan.@NonNull Pack pack, @NonNull LivingEntity entity) {}
    private record Death(@NonNull UUID victim, @Nullable UUID attacker, @NonNull String cause, @Nullable Owned mob) {}
    private final @NonNull Encounter game;
    private final @NonNull Map<UUID, Owned> owned = new HashMap<>();
    private final @NonNull List<Death> deaths = new ArrayList<>();
    private final @NonNull Map<String, Integer> remaining = new HashMap<>(), rounds = new HashMap<>(),
            kills = new HashMap<>(), roundKills = new HashMap<>(), clears = new HashMap<>(), totals = new HashMap<>(), zones = new HashMap<>();
    private final @NonNull Map<UUID, Map<String, Integer>> personal = new HashMap<>();
    private final @NonNull Set<String> cleared = new HashSet<>(), triggered = new HashSet<>();
    private @Nullable Death current;

    @Nullable String variable(@NonNull Player player, @NonNull String kind, @NonNull String name) {
        if (kind.equals("entities")) return game.plan.zones.containsKey(name) ? zones.getOrDefault(name, 0).toString() : null;
        if (kind.equals("mob") || kind.equals("personal")) {
            if (!totals.containsKey(name)) return null;
            return (kind.equals("mob") ? totals : personal.getOrDefault(player.getUniqueId(), Map.of())).getOrDefault(name, 0).toString();
        }
        if (!game.plan.waves.containsKey(name)) return null;
        return switch (kind) {
            case "kills" -> kills.getOrDefault(name, 0).toString();
            case "roundkills" -> roundKills.getOrDefault(name, 0).toString();
            case "round" -> rounds.getOrDefault(name, 0).toString();
            case "clears" -> clears.getOrDefault(name, 0).toString();
            case "remaining" -> remaining.getOrDefault(name, 0).toString();
            case "cleared" -> Boolean.toString(cleared.contains(name));
            default -> null;
        };
    }

    void bind(@NonNull Map<String, Object> data, @Nullable Player player) {
        data.put("kills", Map.copyOf(kills));
        data.put("roundKills", Map.copyOf(roundKills));
        data.put("rounds", Map.copyOf(rounds));
        data.put("clears", Map.copyOf(clears));
        data.put("remaining", Map.copyOf(remaining));
        data.put("mobKills", Map.copyOf(totals));
        data.put("playerKills", player == null ? Map.of() : playerKills(player.getUniqueId()));
        data.put("cleared", Set.copyOf(cleared));
        data.put("entityCounts", Map.copyOf(zones));
        if (current != null) {
            data.put("victimId", current.victim.toString());
            data.put("attackerId", current.attacker == null ? "" : current.attacker.toString());
            data.put("deathCause", current.cause);
            data.put("mobId", current.mob == null ? "" : current.mob.pack.type());
            data.put("waveId", current.mob == null ? "" : current.mob.wave);
        }
    }

    @NonNull Map<String, Integer> playerKills(@NonNull UUID player) {
        return Map.copyOf(personal.getOrDefault(player, Map.of()));
    }

    void spawn(@NonNull String name, boolean repeat) {
        if (rounds.containsKey(name) && (!repeat || remaining.get(name) != 0)) return;
        val wave = game.plan.waves.get(name);
        rounds.merge(name, 1, Integer::sum);
        cleared.remove(name);
        kills.putIfAbsent(name, 0);
        roundKills.put(name, 0);
        remaining.put(name, wave.size());
        for (val pack : wave.packs()) {
            totals.putIfAbsent(pack.type(), 0);
            DungeonProviders.WaveContext context = null;
            val candidates = new ArrayList<>(pack.positions());
            if (pack.amount() < candidates.size()) Collections.shuffle(candidates);
            int needed = pack.amount();
            for (val pos : candidates) {
                val at = pos.center(game.world);
                if (!DungeonService.safe(at)) continue;
                if (pack.amount() < candidates.size() && !game.world.getNearbyEntities(at.clone().add(0, 1, 0),
                        0.45, 0.99, 0.45, e -> e instanceof LivingEntity && !e.isDead()).isEmpty()) continue;
                final LivingEntity entity;
                try {
                    val provider = pack.provider() == null ? null : game.providers.get(pack.provider(), DungeonProviders.Mob.class);
                    if (provider instanceof DungeonProviders.WaveMob custom) {
                        if (context == null) context = game.spawning(name, rounds.get(name), pack);
                        entity = custom.spawn(pack.type(), at, context);
                    } else entity = provider == null ? (LivingEntity) game.world.spawnEntity(at, EntityType.valueOf(pack.type()))
                            : provider.spawn(pack.type(), at);
                } catch (Exception | LinkageError e) {
                    throw new IllegalStateException("waves." + name + ".type 生成失败 " + pack.type(), e);
                }
                if (entity == null || entity instanceof Player || !entity.isValid() || entity.getWorld() != game.world
                        || owned.putIfAbsent(entity.getUniqueId(), new Owned(name, pack, entity)) != null)
                    throw new IllegalStateException("waves." + name + ".type 非法或重复实体 " + pack.type());
                if (game.ending()) return;
                entity.setCustomName(pack.name());
                entity.setCustomNameVisible(true);
                entity.setRemoveWhenFarAway(false);
                entity.setCanPickupItems(false);
                if (pack.health() != null) {
                    entity.setMaxHealth(pack.health());
                    entity.setHealth(pack.health());
                }
                if (--needed == 0) break;
            }
            if (needed != 0) throw new IllegalStateException("waves." + name + ".positions 安全位置不足");
        }
    }

    boolean owns(@NonNull UUID id) {
        return owned.containsKey(id);
    }

    boolean empty() {
        return owned.isEmpty() && deaths.isEmpty();
    }

    void died(@NonNull LivingEntity entity) {
        if (game.ending()) return;
        val id = entity.getUniqueId();
        val mob = owned.remove(id);
        if (mob == null && (!(entity instanceof Player) || !game.members.contains(id))) return;
        val damage = entity.getLastDamageCause();
        UUID attacker = null;
        if (damage instanceof EntityDamageByEntityEvent hit) {
            val source = hit.getDamager() instanceof Projectile shot ? shot.getShooter() : hit.getDamager();
            if (source instanceof LivingEntity living && living.getWorld() == game.world) attacker = living.getUniqueId();
        }
        deaths.add(new Death(id, attacker, damage == null ? "UNKNOWN" : damage.getCause().name(), mob));
    }

    void advance() {
        if (!deaths.isEmpty()) {
            val batch = List.copyOf(deaths);
            deaths.clear();
            for (val death : batch) {
                current = death;
                try {
                    if (death.mob == null) game.fire("player-death", Bukkit.getPlayer(death.victim));
                    else settle(death);
                } finally {
                    current = null;
                }
            }
            // 同一批的死亡都已经发生。终局后 fire 不再执行剧情，仍需把击杀、剩余数和清波计入结算。
            if (game.ending()) return;
        }
        for (val mob : owned.values()) {
            if (!mob.entity.isValid() || mob.entity.getWorld() != game.world)
                throw new IllegalStateException("波次实体异常消失 " + mob.wave + " " + mob.entity.getUniqueId());
        }
        game.plan.zones.forEach(this::zone);
    }

    /** nd-end 已锁定结局，处理当前动作又同步造成的死亡。此时不能再入队或派发剧情。 */
    void finishDeaths() {
        for (val death : deaths) if (death.mob != null) settle(death);
        deaths.clear();
    }

    private void settle(@NonNull Death death) {
        val wave = death.mob.wave;
        val type = death.mob.pack.type();
        val killer = death.attacker != null && game.members.contains(death.attacker) ? Bukkit.getPlayer(death.attacker) : null;
        kills.merge(wave, 1, Integer::sum);
        roundKills.merge(wave, 1, Integer::sum);
        totals.merge(type, 1, Integer::sum);
        if (killer != null) {
            personal.computeIfAbsent(death.attacker, k -> new HashMap<>()).merge(type, 1, Integer::sum);
            game.fire("slay " + wave, killer);
        }
        game.fire("death " + wave, killer);
        val legacy = killer == null ? game.leader() : killer;
        game.fire("kill " + wave, legacy);
        release(wave, legacy);
    }

    private void release(@NonNull String wave, @Nullable Player actor) {
        if (remaining.merge(wave, -1, Integer::sum) != 0) return;
        if (roundKills.get(wave) == game.plan.waves.get(wave).size()) {
            cleared.add(wave);
            clears.merge(wave, 1, Integer::sum);
            game.fire("clear " + wave, actor);
        } else game.fire("drained " + wave, actor);
    }

    private void zone(@NonNull String id, EncounterPlan.@NonNull Zone zone) {
        if (game.ending()) return;
        List<Owned> matches = null;
        int count = 0;
        for (val mob : owned.values()) {
            if (zone.wave() != null && !mob.wave.equals(zone.wave()) || zone.type() != null && !mob.pack.type().equals(zone.type())
                    || !zone.area().contains(mob.entity.getLocation())) continue;
            count++;
            if (zone.remove()) {
                if (matches == null) matches = new ArrayList<>();
                matches.add(mob);
            }
        }
        zones.put(id, count);
        if (count < zone.minimum()) {
            triggered.remove(id);
            return;
        }
        if (triggered.contains(id) || !zone.script().accepts(game, null) || game.ending()) return;
        triggered.add(id);
        if (matches != null) {
            for (val mob : matches) {
                if (!owned.remove(mob.entity.getUniqueId(), mob)) continue;
                mob.entity.remove();
                release(mob.wave, null);
                if (game.ending()) return;
            }
            triggered.remove(id);
        }
        zone.script().effect().run(game, null);
    }

    void stop() {
        deaths.clear();
    }

    void remove(@Nullable String provider) {
        for (val mob : List.copyOf(owned.values())) {
            if (provider == null || provider.equals(mob.pack.provider())) {
                owned.remove(mob.entity.getUniqueId());
                mob.entity.remove();
            }
        }
    }
}
