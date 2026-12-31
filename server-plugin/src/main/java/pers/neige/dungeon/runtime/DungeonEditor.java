package pers.neige.dungeon.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.Dungeon;
import pers.neige.dungeon.api.EditStatus;
import pers.neige.dungeon.api.EditStatus.Phase;
import pers.neige.dungeon.common.Area;
import pers.neige.dungeon.config.Template;
import pers.neige.dungeon.config.Template.Draft;
import pers.neige.dungeon.integration.neigeitems.Messages;
import pers.neige.dungeon.platform.Terrain;
import pers.neige.dungeon.runtime.challenge.ChallengeRules;
import pers.neige.dungeon.runtime.challenge.Recovery;
import pers.neige.dungeon.runtime.editor.EditNodes;
import pers.neige.dungeon.runtime.editor.EncounterFiles;
import pers.neige.dungeon.runtime.editor.OfflineImport;
import pers.neige.dungeon.runtime.editor.TerrainFiles;
import pers.neige.dungeon.runtime.encounter.EncounterPlan;
import pers.neige.dungeon.runtime.encounter.EncounterPlan.Point;
import pers.neige.dungeon.runtime.item.ItemRules;

/** 编辑模式没有挑战、门票或脚本运行器。草稿仅存在于本人会话。 */
@RequiredArgsConstructor
public final class DungeonEditor implements Listener {
    public static final @NonNull List<String> COMMANDS = List.of("open", "info", "pos1", "pos2", "region", "spawn",
            "finish", "device", "wave", "block", "action", "condition", "undo", "check", "publish", "rollback", "cancel",
            "add", "delete", "set", "else", "select", "panel");
    private final @NonNull DungeonService service;
    private final @NonNull Plugin plugin;
    private final @NonNull Executor worker;
    private final @NonNull Messages messages;
    private final @NonNull Map<UUID, Session> sessions = new HashMap<>();
    final @NonNull Map<UUID, List<String>> reports = new HashMap<>();
    private final @NonNull Map<UUID, ImportJob> imports = new HashMap<>();

    private record ImportJob(@NonNull Player player, long generation, @Nullable String name,
                             @NonNull CompletableFuture<OfflineImport> task) {}

    public static boolean can(@NonNull Player player, @NonNull String part) {
        val node = "neigedungeon.edit." + part;
        return player.isPermissionSet(node) ? player.hasPermission(node) : player.hasPermission("neigedungeon.edit");
    }

    public @NonNull List<String> suggest(@NonNull Player player, String @NonNull [] args) {
        val s = sessions.get(player.getUniqueId());
        return s == null ? List.of() : EditNodes.suggest(parse(s.draft.text()), args);
    }

    @Nullable EditStatus status(@NonNull UUID player) {
        val s = sessions.get(player);
        if (s == null) return null;
        val phase = s.write != null || s.capture != null ? Phase.SAVING : s.closing ? Phase.CLOSING : s.read != null ? Phase.READING
                : s.dungeon == null ? Phase.OPENING : Phase.EDITING;
        return new EditStatus(s.claim.id(), s.name, phase, s.history.isEmpty() && !s.base.equals(s.draft.text()) ? 1 : s.history.size(),
                s.backup, s.error);
    }

    boolean saving() {
        return sessions.values().stream().anyMatch(s -> s.write != null || s.capture != null);
    }

    boolean owns(@NonNull UUID instance) {
        return sessions.values().stream().anyMatch(s -> s.claim.id().equals(instance));
    }

    boolean permitted(@NonNull UUID player, @NonNull UUID target, boolean same) {
        if (sessions.isEmpty()) return true;
        val s = sessions.get(player);
        if (s == null) return !owns(target);
        return s.claim.id().equals(target) && (same || s.entering) && !s.closing;
    }

    @EventHandler public void place(@NonNull BlockPlaceEvent event) {
        if (sessions.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler public void destroy(@NonNull BlockBreakEvent event) {
        if (sessions.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST) public void use(@NonNull PlayerInteractEvent event) {
        val p = event.getPlayer();
        val s = sessions.get(p.getUniqueId());
        if (s == null) return;
        val block = event.getClickedBlock();
        boolean denied = event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY;
        event.setCancelled(true);
        if (denied || s.selector == null || block == null || event.getHand() != EquipmentSlot.HAND
                || !can(p, "view") || !can(p, "layout") || s.dungeon == null || block.getWorld() != s.dungeon.world()
                || p.getWorld() != block.getWorld() || !block.equals(p.getTargetBlockExact(6))) return;
        val action = event.getAction();
        if (action != org.bukkit.event.block.Action.LEFT_CLICK_BLOCK && action != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        try {
            s.ready(p);
            val xyz = List.of(block.getX(), block.getY(), block.getZ());
            EncounterPlan.point(s.map, xyz, false);
            val choice = s.selector;
            if (choice[1].equals("corners")) {
                s.edit(p, new String[]{"edit", action == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK ? "pos1" : "pos2"}, xyz);
            } else {
                s.selector = null;
                if (choice[1].equals("position")) {
                    s.selected = xyz;
                    messages.send(p, "edit-position", xyz);
                } else s.edit(p, choice, choice[1].equals("device") ? xyz : List.of(block.getX(), block.getY() + 1, block.getZ()));
            }
        } catch (RuntimeException | LinkageError e) {
            s.failed(p, e);
        }
    }

    @EventHandler public void quit(@NonNull PlayerQuitEvent event) {
        imports.remove(event.getPlayer().getUniqueId());
        reports.remove(event.getPlayer().getUniqueId());
    }

    boolean cancel(@NonNull Player player) {
        val s = sessions.get(player.getUniqueId());
        if (s == null) return false;
        s.closing = true;
        if (s.write != null) messages.send(player, "edit-closing");
        return true;
    }

    private static void require(boolean ok, @NonNull String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    private static @NonNull YamlConfiguration parse(@NonNull String text) {
        val yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
            return yaml;
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private void report(@NonNull Player p, int page) {
        val lines = reports.get(p.getUniqueId());
        require(lines != null && page >= 1 && page <= (lines.size() + 7) / 8, "没有这页盘点结果");
        messages.send(p, "import-report", page, (lines.size() + 7) / 8);
        lines.stream().skip((page - 1L) * 8).limit(8).forEach(line -> messages.send(p, "import-line", line));
    }

    private void idle(@NonNull Player p) {
        val id = p.getUniqueId();
        service.stable();
        require(!sessions.containsKey(id) && !imports.containsKey(id) && !service.inside(p)
                && !service.challenges.busy(id) && !Recovery.pending(p) && !p.isDead(), "请先退出当前会话、挑战或恢复角色");
    }

    private void unlocked(@NonNull String game, @NonNull String map, @Nullable Session current) {
        require(sessions.values().stream().noneMatch(other -> other != current
                && (other.name.equals(game) || other.map.id().equals(map) || map.equals(other.output))), "地图正在编辑");
    }

    private void startImport(@NonNull Player p, String @NonNull [] args) {
        require(can(p, "terrain"), "需要地形权限");
        val id = p.getUniqueId();
        val op = args.length > 1 ? args[1] : "";
        if (op.equals("report")) {
            report(p, args.length == 3 ? Integer.parseInt(args[2]) : 1);
            return;
        }
        if (op.equals("cancel")) {
            require(imports.remove(id) != null, "预览已打开请用 /nd edit cancel");
            messages.send(p, "import-cancel");
            return;
        }
        boolean preview = op.equals("preview");
        require((preview && args.length == 15 || op.equals("scan") && args.length == 3) && EncounterPlan.id(args[2]),
                "/nd import scan <来源> 或 preview <来源> <地图> <关卡> <最小X Z 最大X Z> <出生X Y Z> <终点X Y Z>");
        idle(p);
        if (preview) require(EncounterPlan.id(args[3]) && EncounterPlan.id(args[4]), "地图或关卡 ID 无效");
        val root = plugin.getDataFolder().toPath();
        int version = Bukkit.getUnsafe().getDataVersion();
        reports.remove(id);
        val input = args.clone();
        imports.put(id, new ImportJob(p, service.challenges.generation, preview ? args[4] : null,
                CompletableFuture.supplyAsync(() -> OfflineImport.read(root, input, version), worker)));
        messages.send(p, "import-reading");
    }

    private void finishImports() {
        for (val entry : List.copyOf(imports.entrySet())) {
            val job = entry.getValue();
            if (!job.task.isDone()) continue;
            val id = entry.getKey();
            imports.remove(id);
            val p = job.player;
            if (!p.isOnline() || !can(p, "view") || !can(p, "terrain")) continue;
            try {
                val data = job.task.join();
                reports.put(id, data.report());
                report(p, 1);
                if (data.map() == null) continue;
                idle(p);
                require(job.generation == service.challenges.generation, "模板已重载，请重新预览");
                val map = data.map();
                unlocked(job.name, map.id(), null);
                require(!service.templates().contains(map.id()) && !service.challenges.editable(job.name), "目标已占用");
                service.challenges.compile(map, parse(data.draft().text()), data.draft().items());
                val s = new Session(job.name, map, data.draft(), service.preview(map));
                s.fresh = true;
                sessions.put(id, s);
            } catch (RuntimeException | LinkageError e) {
                val failure = "拒绝导入 " + e.getMessage();
                reports.put(id, List.of(failure));
                messages.send(p, "edit-error", failure);
            }
        }
    }

    public void command(@NonNull Player p, String @NonNull [] args) {
        val id = p.getUniqueId();
        val s = sessions.get(id);
        try {
            if (args[0].equals("import")) {
                startImport(p, args);
                return;
            }
            require(args.length >= 2, "/nd edit open <关卡> 或 " + COMMANDS);
            if (args[1].equals("open")) {
                idle(p);
                require(args.length == 3, "需要关卡名");
                val source = service.challenges.source(args[2]);
                val map = service.map(EncounterPlan.text(parse(source.text()), "template"));
                unlocked(args[2], map.id(), null);
                sessions.put(id, new Session(args[2], map, source, service.claim(map.id())));
                messages.send(p, "edit-loading");
                return;
            }
            require(s != null, "请先 /nd edit open <关卡>");
            if (args[1].equals("cancel")) {
                cancel(p);
                return;
            }
            if (args[1].equals("info")) {
                val state = status(id);
                messages.send(p, "edit-status", state.encounter(), state.phase(), state.changes(), state.instance(),
                        state.backup() == null ? "-" : state.backup(), state.error() == null ? "-" : state.error());
                return;
            }
            s.ready(p);
            s.error = null;
            val at = p.getLocation();
            val point = s.selected == null ? List.of(at.getBlockX(), at.getBlockY(), at.getBlockZ()) : s.selected;
            s.edit(p, args, point);
        } catch (RuntimeException | LinkageError e) {
            if (s == null) messages.send(p, "edit-error", e.getMessage());
            else s.failed(p, e);
        }
    }

    void tick() {
        if (!imports.isEmpty()) finishImports();
        if (sessions.isEmpty()) return;
        for (val entry : List.copyOf(sessions.entrySet())) {
            val s = entry.getValue();
            val p = Bukkit.getPlayer(entry.getKey());
            if (p == null || !can(p, "view") || p.isDead() || s.fresh && !can(p, "terrain")
                    || s.dungeon != null && p.getWorld() != s.dungeon.world()) s.closing = true;
            try {
                if (s.capture != null && !s.closing) s.capture(p);
                if (s.write != null) {
                    if (!s.write.isDone()) continue;
                    val task = s.write;
                    s.write = null;
                    val result = task.join();
                    s.backup = result.backup();
                    // 文件已原子写入。再次检查同一批注册和参数，失败时不替换运行中的规则。
                    val problem = s.generation == service.challenges.generation ? s.recheck() : "模板已改变";
                    if (problem == null) {
                        if (result.map() != null) {
                            service.addMap(result.map());
                            s.map = result.map();
                            s.fresh = false;
                            if (s.output != null) s.originals.clear();
                        }
                        s.draft = s.next;
                        service.challenges.install(s.name, s.pending, s.draft);
                        s.error = null;
                        plugin.getLogger().info("发布 encounters/" + s.name + ".yml 编辑者 " + entry.getKey() + " 备份 " + s.backup);
                    } else {
                        s.closing = true;
                        s.failed(p, new IllegalStateException(problem + "，文件已写入，恢复依赖后请重载"));
                    }
                    s.base = s.draft.text();
                    s.output = null;
                    s.script = s.layout = false;
                    s.history.clear();
                    if (p != null) {
                        messages.send(p, problem == null ? "edit-published" : "edit-written");
                        if (s.backup == null) messages.send(p, "edit-new", s.name);
                        else messages.send(p, "edit-backup", s.backup);
                    }
                }
                if (s.closing) {
                    if (p != null && (service.inside(p) || Recovery.matches(p, s.claim.id())) && !service.returnMember(p)) continue;
                    if (service.exists(s.claim.id()) && service.retire(s.claim.id()).isCompletedExceptionally()) continue;
                    sessions.remove(entry.getKey());
                } else if (s.dungeon == null && s.claim.ready().isDone()) {
                    s.dungeon = s.claim.ready().join();
                    s.entering = true;
                    try {
                        require(service.enter(p, s.claim.id()), "无法进入编辑世界");
                    } finally {
                        s.entering = false;
                    }
                    s.preview(s.compile(s.draft));
                    messages.send(p, "edit-open", s.name, s.map.id());
                } else if (s.read != null && s.read.isDone()) {
                    val task = s.read;
                    s.read = null;
                    val apply = task.join();
                    require(s.generation == service.challenges.generation, "模板已重载");
                    require(can(p, "script"), "需要脚本权限");
                    apply.accept(p);
                }
            } catch (RuntimeException | LinkageError e) {
                s.capture = null;
                s.output = null;
                s.changed.clear();
                s.failed(p, e);
                if (s.dungeon == null || p == null || p.getWorld() != s.dungeon.world()) s.closing = true;
            }
        }
    }

    private final class Session {
        final @NonNull String name;
        @NonNull Template map;
        DungeonService.@NonNull Claim claim;
        final @NonNull EncounterFiles files;
        final long generation = service.challenges.generation;
        final @NonNull ArrayDeque<Draft> history = new ArrayDeque<>();
        final @NonNull Map<Point, BlockData> originals = new HashMap<>();
        @NonNull String base;
        @NonNull Draft draft;
        @Nullable List<Integer> first, second;
        @Nullable Dungeon dungeon;
        @Nullable String error;
        @Nullable UUID backup;
        @Nullable ChallengeRules pending;
        DungeonProviders.@Nullable Binding pendingProviders;
        @Nullable CompletableFuture<TerrainFiles.Result> write;
        @Nullable CompletableFuture<Consumer<Player>> read;
        boolean entering, closing, fresh, script, layout;
        @Nullable String output;
        @Nullable Draft next;
        String @Nullable [] selector;
        @Nullable List<Integer> selected;
        @Nullable ArrayDeque<Long> capture;
        final @NonNull Map<Long, byte[]> changed = new HashMap<>();

        void ready(@NonNull Player p) {
            service.stable();
            require(status(p.getUniqueId()).phase() == Phase.EDITING && p.getWorld() == dungeon.world() && !p.isDead(),
                    "请等待编辑世界或文件操作完成");
            require(generation == service.challenges.generation, "模板已重载，请取消后重新打开");
        }

        Session(@NonNull String name, @NonNull Template map, @NonNull Draft source, DungeonService.@NonNull Claim claim) {
            this.name = name;
            this.map = map;
            this.claim = claim;
            files = new EncounterFiles(plugin.getDataFolder().toPath(), name);
            draft = source;
            base = source.text();
        }

        void failed(@Nullable Player p, @NonNull Throwable failure) {
            error = "encounters/" + name + ".yml " + failure.getMessage();
            plugin.getLogger().warning(error);
            if (p != null) messages.send(p, "edit-error", error);
        }

        @NonNull ChallengeRules compile(@NonNull Draft source) {
            return service.challenges.compile(map, parse(source.text()), source.items());
        }

        // 工作线程只接触独立的 YAML 和已发布的命名条件，应用结果前由 tick 复核会话。
        void prepare(@NonNull Supplier<String> input, @NonNull BiConsumer<Player, Draft> apply) {
            val named = service.challenges.getItems();
            read = CompletableFuture.supplyAsync(() -> {
                val text = input.get();
                val prepared = new Draft(text, new ItemRules(parse(text), named));
                return player -> apply.accept(player, prepared);
            }, worker);
        }

        void preview(@NonNull ChallengeRules rule) {
            val world = dungeon.world();
            originals.forEach((at, data) -> at.center(world).getBlock().setBlockData(data, false));
            originals.clear();
            if (rule.encounter() == null) return;
            for (val at : rule.encounter().blocks.keySet()) originals.put(at, at.center(world).getBlock().getBlockData());
            rule.encounter().apply(world);
        }

        void change(@NonNull Draft source) {
            if (history.size() == 32) history.removeFirst();
            history.addLast(draft);
            draft = source;
        }

        @Nullable String recheck() {
            pendingProviders.recheck();
            return Challenges.missing(pending, pendingProviders);
        }

        void validate(@NonNull ChallengeRules rule, DungeonProviders.@NonNull Binding providers) {
            require(fresh || service.map(map.id()) == map, "模板已过期");
            val problem = Challenges.missing(rule, providers);
            if (problem != null) throw new IllegalArgumentException(problem);
            val world = dungeon.world();
            preview(rule);
            require(DungeonService.safe(map.spawn(world)), "地图入口不安全");
            require(DungeonService.safe(new Point(rule.x(), rule.y(), rule.z()).center(world)), "challenge.finish 终点不安全");
            if (rule.encounter() == null) return;
            require(DungeonService.safe(rule.encounter().spawn.center(world)), "spawn 出生点不安全");
            rule.encounter().waves.forEach((id, wave) -> {
                for (val pack : wave.packs()) {
                    long count = pack.positions().stream().filter(at -> DungeonService.safe(at.center(world))).count();
                    require(count >= pack.amount(), "waves." + id + ".positions 安全位置不足");
                }
            });
            rule.encounter().devices.forEach((id, device) ->
                    require(device.accepts(device.at().center(world).getBlock()), "interactions." + id + ".at 与目标不符"));
            for (val id : rule.encounter().doors.keySet()) {
                if (rule.encounter().doors.get(id).isAir()) continue;
                val box = rule.encounter().regions.get(id);
                for (int x = box.min().x(); x <= box.max().x(); x++) for (int z = box.min().z(); z <= box.max().z(); z++) {
                    for (int y = box.min().y(); y <= box.max().y(); y++)
                        require(world.getBlockAt(x, y, z).isEmpty(), "doors." + id + " 被占用");
                }
            }
        }

        void restore(@NonNull Player p, @NonNull Draft source) {
            val yaml = parse(source.text());
            val target = service.map(EncounterPlan.text(yaml, "template"));
            if (target == map) {
                preview(compile(source));
                change(source);
            } else {
                require(draft.text().equals(base), "跨地图回滚前请撤销或取消未发布的修改");
                unlocked(name, target.id(), this);
                service.challenges.compile(target, yaml, source.items());
                require(service.returnMember(p), "无法离开编辑世界");
                service.retire(claim.id());
                dungeon = null;
                map = target;
                claim = service.claim(target.id());
                draft = source;
                originals.clear();
                history.clear();
                first = second = selected = null;
            }
            selector = null;
            script = true;
            messages.send(p, "edit-history");
        }

        void checkReserves() {
            for (val id : service.templates()) {
                val t = service.map(id);
                if (t.reserves().containsKey(name)) Challenges.checkReserve(t, name, pending);
            }
        }

        void authorize(@NonNull Player p, boolean terrain) {
            require(can(p, "publish") && (!script || can(p, "script")) && (!layout || can(p, "layout"))
                    && (!terrain || can(p, "terrain")), "缺少发布权限或草稿所需的权限已撤销");
        }

        void capture(@NonNull Player p) {
            authorize(p, true);
            require(generation == service.challenges.generation, "模板已改变");
            if (!capture.isEmpty()) {
                long key = capture.remove();
                try {
                    val bytes = Terrain.capture(dungeon.world(), (int) key, (int) (key >> 32));
                    require(bytes.length <= 8 << 20 && changed.values().stream().mapToLong(b -> b.length).sum() + bytes.length <= 256L << 20,
                            "编辑地形过大");
                    changed.put(key, bytes);
                } catch (java.io.IOException failure) {
                    throw new java.io.UncheckedIOException(failure);
                }
                if (!capture.isEmpty()) return;
            }
            capture = null;
            val unavailable = recheck();
            if (unavailable != null) throw new IllegalArgumentException(unavailable);
            val target = output == null ? map : map.edition(output, map.terrain());
            val previous = fresh ? null : base;
            val text = next.text();
            val blocks = Map.copyOf(changed);
            changed.clear();
            val version = Bukkit.getUnsafe().getDataVersion();
            write = CompletableFuture.supplyAsync(() -> TerrainFiles.publish(files, target, version, blocks, previous, text), worker);
        }

        void edit(@NonNull Player p, String @NonNull [] args, @NonNull List<Integer> xyz) {
            val op = args[1];
            val arg = args.length > 2 ? args[2] : "";
            switch (op) {
                case "panel" -> {
                    require(args.length == 2 || can(p, "script"), "查看对象明细需要脚本权限");
                    EditNodes.panel(p, name, parse(draft.text()), args, messages);
                    return;
                }
                case "select" -> {
                    require(can(p, "layout"), "需要布局权限");
                    require(List.of("off", "corners", "position", "device", "wave", "block").contains(arg),
                            "select off | corners | position | device <名> | wave <名> add | block <材质>");
                    selector = arg.equals("off") ? null : java.util.Arrays.copyOfRange(args, 1, args.length);
                    selected = null;
                    messages.send(p, "edit-select", arg);
                    return;
                }
                case "check", "publish" -> {
                    val rule = compile(draft);
                    val providers = service.providers().new Binding();
                    validate(rule, providers);
                    if (op.equals("check")) {
                        messages.send(p, "edit-checked");
                        return;
                    }
                    require(args.length <= 3, "publish [新地图名]");
                    val bake = args.length == 3;
                    authorize(p, fresh || bake);
                    require(fresh || bake || !draft.text().equals(base), "没有待发布的改动");
                    val previous = base;
                    val text = draft.text();
                    pending = rule;
                    pendingProviders = providers;
                    next = draft;
                    if (bake) {
                        require(!fresh && !map.terrain().empty() && (rule.encounter() == null || !rule.encounter().parameters.containsKey("map")),
                                "仅支持已发布的固定 region 地图");
                        require(EncounterPlan.id(arg) && !service.templates().contains(arg), "需要未占用的地图 ID");
                        unlocked(name, arg, this);
                        val yaml = parse(text);
                        yaml.set("template", arg);
                        yaml.set("blocks", null);
                        next = new Draft(yaml.saveToString(), draft.items());
                        pending = service.challenges.compile(map.edition(arg, map.terrain()), parse(next.text()), next.items());
                        checkReserves();
                        output = arg;
                        capture = rule.encounter() == null ? new ArrayDeque<>() : new ArrayDeque<>(rule.encounter().blocks.keySet().stream()
                                .map(at -> Area.key(at.x() >> 4, at.z() >> 4)).distinct().toList());
                    } else if (fresh) capture = new ArrayDeque<>();
                    else {
                        checkReserves();
                        write = CompletableFuture.supplyAsync(() -> new TerrainFiles.Result(null, files.publish(previous, text)), worker);
                    }
                    return;
                }
                case "rollback" -> {
                    require(!fresh && can(p, "script"), "读取旧版需要已有玩法和脚本权限");
                    val revision = UUID.fromString(arg);
                    prepare(() -> files.restore(revision), this::restore);
                    return;
                }
                case "undo" -> {
                    require((!script || can(p, "script")) && (!layout || can(p, "layout")), "缺少草稿编辑权限");
                    require(!history.isEmpty(), "没有可撤销的改动");
                    preview(compile(history.getLast()));
                    draft = history.removeLast();
                    messages.send(p, "edit-undo");
                    return;
                }
            }
            val yaml = parse(draft.text());
            boolean position = List.of("region", "spawn", "finish", "pos1", "pos2", "device", "wave", "block").contains(op);
            require(can(p, position ? "layout" : "script"), position ? "需要布局权限" : "需要脚本权限");
            EncounterPlan.point(map, xyz, false);
            switch (op) {
                case "pos1", "pos2" -> {
                    if (op.equals("pos1")) first = xyz;
                    else second = xyz;
                    selected = null;
                    messages.send(p, "edit-point", op, xyz);
                    return;
                }
                case "region" -> {
                    require(first != null && second != null && arg.matches("[a-z0-9][a-z0-9_-]{0,47}"), "先选两个角点并指定区域名");
                    yaml.set("regions." + arg, List.of(first, second));
                    if (yaml.getComments("regions").isEmpty()) yaml.setComments("regions", List.of("命名区域。"));
                    yaml.setComments("regions." + arg, List.of("编辑器选定的两个区域角点。"));
                }
                case "spawn" -> {
                    yaml.set("spawn", xyz);
                    yaml.setComments("spawn", List.of("本关卡的出生脚部坐标。"));
                }
                case "finish" -> {
                    yaml.set("challenge.finish-x", xyz.get(0));
                    yaml.set("challenge.finish-y", xyz.get(1));
                    yaml.set("challenge.finish-z", xyz.get(2));
                }
                case "block" -> {
                    val material = Material.valueOf(arg);
                    require(EncounterPlan.palette(material), "不支持的材质");
                    val path = "blocks." + xyz.get(0) + "_" + (xyz.get(1) - 1) + "_" + xyz.get(2);
                    yaml.set(path, arg);
                    yaml.setComments("blocks", List.of("入场前只在本关卡实例应用的方块。"));
                    yaml.setComments(path, List.of("按 X、Y、Z 指定的方块材质。"));
                }
                case "wave", "device" -> {
                    val path = (op.equals("wave") ? "waves." : "interactions.") + arg;
                    require((op.equals("wave") ? EditNodes.pack(path) : EncounterPlan.id(arg))
                            && yaml.isConfigurationSection(path), "未知波次或机关");
                    if (op.equals("device")) yaml.set(path + ".at", xyz);
                    else {
                        require(args.length >= 4 && yaml.isList(path + ".positions"), "wave <名称> add | 序号 | remove 序号");
                        val positions = new ArrayList<Object>(yaml.getList(path + ".positions", List.of()));
                        if (args[3].equals("add")) positions.add(xyz);
                        else if (args[3].equals("remove") && args.length == 5) positions.remove(Integer.parseInt(args[4]) - 1);
                        else positions.set(Integer.parseInt(args[3]) - 1, xyz);
                        yaml.set(path + ".positions", positions);
                    }
                }
                default -> {
                    if (EditNodes.edit(yaml, xyz, args)) {
                        val text = yaml.saveToString();
                        prepare(() -> text, (player, source) -> update(player, source, op, arg, xyz, false));
                        return;
                    }
                }
            }
            update(p, new Draft(yaml.saveToString(), draft.items()), op, arg, xyz, position);
        }

        void update(@NonNull Player p, @NonNull Draft source, @NonNull String op, @NonNull String arg,
                    @NonNull List<Integer> xyz, boolean position) {
            val rule = compile(source);
            if (op.equals("block") || op.equals("delete") && arg.startsWith("blocks.")) {
                try {
                    preview(rule);
                } catch (RuntimeException e) {
                    preview(compile(draft));
                    throw e;
                }
            }
            if (position) layout = true;
            else script = true;
            selected = null;
            change(source);
            messages.send(p, "edit-updated", op, xyz);
        }
    }
}
