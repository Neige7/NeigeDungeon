package pers.neige.dungeon.runtime.encounter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.NonNull;
import lombok.val;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.config.Template;
import pers.neige.dungeon.runtime.challenge.ChallengeRules;
import pers.neige.dungeon.runtime.challenge.Launch;
import pers.neige.dungeon.runtime.item.DungeonItems;
import pers.neige.dungeon.runtime.item.ItemRules;
import pers.neige.engine.data.ItemMatcher;

/** 只在发布时读取。所有坐标属于被引用的地图，运行状态由每局单独创建。 */
public final class EncounterPlan {
    static final int ACTION_BUDGET = 4096;
    static final int LIST_LIMIT = 4096;
    public interface Test {
        boolean check(@NonNull Encounter run, @Nullable Player player);
    }

    public interface Effect {
        void run(@NonNull Encounter run, @Nullable Player player);
    }

    public record Point(int x, int y, int z) {
        public @NonNull Location center(@NonNull World world) {
            return new Location(world, x + 0.5, y, z + 0.5);
        }
    }

    public record Box(@NonNull Point min, @NonNull Point max) {
        boolean contains(@NonNull Location point) {
            return contains(point.getBlockX(), point.getBlockY(), point.getBlockZ());
        }

        boolean contains(@NonNull Point point) {
            return contains(point.x, point.y, point.z);
        }

        private boolean contains(int x, int y, int z) {
            return min.x <= x && x <= max.x && min.y <= y && y <= max.y && min.z <= z && z <= max.z;
        }

        long volume() {
            return (max.x - min.x + 1L) * (max.y - min.y + 1) * (max.z - min.z + 1);
        }
    }

    public record Pack(@Nullable String provider, @NonNull String type, @NonNull String name, @Nullable Integer health,
                @NonNull List<Point> positions, int amount) {}
    public record Wave(@NonNull List<Pack> packs, int size) {}
    record Zone(@NonNull Box area, @Nullable String wave, @Nullable String type, int minimum, boolean remove, @NonNull Script script) {}
    record Delivery(@NonNull Box area, ItemRules.@NonNull Delivery item, int amount, @Nullable String source, @NonNull Script script) {}
    record Display(@NonNull String provider, @NonNull Point at, @NonNull String content, @Nullable String gui, boolean npc) {}
    public record Variable(@NonNull String provider, @NonNull String key) {}
    public record ComponentCall(@NonNull String provider, @Nullable String type,
                                @NonNull String argument, @NonNull String path) {}
    record Script(@NonNull Test test, @NonNull Effect effect, @Nullable Effect otherwise) {
        boolean accepts(@NonNull Encounter run, @Nullable Player actor) {
            if (test.check(run, actor)) return true;
            if (otherwise != null && !run.ending()) otherwise.run(run, actor);
            return false;
        }

        void execute(@NonNull Encounter run, @Nullable Player actor) {
            if (accepts(run, actor) && !run.ending()) effect.run(run, actor);
        }
    }
    record Group(@NonNull String target, @NonNull List<Box> regions, @NonNull Script script) {}
    public record Device(@NonNull Point at, @NonNull String type, @NonNull Material material, @Nullable Material loot,
                  @Nullable ItemMatcher item, int amount, boolean consume, @NonNull Script script) {
        boolean generated() { return type.equals("switch") || type.equals("chest"); }
        public boolean accepts(@NonNull org.bukkit.block.Block block) {
            return generated() || type.equals("place") ? block.isEmpty() : block.getType() == material;
        }
    }
    record Trigger(@NonNull String id, @NonNull String on, int threshold, boolean once, @NonNull Script script) {}
    record Step(int tick, @NonNull Script script) {}
    record Timeline(boolean cycle, @NonNull List<Step> steps) {}

    public static final @NonNull Set<String> OPERATIONS = Set.of("nd-wave", "nd-open", "nd-close", "nd-arm", "nd-timeline",
            "nd-set", "nd-add", "nd-push", "nd-remove", "nd-clear", "nd-broadcast", "nd-show", "nd-hide",
            "nd-call", "nd-stop", "nd-restart", "nd-end", "nd-unset", "nd-next", "nd-restore", "nd-disarm",
            "nd-checkpoint", "nd-teleport", "nd-revive-at", "nd-revive", "nd-refresh", "nd-component");
    public final @NonNull Map<String, Launch.Parameter> parameters;
    final @NonNull Map<String, Group> groups;
    public final @NonNull Point spawn;
    public final @NonNull Map<String, Point> checkpoints;
    final @NonNull Set<String> local = new HashSet<>();
    final @NonNull Map<String, String> sources = new HashMap<>();
    public final @NonNull Map<Point, Material> blocks;
    private final @NonNull Map<String, String> requirements = new LinkedHashMap<>();
    private final @NonNull Map<String, String> requirementsView = java.util.Collections.unmodifiableMap(requirements);
    private final @NonNull List<ComponentCall> componentCalls = new ArrayList<>();
    // 相同怪物和坐标可以用于不同波次，参数按本次编译产生的组区分。
    private final @NonNull Map<Pack, String> mobArguments = new java.util.IdentityHashMap<>();

    @NonNull String argument(@NonNull Pack pack) { return mobArguments.getOrDefault(pack, ""); }

    public @NonNull Map<String, String> requirements() {
        return requirementsView;
    }

    public @NonNull List<ComponentCall> componentCalls() {
        return java.util.Collections.unmodifiableList(componentCalls);
    }

    public boolean usesLocalItems() {
        return !local.isEmpty();
    }
    final boolean componentTests;
    public final @NonNull Map<String, Variable> variables;
    final @NonNull Map<String, Display> displays;
    final @NonNull Map<String, String> interactions = new LinkedHashMap<>();
    public final @NonNull Map<String, Box> regions;
    public final @NonNull Map<String, Material> doors;
    public final @NonNull Map<String, Wave> waves;
    final @NonNull Map<String, Zone> zones;
    final @NonNull Map<String, Delivery> deliveries;
    final @NonNull ItemRules items;
    final @NonNull Map<String, Integer> numbers;
    final @NonNull Map<String, List<String>> lists;
    public final @NonNull Map<String, Device> devices;
    final @NonNull Map<String, Timeline> timelines;
    final @NonNull Map<String, List<Trigger>> events;
    final @NonNull Map<String, List<Trigger>> thresholds;
    final @NonNull Test finish;
    public final @Nullable java.util.function.BiPredicate<org.bukkit.entity.Player, Launch> admission;

    public EncounterPlan(@NonNull Template map, @NonNull ConfigurationSection root, ChallengeRules.@NonNull Compiler compiler,
                  @NonNull Function<String, Template> lookup, @NonNull ItemRules items) {
        this.items = items;
        keys(root, "template", "challenge", "policy", "regions", "doors", "waves", "interactions", "events",
                "timelines", "numbers", "lists", "finish-condition", "schema-version", "spawn", "blocks", "variables", "displays",
                "parameters", "groups", "entity-zones", "deliveries", "checkpoints", "entry-condition");
        admission = root.contains("entry-condition") ? compiler.admission(text(root, "entry-condition")) : null;
        require(!root.contains("schema-version") || integer(root, "schema-version") == 1, "schema-version 仅支持 1");
        parameters = table(root, "parameters", id -> Launch.parameter(section(root, "parameters." + id), map, lookup));
        spawn = root.contains("spawn") ? point(map, root.get("spawn"), false) : new Point(map.x(), map.y(), map.z());
        checkpoints = table(root, "checkpoints", name -> point(map, root.get("checkpoints." + name), false));
        val changes = new LinkedHashMap<Point, Material>();
        if (root.contains("blocks")) {
            val entries = section(root, "blocks");
            require(entries.getKeys(false).size() <= 256, "blocks 至多 256 格");
            for (val key : entries.getKeys(false)) {
                require(key.matches("-?[0-9]+_-?[0-9]+_-?[0-9]+"), "blocks." + key + " 坐标格式错误");
                val at = point(map, java.util.Arrays.stream(key.split("_")).map(Integer::valueOf).toList(), false);
                val material = Material.valueOf(text(entries, key));
                require(palette(material) && changes.put(at, material) == null, "blocks." + key + " 材质无效或坐标重复");
            }
        }
        blocks = Map.copyOf(changes);
        variables = table(root, "variables", id -> {
            val args = text(root, "variables." + id).split(" ", 2);
            require(args.length == 2 && args[1].matches("[A-Za-z0-9_.-]{1,128}")
                    && !args[1].toLowerCase(java.util.Locale.ROOT).startsWith("neigedungeon_"), "需要提供者名和只读键");
            return new Variable(provider("variable", args[0], "variables." + id), args[1]);
        });
        displays = table(root, "displays", id -> {
            val node = section(root, "displays." + id);
            if ("neigeengine".equals(node.get("provider")) && node.contains("gui")) {
                keys(node, "provider", "at", "content", "gui", "npc");
                val gui = text(node, "gui");
                val content = text(node, "content");
                require(id(gui) && (!node.contains("npc") || node.isBoolean("npc")), "gui 或 npc 无效");
                val lines = content.split("\n", -1);
                require(lines.length <= 3 && java.util.Arrays.stream(lines).allMatch(line -> !line.isBlank() && line.length() <= 80),
                        "content 需要 1 至 3 行非空文字，每行至多 80 字");
                return new Display("neigeengine", point(map, node.get("at"), false), content, gui, node.getBoolean("npc"));
            }
            keys(node, "provider", "at", "content");
            return new Display(provider("display", text(node, "provider"), "displays." + id + ".provider"),
                    point(map, node.get("at"), false), text(node, "content"), null, false);
        });
        regions = table(root, "regions", id -> {
            val points = list(root, "regions." + id);
            require(points.size() == 2, "需要两个角点");
            val a = point(map, points.get(0), false);
            val b = point(map, points.get(1), false);
            if (!map.ticking().getSelection().isEmpty()) {
                for (int x = Math.min(a.x, b.x) >> 4; x <= Math.max(a.x, b.x) >> 4; x++)
                    for (int z = Math.min(a.z, b.z) >> 4; z <= Math.max(a.z, b.z) >> 4; z++)
                        require(map.contains(x, z), "区域跨越 ticket-chunks 名单外的区块 " + x + "," + z);
            }
            return new Box(new Point(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z)),
                    new Point(Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)));
        });
        doors = table(root, "doors", id -> {
            val region = regions.get(id);
            require(region != null && region.volume() <= 256, "需要同名区域且每扇门至多 256 格");
            val value = text(root, "doors." + id);
            if (value.equals("original")) return Material.AIR;
            val material = Material.valueOf(value);
            compiler.onMain(() -> require(material.isBlock() && material.isSolid() && !material.hasGravity()
                    && material.isOccluding(), "doors." + id + " 需要不受重力影响的实心门材质"));
            return material;
        });
        waves = table(root, "waves", id -> {
            val node = section(root, "waves." + id);
            val packs = new ArrayList<Pack>();
            val used = new HashSet<Point>();
            if (node.contains("packs")) {
                keys(node, "packs");
                val entries = section(node, "packs");
                for (val key : entries.getKeys(false)) {
                    require(id(key), "packs 名称无效 " + key);
                    packs.add(pack(map, section(entries, key), used, compiler));
                }
            } else packs.add(pack(map, node, used, compiler));
            require(!packs.isEmpty(), "packs 不能为空");
            return new Wave(List.copyOf(packs), packs.stream().mapToInt(Pack::amount).sum());
        });
        numbers = table(root, "numbers", id -> integer(root, "numbers." + id));
        lists = table(root, "lists", id -> {
            val values = list(root, "lists." + id);
            require(values.size() <= LIST_LIMIT, "列表长度超过 " + LIST_LIMIT);
            return values.stream().map(value -> {
                require(value instanceof String, "列表元素需要字符串");
                return (String) value;
            }).toList();
        });
        val providers = new HashMap<String, String>();
        for (val wave : waves.values()) for (val pack : wave.packs()) {
            val source = pack.provider() == null ? "vanilla" : pack.provider();
            val prior = providers.putIfAbsent(pack.type(), source);
            require(prior == null || prior.equals(source), "waves 不同提供者不能共用统计 ID " + pack.type());
        }
        zones = table(root, "entity-zones", id -> {
            val node = section(root, "entity-zones." + id);
            keys(node, "region", "wave", "type", "minimum", "remove", "condition", "actions", "else-actions");
            val wave = node.contains("wave") ? text(node, "wave") : null;
            val type = node.contains("type") ? text(node, "type") : null;
            require(wave == null || waves.containsKey(wave), "wave 不存在");
            if (type != null) {
                val candidates = wave == null ? waves.values() : List.of(waves.get(wave));
                require(candidates.stream().flatMap(it -> it.packs().stream()).anyMatch(it -> it.type().equals(type)), "type 不存在");
            }
            val min = integer(node, "minimum");
            require(min > 0 && (!node.contains("remove") || node.isBoolean("remove")), "minimum 必须为正数，remove 必须为布尔值");
            return new Zone(region(node), wave, type, min, node.getBoolean("remove"), script(root, node, compiler, null));
        });
        val calls = new LinkedHashMap<String, Set<String>>();
        groups = table(root, "groups", id -> {
            val node = section(root, "groups." + id);
            keys(node, "target", "condition", "actions", "else-actions");
            val target = node.contains("target") ? text(node, "target") : "inherit";
            val areas = new ArrayList<Box>();
            if (target.startsWith("region ")) {
                for (val name : target.substring(7).split(",", -1)) {
                    require(regions.containsKey(name), "target 未知区域 " + name);
                    areas.add(regions.get(name));
                }
            } else require(Set.of("inherit", "instance", "self", "all").contains(target), "target 无效 " + target);
            val edges = new HashSet<String>();
            calls.put(id, edges);
            return new Group(target, List.copyOf(areas), script(root, node, compiler, edges));
        });
        val depths = new LinkedHashMap<String, Integer>();
        for (val id : groups.keySet()) depth(id, calls, depths, 1);
        val occupied = new HashSet<Point>();
        deliveries = table(root, "deliveries", id -> {
            val node = section(root, "deliveries." + id);
            keys(node, "region", "item-condition", "rule", "amount", "condition", "actions", "else-actions", "source");
            return new Delivery(region(node), items.delivery(id), amount(node), node.contains("source") ? text(node, "source") : null,
                    script(root, node, compiler, null));
        });
        devices = table(root, "interactions", id -> {
            val node = section(root, "interactions." + id);
            val pos = point(map, node.get("at"), false);
            require(occupied.add(pos), "机关位置重复");
            val type = text(node, "type");
            if (node.contains("local")) require(node.isBoolean("local"), "local 需要布尔值");
            if (node.getBoolean("local", type.equals("container"))) local.add(id);
            if (node.contains("source")) sources.put(id, text(node, "source"));
            if (type.equals("switch")) {
                keys(node, "type", "at", "condition", "actions", "else-actions");
                return new Device(pos, type, Material.LODESTONE, null, null, 0, false, script(root, node, compiler, null));
            }
            if (type.equals("chest")) {
                keys(node, "type", "at", "loot", "amount", "condition", "actions", "else-actions", "local");
                val loot = Material.valueOf(text(node, "loot"));
                val count = amount(node);
                compiler.onMain(() -> require(loot.isItem() && !loot.isAir() && count <= loot.getMaxStackSize(),
                        "interactions." + id + " loot 或 amount 无效"));
                return new Device(pos, type, Material.CHEST, loot, null, count, false, script(root, node, compiler, null));
            }
            val material = Material.valueOf(text(node, "material"));
            compiler.onMain(() -> require(material.isBlock() && !material.isAir(), "interactions." + id + " material 必须是方块"));
            if (type.equals("container")) {
                keys(node, "type", "at", "material", "local", "condition", "actions", "else-actions");
                require(Set.of(Material.CHEST, Material.TRAPPED_CHEST, Material.BARREL).contains(material), "只支持普通箱、陷阱箱及木桶");
                return new Device(pos, type, material, null, null, 0, false, script(root, node, compiler, null));
            }
            if (type.equals("break") || type.equals("place")) {
                val place = type.equals("place");
                if (place) keys(node, "type", "at", "material", "item-condition", "rule", "condition", "actions", "source");
                else keys(node, "type", "at", "material", "condition", "actions");
                compiler.onMain(() -> require(terrain(material), "interactions." + id + " 只允许普通建筑方块"));
                return new Device(pos, type, material, null, place ? items.single(node) : null, 0, false,
                        script(root, node, compiler, null));
            }
            if (type.equals("component")) {
                keys(node, "type", "at", "material", "provider", "condition", "actions", "else-actions");
                interactions.put(id, provider("interaction", text(node, "provider"), node.getCurrentPath() + ".provider"));
                return new Device(pos, type, material, null, null, 0, false, script(root, node, compiler, null));
            }
            require(type.equals("left") || type.equals("right"), "未知交互类型 " + type);
            keys(node, "type", "at", "material", "item-condition", "rule", "amount", "consume", "condition", "actions", "else-actions", "source");
            val item = node.contains("item-condition") || node.contains("rule") ? items.single(node) : null;
            require(item != null || !node.contains("amount") && !node.contains("consume") && !node.contains("source"),
                    "amount、source 和 consume 需要 item-condition 或 rule");
            require(!node.contains("consume") || node.isBoolean("consume"), "consume 需要布尔值");
            return new Device(pos, type, material, null, item, item == null ? 0 : amount(node), node.getBoolean("consume"),
                    script(root, node, compiler, null));
        });
        sources.forEach((id, source) -> require(local.contains(source), "interactions." + id + ".source 需要本局物品来源"));
        deliveries.forEach((id, goal) -> require(goal.source == null || local.contains(goal.source),
                "deliveries." + id + ".source 需要本局物品来源"));
        timelines = table(root, "timelines", id -> {
            val node = section(root, "timelines." + id);
            val sorted = new TreeMap<Integer, Step>();
            require(!node.contains("cycle") || node.isBoolean("cycle"), "cycle 需要布尔值");
            for (val key : node.getKeys(false)) {
                if (key.equals("cycle")) continue;
                int tick = Integer.parseInt(key);
                require(tick > 0 && Integer.toString(tick).equals(key), "时间点需要正整数刻");
                val step = section(node, key);
                keys(step, "condition", "actions", "else-actions");
                sorted.put(tick, new Step(tick, script(root, step, compiler, null)));
            }
            require(!sorted.isEmpty(), "空时间线");
            return new Timeline(node.getBoolean("cycle"), List.copyOf(sorted.values()));
        });
        val triggers = new HashMap<String, List<Trigger>>();
        // 区域按首次声明顺序推进。同一区域的 reach、below 和 stay 保留原来的相对顺序。
        val areas = new LinkedHashMap<String, List<Trigger>>();
        val node = section(root, "events");
        require(!node.getKeys(false).isEmpty(), "events 不能为空");
        for (val id : node.getKeys(false)) {
            val event = section(node, id);
            keys(event, "trigger", "once", "threshold", "condition", "actions", "else-actions");
            val on = text(event, "trigger");
            val parts = on.split(" ", 2);
            require(on.equals("start") || on.equals("player-death") || on.equals("rejoin") || parts.length == 2 && switch (parts[0]) {
                case "gather", "enter", "exit", "walk", "reach", "below", "stay" -> regions.containsKey(parts[1]);
                case "kill", "clear", "slay", "death", "drained" -> waves.containsKey(parts[1]);
                case "command" -> id(parts[1]);
                case "npc" -> displays.containsKey(parts[1]) && displays.get(parts[1]).npc();
                case "touch" -> {
                    val line = parts[1].split(" ", 2);
                    val display = displays.get(line[0]);
                    yield line.length == 2 && display != null && display.gui() != null && line[1].matches("[1-3]")
                            && Integer.parseInt(line[1]) <= display.content().lines().count();
                }
                default -> false;
            }, "events." + id + ".trigger 无效 " + on);
            val counted = Set.of("reach", "below", "stay").contains(parts[0]);
            val threshold = counted ? integer(event, "threshold") : 0;
            require(counted ? threshold > 0 : !event.contains("threshold"), "events." + id + ".threshold 仅人数事件使用正数");
            require(!event.contains("once") || event.isBoolean("once"), "events." + id + ".once 需要布尔值");
            require(id(id), "events 名称无效 " + id);
            val trigger = new Trigger(id, on, threshold, event.getBoolean("once", true), script(root, event, compiler, null));
            if (counted || Set.of("gather", "walk", "enter", "exit").contains(parts[0])) {
                val area = areas.computeIfAbsent(parts[1], k -> new ArrayList<>());
                if (counted) area.add(trigger);
            }
            if (!counted) triggers.computeIfAbsent(on, k -> new ArrayList<>()).add(trigger);
        }
        triggers.replaceAll((key, list) -> List.copyOf(list));
        areas.replaceAll((key, list) -> List.copyOf(list));
        events = Map.copyOf(triggers);
        thresholds = java.util.Collections.unmodifiableMap(areas);
        finish = condition(root, "finish-condition", compiler);
        componentTests = requirements.keySet().stream().anyMatch(key -> key.startsWith("condition:"));
    }

    private @NonNull Box region(@NonNull ConfigurationSection node) {
        val box = regions.get(text(node, "region"));
        require(box != null, "region 不存在");
        return box;
    }

    private static int amount(@NonNull ConfigurationSection node) {
        val amount = integer(node, "amount");
        require(amount > 0 && amount <= 64, "amount 需要 1 至 64 的整数");
        return amount;
    }

    private @NonNull Pack pack(@NonNull Template map, @NonNull ConfigurationSection node, @NonNull Set<Point> used,
                               ChallengeRules.@NonNull Compiler compiler) {
        keys(node, "type", "name", "health", "positions", "provider", "amount", "argument");
        val model = text(node, "type");
        val source = node.contains("provider") ? provider("mob", text(node, "provider"), node.getCurrentPath() + ".provider") : null;
        if (source == null) {
            val path = node.getCurrentPath();
            compiler.onMain(() -> {
                val type = EntityType.valueOf(model);
                require(type.isSpawnable() && type.getEntityClass() != null
                        && Monster.class.isAssignableFrom(type.getEntityClass()), path + ".type 需要可生成的怪物");
            });
        }
        val health = source != null && !node.contains("health") ? null : integer(node, "health");
        require(health == null || health > 0 && health <= 1024, "health 需要 1 至 1024");
        val positions = list(node, "positions").stream().map(it -> point(map, it, true)).toList();
        val amount = node.contains("amount") ? integer(node, "amount") : positions.size();
        require(amount > 0 && amount <= positions.size() && positions.stream().allMatch(used::add) && used.size() <= 64,
                "全波 positions 至多 64 个不同走刻区坐标，每组 amount 为 1 至候选点数");
        val pack = new Pack(source, model, text(node, "name"), health, positions, amount);
        val argument = node.contains("argument") ? text(node, "argument") : "";
        if (source != null) {
            componentCalls.add(new ComponentCall(source, model, argument, node.getCurrentPath() + ".argument"));
            if (!argument.isEmpty()) mobArguments.put(pack, argument);
        } else require(argument.isEmpty(), node.getCurrentPath() + ".argument 原版怪物不能指定 argument");
        return pack;
    }

    // 两个分支都必须安全，时间线只在未来刻派发，不属于同步调用栈。
    private static int depth(@NonNull String id, @NonNull Map<String, Set<String>> calls,
                             @NonNull Map<String, Integer> depths, int level) {
        require(level <= 16, "groups." + id + " 嵌套超过 16 层");
        val cached = depths.putIfAbsent(id, 0);
        if (cached != null) {
            require(cached != 0, "groups." + id + " 存在递归引用");
            return cached;
        }
        int length = 1;
        for (val child : calls.get(id)) length = Math.max(length, 1 + depth(child, calls, depths, level + 1));
        require(length <= 16, "groups." + id + " 嵌套超过 16 层");
        depths.put(id, length);
        return length;
    }

    private @NonNull String provider(@NonNull String kind, @NonNull String name, @NonNull String path) {
        require(name.matches("[a-z][a-z0-9_-]{0,47}"), path + " 提供者名无效");
        val key = kind + ":" + name;
        requirements.putIfAbsent(key, path);
        return key;
    }

    public void apply(@NonNull World world) {
        for (val at : blocks.keySet()) {
            require(!(at.center(world).getBlock().getState() instanceof org.bukkit.block.TileState), "blocks 不能覆盖方块实体 " + at);
        }
        blocks.forEach((at, type) -> at.center(world).getBlock().setType(type, false));
        val claimed = new HashSet<org.bukkit.block.Block>();
        devices.forEach((id, device) -> {
            val block = device.at.center(world).getBlock();
            require(claimed.add(block), "interactions." + id + " 与另一机关重叠");
            if (!device.type.equals("container")) return;
            require(device.accepts(block), "interactions." + id + " 找不到原箱");
            for (val half : DungeonItems.blocks(block)) require(half.equals(block) || claimed.add(half),
                    "interactions." + id + " 双箱不可重复声明");
        });
        doors.forEach((id, material) -> {
            if (!material.isAir()) return;
            val box = regions.get(id);
            for (int x = box.min.x; x <= box.max.x; x++) for (int z = box.min.z; z <= box.max.z; z++)
                for (int y = box.min.y; y <= box.max.y; y++)
                    require(wall(world.getBlockAt(x, y, z).getType()), "doors." + id + " 只能在普通建筑方块上开门");
        });
    }

    public static boolean palette(@NonNull Material material) {
        return switch (material) {
            case STONE, STONE_BRICKS, COBBLESTONE, DEEPSLATE, POLISHED_ANDESITE, GOLD_BLOCK, GLASS, SEA_LANTERN, AIR -> true;
            default -> false;
        };
    }

    public static boolean terrain(@NonNull Material material) {
        return !material.isAir() && (palette(material) || switch (material) {
            case CRACKED_STONE_BRICKS, CHISELED_STONE_BRICKS, POLISHED_BLACKSTONE_BRICKS, DEEPSLATE_TILES,
                    SMOOTH_STONE, DARK_OAK_PLANKS, IRON_BLOCK -> true;
            default -> false;
        });
    }

    public static boolean wall(@NonNull Material material) {
        return terrain(material) || material == Material.OAK_LOG || material == Material.POLISHED_BASALT;
    }

    private @NonNull Test condition(@NonNull ConfigurationSection node, @NonNull String key,
                                            ChallengeRules.@NonNull Compiler compiler) {
        val path = node.getCurrentPath();
        val label = (path == null || path.isEmpty() ? "" : path + ".") + key;
        val sources = node.isList(key) ? list(node, key) : List.of(text(node, key));
        require(!sources.isEmpty(), label + " 不能为空");
        try {
            val tests = new ArrayList<Test>();
            for (val source : sources) {
                require(source instanceof String s && !s.isBlank(), label + " 需要条件表达式");
                val expression = (String) source;
                if (expression.startsWith("nd-test: ")) {
                    val name = expression.substring(9);
                    provider("condition", name, label);
                    tests.add(compiler.condition("checks.test('" + name + "')"));
                } else tests.add(compiler.condition(expression));
            }
            return (run, player) -> {
                try {
                    for (val test : tests) if (!test.check(run, player)) return false;
                    return true;
                } catch (RuntimeException | LinkageError error) {
                    throw new IllegalStateException(label + " 条件执行失败", error);
                }
            };
        } catch (RuntimeException error) {
            throw new IllegalArgumentException(label + " 条件编译失败", error);
        }
    }

    private @NonNull Script script(@NonNull ConfigurationSection root, @NonNull ConfigurationSection node,
                                   ChallengeRules.@NonNull Compiler compiler, @Nullable Set<String> calls) {
        require(!node.contains("else-actions") || node.contains("condition"), node.getCurrentPath() + ".else-actions 需要 condition");
        Test check = node.contains("condition") ? condition(node, "condition", compiler) : (run, p) -> true;
        return new Script(check, effect(root, node, "actions", compiler, calls),
                node.contains("else-actions") ? effect(root, node, "else-actions", compiler, calls) : null);
    }

    private @NonNull Effect effect(@NonNull ConfigurationSection root, @NonNull ConfigurationSection node, @NonNull String key,
                                   ChallengeRules.@NonNull Compiler compiler, @Nullable Set<String> calls) {
        val path = node.getCurrentPath() + "." + key;
        val lines = new ArrayList<String>();
        for (val item : list(node, key)) {
            require(item instanceof String, path + " 需要字符串列表");
            val line = (String) item;
            val parts = line.split(": ", 2);
            require(parts.length == 2 && !parts[1].isBlank(), path + " 动作格式错误 " + line);
            val op = parts[0];
            val arg = parts[1];
            val values = arg.split(" ", 2);
            boolean valid = switch (op) {
                case "nd-wave", "nd-next" -> waves.containsKey(arg);
                case "nd-checkpoint", "nd-teleport" -> checkpoints.containsKey(arg);
                case "nd-revive-at" -> Set.of("spawn", "checkpoint", "death").contains(arg);
                case "nd-revive" -> Set.of("self", "all").contains(arg);
                case "nd-show", "nd-hide", "nd-refresh" -> displays.containsKey(arg);
                case "nd-component" -> {
                    val location = path + "[" + lines.size() + "]";
                    val name = provider("action", values[0], location);
                    componentCalls.add(new ComponentCall(name, null, values.length == 1 ? "" : values[1], location));
                    yield true;
                }
                case "nd-close", "nd-open" -> doors.containsKey(arg);
                case "nd-arm", "nd-disarm" -> id(arg) && root.isConfigurationSection("interactions." + arg);
                case "nd-restore" -> id(arg) && ("break".equals(root.get("interactions." + arg + ".type"))
                        || "place".equals(root.get("interactions." + arg + ".type")));
                case "nd-call" -> id(arg) && root.isConfigurationSection("groups." + arg);
                case "nd-end" -> Set.of("success", "failure", "no-reward").contains(arg);
                case "nd-timeline", "nd-stop", "nd-restart" -> id(arg) && root.isConfigurationSection("timelines." + arg);
                case "nd-set", "nd-add" -> values.length == 2 && numbers.containsKey(values[0]) && isInt(values[1]);
                case "nd-unset" -> numbers.containsKey(arg);
                case "nd-push", "nd-remove" -> values.length == 2 && lists.containsKey(values[0]) && !values[1].isBlank();
                case "nd-clear" -> lists.containsKey(arg);
                case "nd-broadcast", "tell" -> true;
                default -> false;
            };
            require(valid, path + " 未知动作、参数或引用 " + line);
            if (calls != null && op.equals("nd-call")) calls.add(arg);
            lines.add(line);
        }
        int cost = lines.size();
        require(cost > 0 && cost <= ACTION_BUDGET, path + " 需要 1 至 " + ACTION_BUDGET + " 个动作");
        val effect = compiler.actions(lines);
        return (run, player) -> {
            try {
                run.consume(cost);
                effect.run(run, player);
            } catch (RuntimeException | LinkageError error) {
                throw new IllegalStateException(path + " 动作执行失败", error);
            }
        };
    }

    private static boolean isInt(@NonNull String s) {
        try {
            Integer.parseInt(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static @NonNull Point point(@NonNull Template map, @Nullable Object raw, boolean mob) {
        require(raw instanceof List<?> xyz && xyz.size() == 3 && xyz.stream().allMatch(Integer.class::isInstance),
                "坐标需要三个整数");
        val xyz = (List<?>) raw;
        val point = new Point((int) xyz.get(0), (int) xyz.get(1), (int) xyz.get(2));
        require((mob ? map.ticking().contains(point.x >> 4, point.z >> 4) : map.contains(point.x >> 4, point.z >> 4))
                && point.y >= -63 && point.y <= 318, "坐标超出" + (mob ? "实体走刻区 " : "地图 ") + point);
        return point;
    }

    public static boolean id(@NonNull String key) {
        return key.matches("[a-z0-9][a-z0-9_-]{0,47}");
    }

    private static <T> @NonNull Map<String, T> table(@NonNull ConfigurationSection root, @NonNull String name,
                                                     @NonNull Function<String, T> read) {
        if (!root.contains(name)) return Map.of();
        val result = new LinkedHashMap<String, T>();
        for (val key : section(root, name).getKeys(false)) {
            require(id(key), name + " 名称无效 " + key);
            try {
                result.put(key, read.apply(key));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(name + "." + key + " " + e.getMessage(), e);
            }
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    public static @NonNull ConfigurationSection section(@NonNull ConfigurationSection node, @NonNull String key) {
        val child = node.getConfigurationSection(key);
        if (child == null) throw new IllegalArgumentException(node.getCurrentPath() + "." + key + " 需要配置节");
        return child;
    }

    public static @NonNull String text(@NonNull ConfigurationSection node, @NonNull String key) {
        require(node.isString(key) && !node.getString(key, "").isBlank(), node.getCurrentPath() + "." + key + " 需要字符串");
        return node.getString(key, "");
    }

    private static int integer(@NonNull ConfigurationSection node, @NonNull String key) {
        require(node.isInt(key), node.getCurrentPath() + "." + key + " 需要整数");
        return node.getInt(key);
    }

    private static @NonNull List<?> list(@NonNull ConfigurationSection node, @NonNull String key) {
        require(node.isList(key), node.getCurrentPath() + "." + key + " 需要列表");
        return node.getList(key, List.of());
    }

    public static void keys(@NonNull ConfigurationSection section, @NonNull String... allowed) {
        val names = Set.of(allowed);
        for (val key : section.getKeys(false)) {
            require(names.contains(key), section.getCurrentPath() + " 未知字段 " + key);
        }
    }

    private static void require(boolean ok, @NonNull String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}
