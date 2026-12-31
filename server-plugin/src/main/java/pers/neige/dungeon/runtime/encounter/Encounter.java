package pers.neige.dungeon.runtime.encounter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.NonNull;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.Dungeon;
import pers.neige.dungeon.api.ChallengeStatus;
import pers.neige.dungeon.api.event.DungeonTriggerEvent;
import pers.neige.dungeon.integration.neigeitems.Messages;
import pers.neige.dungeon.runtime.DungeonProviders;
import pers.neige.dungeon.runtime.challenge.Launch;

/** 每局只绑定一个世界。事件先收集，主线程在全员和时限复核后推进。 */
public final class Encounter {
    public interface Controls {
        void apply(@NonNull String op, @NonNull String value, @Nullable Player actor);
    }
    private record Timer(long start, @Nullable UUID actor) {}
    public enum Outcome { SUCCESS, NO_REWARD, FAILURE }

    public final @NonNull EncounterPlan plan;
    final @NonNull Messages messages;
    private final @NonNull Dungeon dungeon;
    private final @NonNull Launch launch;
    final @NonNull List<UUID> members;
    final @NonNull World world;
    final DungeonProviders.@NonNull Binding providers;
    final @NonNull EncounterCombat combat = new EncounterCombat(this);
    public final @NonNull EncounterInputs inputs;
    private final @NonNull Controls controls;
    private final @NonNull java.util.function.Supplier<ChallengeStatus> status;
    private final @NonNull Map<String, AutoCloseable> displays = new HashMap<>();
    private final @NonNull Map<UUID, DungeonGuide> targets = new HashMap<>();
    private boolean reading;
    private final @NonNull Map<String, Integer> numbers;
    private @Nullable Map<String, Integer> frozenNumbers;
    private final @NonNull Set<UUID> rejoins = new LinkedHashSet<>();
    private final @NonNull Map<String, List<String>> lists = new HashMap<>();
    private final @NonNull Map<String, Set<UUID>> inside = new LinkedHashMap<>();
    private final @NonNull Map<String, Integer> counts = new HashMap<>();
    private final @NonNull Map<UUID, EncounterPlan.Point> locations = new LinkedHashMap<>();
    private final @NonNull Location position = new Location(null, 0, 0, 0);
    private final @NonNull Set<UUID> moved = new HashSet<>();
    private boolean changed;
    private final @NonNull Set<String> fired = new HashSet<>();
    private final @NonNull Map<String, Map<Block, BlockData>> doors = new HashMap<>();
    private final @NonNull Map<String, Timer> timers = new LinkedHashMap<>();
    private long tick;
    private boolean stopped;
    private int budget = EncounterPlan.ACTION_BUDGET;
    private @Nullable Outcome outcome;

    public Encounter(@NonNull EncounterPlan plan, @NonNull Dungeon dungeon, @NonNull Launch launch, @NonNull List<UUID> members,
              DungeonProviders.@NonNull Binding providers, @NonNull Messages messages, @NonNull java.util.function.Supplier<ChallengeStatus> status,
              @NonNull java.util.function.BooleanSupplier accepting, @NonNull Controls controls) {
        this.controls = controls;
        inputs = new EncounterInputs(this, accepting);
        this.providers = providers;
        this.messages = messages;
        this.status = status;
        this.plan = plan;
        this.dungeon = dungeon;
        this.launch = launch;
        this.members = members;
        world = dungeon.world();
        numbers = new HashMap<>(plan.numbers);
        plan.lists.forEach((key, values) -> lists.put(key, new ArrayList<>(values)));
        for (val region : plan.thresholds.keySet()) inside.put(region, new HashSet<>());
    }

    public @Nullable String variable(@NonNull Player player, @NonNull String key) {
        if (key.equals("tick")) return Long.toString(tick);
        if (key.equals("script_outcome")) return outcome == null ? null : outcome.name();
        int split = key.indexOf('_');
        if (split < 0) return null;
        val name = key.substring(split + 1);
        return switch (key.substring(0, split)) {
            case "number" -> numbers.containsKey(name) ? numbers.get(name).toString() : null;
            case "list" -> lists.containsKey(name) ? String.join(",", lists.get(name)) : null;
            case "area" -> counts.containsKey(name) ? counts.get(name).toString() : null;
            case "timer" -> timers.containsKey(name) ? Long.toString(tick - timers.get(name).start) : null;
            case "var" -> plan.variables.containsKey(name) && !reading ? read(player, name) : null;
            default -> combat.variable(player, key.substring(0, split), name);
        };
    }

    private @NonNull String read(@NonNull Player player, @NonNull String name) {
        val entry = plan.variables.get(name);
        reading = true;
        try {
            return java.util.Objects.requireNonNull(providers.get(entry.provider(), DungeonProviders.Variable.class)
                    .read(player, status.get(), entry.key()));
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalStateException("variables." + name + " 读取失败", e);
        } finally {
            reading = false;
        }
    }

    /** 结算只冻结本局数据，不触发外部变量读取或条件回调。 */
    public @NonNull Map<UUID, Map<String, Object>> progress(@NonNull List<UUID> roster, @NonNull Set<UUID> down) {
        val result = new HashMap<UUID, Map<String, Object>>();
        val data = new HashMap<String, Object>();
        bindProgress(data, null);
        // 全队共用已冻结的计数和列表。每人只替换自己的击杀表，不读取任何附属变量。
        for (val id : roster) {
            if (down.contains(id)) continue;
            data.put("playerKills", combat.playerKills(id));
            result.put(id, Map.copyOf(data));
        }
        return Map.copyOf(result);
    }

    /** 两次计数变更之间，脚本、波次和附属可共享同一份不可变快照。 */
    public @NonNull Map<String, Integer> numbers() {
        if (frozenNumbers == null) frozenNumbers = Map.copyOf(numbers);
        return frozenNumbers;
    }

    private void bindProgress(@NonNull Map<String, Object> data, @Nullable Player player) {
        data.put("tick", tick);
        data.put("numbers", numbers());
        val copy = new HashMap<String, List<String>>();
        lists.forEach((key, values) -> copy.put(key, List.copyOf(values)));
        data.put("lists", Map.copyOf(copy));
        data.put("memberCount", members.size());
        combat.bind(data, player);
    }

    public @NonNull Map<String, Object> parameters(@Nullable Player player) {
        val data = launch.bindings();
        data.put("dungeonId", dungeon.id().toString());
        data.put("timers", Set.copyOf(timers.keySet()));
        data.put("areaCounts", Map.copyOf(counts));
        bindProgress(data, player);
        if (plan.componentTests) {
            data.put("checks", (java.util.function.Predicate<String>) name -> !ending() && Bukkit.isPrimaryThread()
                    && providers.get("condition:" + name, DungeonProviders.Condition.class)
                    .test(status.get(), player == null ? null : player.getUniqueId()));
        }
        if (player != null && !plan.variables.isEmpty()) {
            val values = new HashMap<String, String>();
            for (val name : plan.variables.keySet()) values.put(name, read(player, name));
            data.put("variables", Map.copyOf(values));
        } else data.put("variables", Map.of());
        return data;
    }

    public void start() {
        inputs.protectContainers();
        sample();
        fire("start", leader());
        if (!ending()) regions();
    }

    @NonNull UUID dungeonId() {
        return dungeon.id();
    }

    DungeonProviders.@NonNull WaveContext spawning(@NonNull String wave, int round, EncounterPlan.@NonNull Pack pack) {
        return new DungeonProviders.WaveContext(status.get(), wave, round, numbers(), plan.argument(pack));
    }

    public void rejoined(@NonNull UUID id) {
        if (!ending() && plan.events.containsKey("rejoin")) rejoins.add(id);
    }

    public void departed(@NonNull UUID id) {
        rejoins.remove(id);
        locations.remove(id);
        rosterChanged = true;
    }

    private boolean rosterChanged;

    public @Nullable Outcome outcome() {
        return outcome;
    }

    public boolean ending() {
        return stopped || outcome != null;
    }

    void consume(int cost) {
        budget -= cost;
        if (budget < 0) throw new IllegalStateException("单局单刻动作展开超过 " + EncounterPlan.ACTION_BUDGET);
    }

    @NonNull Player leader() {
        return Bukkit.getPlayer(members.get(0));
    }

    private void sample() {
        if (plan.regions.isEmpty()) return;
        // 剧情按方块坐标判定。每刻仍复核全员资格，只有跨格、离场或复活才重新统计。
        changed = rosterChanged || counts.isEmpty();
        moved.clear();
        for (val id : members) {
            val player = Bukkit.getPlayer(id);
            if (!eligible(player)) {
                if (locations.remove(id) != null) changed = true;
                continue;
            }
            player.getLocation(position);
            int x = position.getBlockX(), y = position.getBlockY(), z = position.getBlockZ();
            val prior = locations.get(id);
            if (prior != null) {
                if (x == prior.x() && y == prior.y() && z == prior.z()) continue;
                moved.add(id);
            }
            locations.put(id, new EncounterPlan.Point(x, y, z));
            changed = true;
        }
        if (!changed) return;
        plan.regions.forEach((name, box) -> {
            int count = 0;
            for (val at : locations.values()) if (box.contains(at)) count++;
            counts.put(name, count);
        });
    }

    private void regions() {
        if (inside.isEmpty()) {
            rosterChanged = false;
            return;
        }
        for (val entry : inside.entrySet()) {
            val region = entry.getKey();
            val seen = entry.getValue();
            int before = seen.size(), now = counts.get(region);
            if (rosterChanged) seen.retainAll(members);
            if (changed) for (val id : members) {
                if (ending()) return;
                val at = locations.get(id);
                if (at == null) {
                    seen.remove(id);
                    continue;
                }
                val player = Bukkit.getPlayer(id);
                if (plan.regions.get(region).contains(at)) {
                    if (seen.add(id)) fire("enter " + region, player);
                    if (moved.contains(id)) fire("walk " + region, player);
                } else if (seen.remove(id)) fire("exit " + region, player);
            }
            if ((rosterChanged || before != members.size()) && now == members.size()) fire("gather " + region, leader());
            for (val event : plan.thresholds.get(region)) {
                int n = event.threshold();
                if (before < n && now >= n && event.on().startsWith("reach ")
                        || before >= n && now < n && event.on().startsWith("below ")
                        || now >= n && event.on().startsWith("stay ")) dispatch(event, null);
            }
        }
        rosterChanged = false;
    }

    public void advance() {
        if (ending()) return;
        budget = EncounterPlan.ACTION_BUDGET;
        tick++;
        sample();
        // 玩家全部归位后再派发。先于清波、区域和口令，避免已进入下一层才补发上一层的效果。
        if (!rejoins.isEmpty()) {
            for (val id : List.copyOf(rejoins)) {
                if (!rejoins.remove(id)) continue;
                val player = Bukkit.getPlayer(id);
                for (val event : plan.events.get("rejoin")) {
                    if (!eligible(player)) break;
                    dispatch(event, player);
                    if (!inputs.active()) return;
                }
            }
        }
        combat.advance();
        if (ending()) return;
        regions();
        if (!ending()) inputs.advance(tick);
        if (!ending() && !targets.isEmpty()) {
            for (val handle : List.copyOf(displays.values())) {
                if (ending()) return;
                if (handle instanceof DungeonGuide guide) guide.advance(tick);
            }
        }
        if (ending() || timers.isEmpty()) return;
        for (val id : List.copyOf(timers.keySet())) {
            val timer = timers.get(id);
            if (timer == null || timer.start == tick) continue;
            val timeline = plan.timelines.get(id);
            val steps = timeline.steps();
            long age = tick - timer.start;
            for (val step : steps) {
                if (step.tick() > age || timers.get(id) != timer) break;
                if (timeline.cycle() ? age % step.tick() != 0 : step.tick() != age) continue;
                val actor = timer.actor == null ? null : Bukkit.getPlayer(timer.actor);
                if (!timeline.cycle() && step == steps.get(steps.size() - 1)) timers.remove(id);
                step.script().execute(this, eligible(actor) ? actor : null);
                if (ending()) return;
            }
        }
    }

    public boolean ready(@NonNull Player player) {
        return !ending() && combat.empty() && plan.finish.check(this, player);
    }

    void fire(@NonNull String key, @Nullable Player actor) {
        for (val event : plan.events.getOrDefault(key, List.of())) {
            if (ending()) return;
            dispatch(event, actor);
        }
    }

    private void dispatch(EncounterPlan.@NonNull Trigger event, @Nullable Player actor) {
        if (ending() || event.once() && fired.contains(event.id())) return;
        val script = event.script();
        boolean matched = script.test().check(this, actor);
        val branch = matched ? script.effect() : script.otherwise();
        if (branch == null || ending()) return;
        if (event.once()) fired.add(event.id());
        branch.run(this, actor);
        signal(matched ? DungeonTriggerEvent.Kind.MATCHED : DungeonTriggerEvent.Kind.OTHERWISE, event.id(), actor);
    }

    void signal(DungeonTriggerEvent.@NonNull Kind kind, @NonNull String id, @Nullable Player actor) {
        Bukkit.getPluginManager().callEvent(new DungeonTriggerEvent(kind, status.get(), id, actor == null ? null : actor.getUniqueId()));
    }

    boolean accepts(@NonNull String device, @NonNull Player player) {
        val key = plan.interactions.get(device);
        return key == null || providers.get(key, DungeonProviders.Interaction.class).accepts(status.get(), player.getUniqueId(), device);
    }

    boolean interact(@NonNull org.bukkit.event.player.PlayerInteractEntityEvent event) {
        val guide = targets.get(event.getRightClicked().getUniqueId());
        if (guide == null) return false;
        if (!event.isCancelled() && event.getHand() == org.bukkit.inventory.EquipmentSlot.HAND)
            guide.click(event.getPlayer(), event.getRightClicked());
        return true;
    }

    public boolean eligible(@Nullable Player player) {
        return player != null && player.isOnline() && player.getWorld() == world && !player.isDead()
                && player.getGameMode() != GameMode.SPECTATOR && members.contains(player.getUniqueId());
    }

    public @NonNull String preview(@NonNull String id, @NonNull Player actor) {
        val group = plan.groups.get(id);
        if (group == null) return "未知动作组 " + id;
        val names = new ArrayList<String>();
        switch (group.target()) {
            case "instance" -> names.add("实例");
            case "inherit", "self" -> { if (eligible(actor)) names.add(actor.getName()); }
            default -> {
                for (val member : members) {
                    val player = Bukkit.getPlayer(member);
                    if (targeted(group, player)) names.add(player.getName());
                }
            }
        }
        return dungeonId() + " tick=" + tick + " " + group.target() + " 候选 " + names + "（未执行条件或动作）";
    }

    private boolean targeted(EncounterPlan.@NonNull Group group, @Nullable Player player) {
        if (!eligible(player)) return false;
        if (group.regions().isEmpty()) return true;
        val at = player.getLocation();
        return group.regions().stream().anyMatch(box -> box.contains(at));
    }

    private void call(@NonNull String id, @Nullable Player actor) {
        val group = plan.groups.get(id);
        switch (group.target()) {
            case "inherit" -> group.script().execute(this, actor);
            case "instance" -> group.script().execute(this, null);
            case "self" -> {
                if (eligible(actor)) group.script().execute(this, actor);
            }
            default -> {
                // 按名册派发一次，重叠区域不重复计入同一人。
                for (val member : members) {
                    if (ending()) return;
                    val player = Bukkit.getPlayer(member);
                    if (targeted(group, player)) group.script().execute(this, player);
                }
            }
        }
    }

    public void apply(@NonNull String op, @NonNull String value, @Nullable Player actor) {
        if (ending() || !Bukkit.isPrimaryThread() || actor != null && (actor.getWorld() != world || !members.contains(actor.getUniqueId()))) {
            throw new IllegalStateException("已失效的关卡动作 " + op);
        }
        switch (op) {
            case "nd-wave", "nd-next" -> combat.spawn(value, op.equals("nd-next"));
            case "nd-show", "nd-refresh" -> show(value, op.equals("nd-refresh"));
            case "nd-hide" -> hide(value);
            case "nd-close", "nd-open" -> door(value, op.equals("nd-close"));
            case "nd-arm" -> inputs.arm(value);
            case "nd-disarm" -> inputs.disarm(value);
            case "nd-restore" -> inputs.restore(value);
            case "nd-checkpoint", "nd-revive-at", "nd-revive", "nd-teleport" -> controls.apply(op, value, actor);
            case "nd-call" -> call(value, actor);
            case "nd-end" -> {
                outcome = switch (value) {
                    case "success" -> Outcome.SUCCESS;
                    case "no-reward" -> Outcome.NO_REWARD;
                    case "failure" -> Outcome.FAILURE;
                    default -> throw new IllegalArgumentException(value);
                };
                combat.finishDeaths();
                timers.clear();
            }
            case "nd-stop" -> timers.remove(value);
            case "nd-timeline", "nd-restart" -> {
                val timer = new Timer(tick, actor == null ? null : actor.getUniqueId());
                if (op.equals("nd-restart")) timers.put(value, timer);
                else timers.putIfAbsent(value, timer);
            }
            case "nd-broadcast" -> members.forEach(id -> Bukkit.getPlayer(id).sendMessage(value));
            case "nd-clear" -> lists.get(value).clear();
            case "nd-unset" -> {
                numbers.remove(value);
                frozenNumbers = null;
            }
            default -> {
                val args = value.split(" ", 2);
                switch (op) {
                    case "nd-component" -> providers.get("action:" + args[0], DungeonProviders.Action.class)
                            .execute(status.get(), actor == null ? null : actor.getUniqueId(), args.length == 1 ? "" : args[1]);
                    case "nd-set", "nd-add" -> {
                        int n = Integer.parseInt(args[1]);
                        if (op.equals("nd-set")) numbers.put(args[0], n);
                        else numbers.merge(args[0], n, Math::addExact);
                        frozenNumbers = null;
                    }
                    case "nd-push" -> {
                        val list = lists.get(args[0]);
                        if (list.size() >= EncounterPlan.LIST_LIMIT) throw new IllegalStateException("局内列表过长 " + args[0]);
                        list.add(args[1]);
                    }
                    case "nd-remove" -> lists.get(args[0]).remove(args[1]);
                    default -> throw new IllegalArgumentException(op);
                }
            }
        }
    }

    private void show(@NonNull String name, boolean refresh) {
        if (displays.containsKey(name) != refresh) return;
        val display = plan.displays.get(name);
        try {
            String content = display.content();
            for (val key : plan.numbers.keySet())
                content = content.replace("{number_" + key + "}", java.util.Objects.toString(numbers.get(key), ""));
            if (display.gui() != null) {
                val guide = (DungeonGuide) displays.computeIfAbsent(name, key -> new DungeonGuide(this, key, targets));
                guide.update(content);
            } else {
                if (refresh) displays.remove(name).close();
                val handle = providers.get(display.provider(), DungeonProviders.Display.class)
                        .show(dungeon.id(), display.at().center(world), content);
                displays.put(name, java.util.Objects.requireNonNull(handle));
            }
            if (stopped) hide(name);
            else signal(refresh ? DungeonTriggerEvent.Kind.REFRESHED : DungeonTriggerEvent.Kind.SHOWN, name, null);
        } catch (Exception | LinkageError e) {
            throw new IllegalStateException("displays." + name + " 显示失败", e);
        }
    }

    private void hide(@NonNull String name) {
        val handle = displays.remove(name);
        if (handle == null) return;
        try {
            handle.close();
            signal(DungeonTriggerEvent.Kind.HIDDEN, name, null);
        } catch (Exception | LinkageError e) {
            Bukkit.getLogger().log(java.util.logging.Level.WARNING, "encounters/" + launch.template() + ".yml displays." + name + " 清理失败 " + dungeon.id(), e);
        }
    }

    private void door(@NonNull String name, boolean close) {
        val material = plan.doors.get(name);
        boolean invert = material.isAir();
        val previous = doors.get(name);
        if (close == invert && previous == null || close != invert && previous != null) return;
        val box = plan.regions.get(name);
        val saved = new LinkedHashMap<Block, BlockData>();
        val min = box.min();
        val max = box.max();
        if (close && occupied(new BoundingBox(min.x(), min.y(), min.z(), max.x() + 1, max.y() + 1, max.z() + 1))) {
            throw new IllegalStateException("关门区域有人或生物 " + name);
        }
        if (previous != null) {
            val expected = material.createBlockData();
            for (val block : previous.keySet()) {
                if (!block.getBlockData().equals(expected))
                    throw new IllegalStateException("门区域已被改动 " + name);
            }
            previous.forEach((block, data) -> block.setBlockData(data, false));
            doors.remove(name);
            return;
        }
        for (int y = min.y(); y <= max.y(); y++) for (int z = min.z(); z <= max.z(); z++) {
            for (int x = min.x(); x <= max.x(); x++) {
                val block = world.getBlockAt(x, y, z);
                if (protectedBlock(block) || (invert ? !EncounterPlan.wall(block.getType()) : !block.isEmpty()))
                    throw new IllegalStateException("门区域包含非预期方块 " + name);
                saved.put(block, block.getBlockData());
            }
        }
        doors.put(name, saved);
        saved.keySet().forEach(b -> b.setType(material, false));
    }

    boolean occupied(@NonNull BoundingBox bounds) {
        return !world.getNearbyEntities(bounds, e -> e instanceof LivingEntity && !e.isDead()).isEmpty();
    }

    boolean protectedBlock(@NonNull Block block) {
        return inputs.registered(block) || doors.values().stream().anyMatch(row -> row.containsKey(block));
    }

    public void stop() {
        stopped = true;
        rejoins.clear();
        for (val name : List.copyOf(displays.keySet())) hide(name);
        timers.clear();
        inputs.stop();
        combat.stop();
    }

    public void removeMobs(@NonNull String provider) {
        combat.remove(provider);
    }

    public void dispose() {
        stop();
        combat.remove(null);
    }
}
