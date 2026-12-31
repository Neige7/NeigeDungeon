package pers.neige.dungeon.runtime;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import lombok.NonNull;
import lombok.val;
import net.kyori.adventure.util.TriState;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.Dungeon;
import pers.neige.dungeon.NeigeDungeonPlugin;
import pers.neige.dungeon.api.ChallengeStatus;
import pers.neige.dungeon.api.EditStatus;
import pers.neige.dungeon.command.DungeonCommands;
import pers.neige.dungeon.config.Template;
import pers.neige.dungeon.platform.ConfigSwap;
import pers.neige.dungeon.platform.VoidGenerator;
import pers.neige.dungeon.platform.WorldAccess;
import pers.neige.dungeon.runtime.challenge.PlayPolicy;
import pers.neige.dungeon.runtime.challenge.Recovery;
import pers.neige.dungeon.runtime.item.DungeonItems;
import pers.neige.dungeon.runtime.party.TeamMenu;

/** 公共 API 在主线程调用，异步任务只处理文件、只读模板和受支持的票据传播。 */
public final class DungeonService implements Listener {
    private final @NonNull JavaPlugin plugin;
    final @NonNull Challenges challenges;
    private final @NonNull DungeonEditor editor;
    private final @NonNull DungeonProviders providers = new DungeonProviders();
    private final @NonNull ExecutorService worker = Executors.newFixedThreadPool(2, task -> {
        val thread = new Thread(task, "NeigeDungeon-IO");
        thread.setDaemon(true);
        return thread;
    });
    private final @NonNull Map<UUID, Instance> instances = new LinkedHashMap<>();
    private final @NonNull ArrayDeque<Slot> vacancies = new ArrayDeque<>();
    private final @NonNull Map<String, Counts> counts = new HashMap<>();
    private @Nullable Instance filling;
    private int chunkLimit, reservedChunks;
    private long tick;
    private final @NonNull Map<World, Instance> publishing = new IdentityHashMap<>();
    private final @NonNull ArrayDeque<Instance> deferred = new ArrayDeque<>();
    private final @NonNull Map<UUID, Location> returns = new HashMap<>();
    private @NonNull Map<String, Template> templates = Map.of();
    private record Reload(Template.@NonNull Catalog catalog, Challenges.@NonNull Preparation games, byte @Nullable [] defaults) {}
    private @Nullable CompletableFuture<Reload> loading;
    private byte @Nullable [] paperDefaults;
    private @Nullable CompletableFuture<Void> reloadResult;
    private boolean stopping;
    private @Nullable ConfigSwap configSwap;

    public DungeonService(@NonNull NeigeDungeonPlugin plugin) {
        this.plugin = plugin;
        challenges = new Challenges(plugin, this);
        editor = new DungeonEditor(this, plugin, worker, challenges.messages);
        new DungeonCommands(plugin, this, challenges, editor, new TeamMenu(plugin, challenges)).register();
        Bukkit.getPluginManager().registerEvents(editor, plugin);
        Bukkit.getPluginManager().registerEvents(challenges.events, plugin);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    private void check() {
        if (!Bukkit.isPrimaryThread() || stopping) throw new IllegalStateException("请在插件启用期间从 Paper 主线程调用");
    }

    public @NonNull DungeonProviders providers() {
        check();
        return providers;
    }

    public @Nullable String variable(@NonNull UUID player, @NonNull String key) {
        check();
        return challenges.variable(player, key);
    }

    /** 当前关卡的只读计数快照。允许留位期间查询，未入场、无关卡或已结束时返回空表。 */
    public @NonNull Map<String, Integer> numbers(@NonNull UUID player) {
        check();
        return challenges.numbers(player);
    }

    public @Nullable EditStatus edit(@NonNull UUID player) {
        check();
        return editor.status(player);
    }

    /** 仅限当前制作者最近一次离线盘点或预览结果，不包含旧脚本正文。 */
    public @NonNull List<String> importReport(@NonNull UUID player) {
        check();
        return editor.reports.getOrDefault(player, List.of());
    }

    void stable() {
        check();
        if (loading != null || challenges.generation == 0) throw new IllegalStateException("请等待模板预热成功");
    }

    @NonNull Claim preview(@NonNull Template template) {
        stable();
        if (configSwap == null && template.configSwap()) {
            try {
                configSwap = new ConfigSwap();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        val instance = new Instance(template, null);
        return new Claim(instance.id, instance.ready.copy());
    }

    void addMap(@NonNull Template template) {
        val updated = new LinkedHashMap<>(templates);
        updated.put(template.id(), template);
        templates = Map.copyOf(updated);
    }

    @NonNull Template map(@NonNull String id) {
        if (loading != null) throw new IllegalStateException("正在预热模板");
        return java.util.Objects.requireNonNull(templates.get(id), "地图未载入");
    }

    public @NonNull Set<String> templates() {
        check();
        return templates.keySet();
    }

    /** 查询玩家已锁定的挑战，直到对应世界彻底关闭为止。 */
    public @Nullable ChallengeStatus challenge(@NonNull UUID player) {
        check();
        return challenges.status(player);
    }

    public @NonNull List<Dungeon> active() {
        check();
        return instances.values().stream().filter(Instance::available).map(i -> i.dungeon).toList();
    }

    public @NonNull Map<UUID, String> states() {
        check();
        val result = new LinkedHashMap<UUID, String>();
        instances.forEach((id, i) -> result.put(id, i.template.id() + " " + i.phase + (i.reserve == null ? ""
                : i.reserve.game.isEmpty() ? " 预备" : " 预备/" + i.reserve.game)));
        return result;
    }

    /** 只读取当前世界原图边界内已加载的区块，不触发加载，也不改写模板。 */
    public @NonNull List<List<Integer>> loadedChunks(@NonNull World world) {
        check();
        val instance = instance(world);
        if (instance == null || !instance.available() || world != instance.world) throw new IllegalArgumentException("请在已领取的副本内执行");
        val result = new java.util.ArrayList<List<Integer>>();
        instance.template.area().each((x, z) -> {
            if (world.isChunkLoaded(x, z)) result.add(List.of(x, z));
        });
        return List.copyOf(result);
    }

    public @NonNull CompletableFuture<Void> reload() {
        check();
        if (loading != null) return CompletableFuture.failedFuture(new IllegalStateException("正在预热模板"));
        if (editor.saving()) return CompletableFuture.failedFuture(new IllegalStateException("正在发布关卡"));
        val root = plugin.getDataFolder().toPath();
        int version = Bukkit.getUnsafe().getDataVersion();
        val previous = templates;
        val games = challenges.new Preparation();
        val defaults = ConfigSwap.defaultsFile();
        reloadResult = new CompletableFuture<>();
        loading = CompletableFuture.supplyAsync(() -> {
            try {
                val catalog = Template.load(root, version, previous);
                games.load(catalog, previous);
                return new Reload(catalog, games, defaults != null && Files.isRegularFile(defaults) ? Files.readAllBytes(defaults) : null);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, worker);
        return reloadResult.copy();
    }

    private void publish(@NonNull Reload reload) throws ReflectiveOperationException {
        val catalog = reload.catalog;
        val install = reload.games.prepare(catalog);
        val maps = reload.games.activeMaps(catalog);
        boolean reuse = configSwap != null && paperDefaults != null && java.util.Arrays.equals(paperDefaults, reload.defaults)
                && configSwap.current();
        val swap = !maps.values().stream().anyMatch(Template::configSwap) ? null : reuse ? configSwap : new ConfigSwap();
        val needed = new LinkedHashMap<Slot, Integer>();
        maps.values().forEach(t -> t.reserves().forEach((game, amount) -> needed.put(new Slot(t, game, 0), amount)));

        // 校验完成后一次切换。领取过的实例从不换模板，旧补位任务释放额度时也不能再入新队列。
        configSwap = swap;
        paperDefaults = reload.defaults;
        templates = maps;
        chunkLimit = catalog.config().chunkLimit();
        counts.clear();
        vacancies.clear();
        for (val i : instances.values()) {
            if (i.reserve == null || i.retire) continue;
            val next = templates.get(i.template.id());
            if (reuse && next != null && next.compatible(i.template) && i.phase == Phase.READY) {
                val slot = new Slot(next, i.reserve.game, 0);
                int left = needed.getOrDefault(slot, 0);
                if (left > 0) {
                    i.reserve = slot;
                    needed.put(slot, left - 1);
                    continue;
                }
            }
            i.retire = true;
        }
        needed.forEach((slot, amount) -> {
            for (int n = 0; n < amount; n++) vacancies.add(slot);
        });
        install.run();
    }

    private void publish() {
        if (loading == null || !loading.isDone()) return;
        val task = loading;
        val result = reloadResult;
        try {
            publish(task.join());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            loading = null;
            reloadResult = null;
            result.completeExceptionally(e instanceof CompletionException ? e.getCause() : e);
            return;
        }
        loading = null;
        reloadResult = null;
        replenish();
        result.complete(null);
    }

    private record Slot(@NonNull Template template, @NonNull String game, long retry) {}

    private static final class Counts {
        long hits, preparing, cold, delivered, waitNanos, failures;
    }

    /** 从成功重载起的只读统计。领取包含手动创建与编辑，不计后台补位。 */
    public record PoolStatus(int target, int ready, int preparing, int chunksPerWorld, long hits,
                             long pendingClaims, long coldClaims, long delivered, long waitNanos, long failures) {}

    public @NonNull PoolStatus pool(@NonNull String map) {
        check();
        val template = templates.get(map);
        if (template == null) throw new IllegalArgumentException("未载入模板 " + map);
        int ready = 0, preparing = 0;
        for (val i : instances.values()) {
            if (i.reserve == null || i.reserve.template != template || i.retire || i.phase == Phase.FAILED) continue;
            if (i.phase == Phase.READY) ready++;
            else preparing++;
        }
        val c = counts.computeIfAbsent(map, ignored -> new Counts());
        return new PoolStatus(template.reserves().values().stream().mapToInt(Integer::intValue).sum(), ready, preparing,
                template.ticking().cost(), c.hits, c.preparing, c.cold, c.delivered, c.waitNanos, c.failures);
    }

    // 同时最多一份未领取的预备任务。旧目录的额度只在清理成功后释放。
    private void replenish() {
        if (stopping || loading != null || filling != null || vacancies.isEmpty()) return;
        for (int n = vacancies.size(); n > 0; n--) {
            val slot = vacancies.removeFirst();
            int cost = slot.template.ticking().cost();
            if (slot.retry > tick || chunkLimit > 0 && reservedChunks + cost > chunkLimit) {
                vacancies.addLast(slot);
                continue;
            }
            try {
                filling = new Instance(slot.template, slot);
                reservedChunks += cost;
            } catch (RuntimeException | LinkageError e) {
                retry(slot);
                plugin.getLogger().log(Level.SEVERE, "预备失败 " + slot.template.id(), e);
            }
            break;
        }
    }

    private void retry(@NonNull Slot slot) {
        counts.computeIfAbsent(slot.template.id(), ignored -> new Counts()).failures++;
        vacancies.addLast(new Slot(slot.template, slot.game, tick + 200));
    }

    /** 持票区已达 ENTITY_TICKING 且所需邻区可用后交付。不要在服务器线程阻塞等待。 */
    public @NonNull CompletableFuture<Dungeon> create(@NonNull String templateId) {
        check();
        try {
            return claim(templateId).ready();
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    record Claim(@NonNull UUID id, @NonNull CompletableFuture<Dungeon> ready) {}

    @NonNull Claim claim(@NonNull String templateId) {
        return claim(templateId, "");
    }

    @NonNull Claim claim(@NonNull String templateId, @NonNull String game) {
        check();
        long start = System.nanoTime();
        val template = templates.get(templateId);
        if (template == null) throw new IllegalArgumentException("未载入模板 " + templateId);
        Instance chosen = null;
        int best = 0;
        for (val i : instances.values()) {
            if (i.reserve == null || i.reserve.template != template || i.retire || i.phase == Phase.FAILED) continue;
            val owner = i.reserve.game;
            if (!owner.isEmpty() && !owner.equals(game)) continue;
            int score = (i.phase == Phase.READY ? 3 : 1) + (owner.isEmpty() ? 0 : 1);
            if (score > best) {
                chosen = i;
                best = score;
            }
        }
        val tally = counts.computeIfAbsent(templateId, ignored -> new Counts());
        if (chosen == null) {
            tally.cold++;
            chosen = new Instance(template, null);
        } else {
            if (chosen.phase == Phase.READY) tally.hits++;
            else tally.preparing++;
            vacancies.addLast(chosen.reserve);
            reservedChunks -= template.ticking().cost();
            chosen.reserve = null;
            if (filling == chosen) filling = null;
            replenish();
        }
        chosen.ready.thenRun(() -> {
            tally.delivered++;
            tally.waitNanos += System.nanoTime() - start;
        });
        return new Claim(chosen.id, chosen.ready.copy());
    }

    public @NonNull CompletableFuture<Void> destroy(@NonNull UUID id) {
        check();
        if (editor.owns(id)) return CompletableFuture.failedFuture(new IllegalStateException("编辑世界由系统回收"));
        if (challenges.owns(id)) return CompletableFuture.failedFuture(new IllegalStateException("挑战由系统回收，请用 /nd abort 终止"));
        return retire(id);
    }

    boolean exists(@NonNull UUID id) {
        return instances.containsKey(id);
    }

    @NonNull CompletableFuture<Void> retire(@NonNull UUID id) {
        val i = instances.get(id);
        if (i == null) return CompletableFuture.failedFuture(new IllegalArgumentException("实例不存在"));
        if (i.retire) return i.closed.copy();
        if (i.world != null && !i.world.getPlayers().isEmpty()) {
            return CompletableFuture.failedFuture(new IllegalStateException("请先让玩家离开副本"));
        }
        i.retire = true;
        return i.closed.copy();
    }

    public boolean enter(@NonNull Player player, @NonNull UUID id) {
        check();
        val i = instances.get(id);
        if (i == null || !i.available() || !player.isOnline() || inside(player)
                || !editor.permitted(player.getUniqueId(), id, false) || !challenges.permitted(player.getUniqueId(), id, false)) return false;
        val origin = player.getLocation();
        val spawn = challenges.spawn(i.dungeon);
        if (!safe(spawn) || !challenges.owns(id) && Recovery.pending(player)) return false;
        val uid = player.getUniqueId();
        boolean challenge = challenges.owns(id);
        boolean editing = editor.owns(id);
        if (editing && !Recovery.begin(player, id, PlayPolicy.DEFAULT)) return false;
        WorldAccess.reservePlayerIndex(spawn.getWorld());
        if (!player.teleport(spawn.clone()) || player.getWorld() != i.world) return false;
        if ((challenge || editing) && player.getLocation().distanceSquared(spawn) > 0.01) return false;
        if (!challenge && !editing) returns.put(uid, origin);
        return true;
    }

    public static boolean safe(@NonNull Location at) {
        val feet = at.getBlock();
        val head = feet.getRelative(0, 1, 0);
        val ground = feet.getRelative(0, -1, 0);
        return feet.isPassable() && head.isPassable() && !feet.isLiquid() && !head.isLiquid()
                && ground.getType().isSolid() && switch (ground.getType()) {
                    case MAGMA_BLOCK, CACTUS, CAMPFIRE, SOUL_CAMPFIRE -> false;
                    default -> true;
                } && switch (feet.getType()) {
                    case FIRE, SOUL_FIRE, POWDER_SNOW, SWEET_BERRY_BUSH -> false;
                    default -> true;
                };
    }

    public boolean leave(@NonNull Player player) {
        check();
        if (editor.cancel(player)) return true;
        if (!challenges.allowLeave(player.getUniqueId())) return false;
        if (challenges.leave(player.getUniqueId(), ChallengeStatus.Result.LEFT)) return returnMember(player);
        return evacuate(player);
    }

    boolean inside(@NonNull Player player) {
        return instance(player.getWorld()) != null;
    }

    boolean onMap(@NonNull Dungeon dungeon, @NonNull Location at) {
        val instance = instances.get(dungeon.id());
        return instance != null && at.getWorld() == instance.world
                && instance.template.contains(at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }

    boolean returnMember(@NonNull Player player) {
        if (!inside(player) && !returns.containsKey(player.getUniqueId()) && !Recovery.returning(player)) return true;
        // 在死亡事件栈外重生。玩家一直停留在死亡画面也不能占住整局世界。
        if (player.isDead()) player.spigot().respawn();
        return !player.isDead() && restore(player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void join(@NonNull PlayerJoinEvent event) {
        val player = event.getPlayer();
        if (Recovery.returning(player) && !challenges.busy(player.getUniqueId())) Recovery.clean(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) challenges.join(player);
        });
    }

    @EventHandler
    public void disabled(@NonNull PluginDisableEvent event) {
        if (stopping || event.getPlugin() == plugin) return;
        // 在提供者或其实体登记插件关闭前回收该提供者创建的怪物。
        for (val provider : providers.release(event.getPlugin()))
            for (val game : List.copyOf(challenges.games.values())) game.removeMobs(provider);
    }

    public void recover(@NonNull Player player) {
        if (challenges.busy(player.getUniqueId()) || editor.status(player.getUniqueId()) != null || !Recovery.pending(player)) return;
        if (Recovery.returning(player)) {
            challenges.messages.send(player, returnMember(player) ? "returned" : "retry");
        } else Recovery.refund(player, challenges.messages);
    }

    private boolean evacuate(@NonNull Player player) {
        return inside(player) && restore(player);
    }

    private @NonNull Location destination(@NonNull Player player) {
        val previous = Recovery.returning(player) ? Recovery.origin(player) : returns.get(player.getUniqueId());
        if (previous != null && previous.isWorldLoaded() && instance(previous.getWorld()) == null
                && (!Recovery.returning(player) || safe(previous))) return previous;
        return Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    private boolean restore(@NonNull Player player) {
        if (Recovery.returning(player)) Recovery.clean(player);
        val target = destination(player);
        if (player.getWorld() != target.getWorld()) WorldAccess.reservePlayerIndex(target.getWorld());
        if (!player.getLocation().equals(target) && !player.teleport(target.clone())) return false;
        if (player.getWorld() != target.getWorld() || inside(player) || player.getLocation().distanceSquared(target) > 0.01) return false;
        if (Recovery.returning(player)) {
            if (!Recovery.mode(player) || player.getWorld() != target.getWorld()
                    || player.getLocation().distanceSquared(target) > 0.01) return false;
            Recovery.arrived(player);
            Recovery.refund(player, challenges.messages);
        }
        returns.remove(player.getUniqueId());
        return true;
    }

    private @Nullable Instance instance(@NonNull World world) {
        for (val i : instances.values()) if (i.world == world || i.name.equals(world.getName())) return i;
        return null;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void teleport(@NonNull PlayerTeleportEvent event) {
        if (event.getTo() == null) return;
        if (event.getFrom().getWorld() != event.getTo().getWorld() && challenges.restrictTravel(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        val target = instance(event.getTo().getWorld());
        if (target != null && (!target.available() || !editor.permitted(event.getPlayer().getUniqueId(),
                target.id, event.getFrom().getWorld() == target.world) || !challenges.permitted(event.getPlayer().getUniqueId(),
                target.id, event.getFrom().getWorld() == target.world))) event.setCancelled(true);
    }

    @EventHandler public void changed(@NonNull PlayerChangedWorldEvent event) {
        val id = event.getPlayer().getUniqueId();
        if (instance(event.getFrom()) != null) {
            Recovery.clean(event.getPlayer());
            challenges.leave(id, ChallengeStatus.Result.LEFT);
        }
        if (!inside(event.getPlayer()) && !challenges.busy(id)) returns.remove(id);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void mode(@NonNull org.bukkit.event.player.PlayerGameModeChangeEvent event) {
        if (event.getNewGameMode() != org.bukkit.GameMode.CREATIVE) return;
        val player = event.getPlayer();
        val policy = challenges.activePolicy(player);
        if (policy != null && policy.mode() != null && challenges.restrictTravel(player)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void command(@NonNull org.bukkit.event.player.PlayerCommandPreprocessEvent event) {
        val policy = challenges.activePolicy(event.getPlayer());
        if (policy == null || policy.blockedCommands().isEmpty()) return;
        val label = event.getMessage().substring(1).stripLeading().split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
        if (policy.blockedCommands().contains(label.substring(label.lastIndexOf(':') + 1))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void projectile(@NonNull org.bukkit.event.entity.ProjectileLaunchEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player p)) return;
        val policy = challenges.activePolicy(p);
        if (policy != null && policy.blockedProjectiles().contains(event.getEntityType())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void interact(@NonNull org.bukkit.event.player.PlayerInteractEvent event) {
        val policy = challenges.activePolicy(event.getPlayer());
        if (policy == null || event.getItem() == null) return;
        val type = event.getItem().getType();
        // 弩在射击前已把弹药拷进武器，不能仅依赖发射事件。
        if (policy.blocks(event.getItem()) || type == org.bukkit.Material.CROSSBOW && DungeonItems.localAmmo(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        if (!DungeonItems.bound(event.getItem())) return;
        val game = challenges.games.get(event.getPlayer().getWorld());
        val clicked = event.getClickedBlock();
        if (clicked != null && game != null && game.inputs.placing(clicked.getRelative(event.getBlockFace()), event.getItem())) return;
        if (clicked == null || game == null || !game.inputs.registered(clicked)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void blockedEntity(@NonNull org.bukkit.event.player.PlayerInteractEntityEvent event) {
        val policy = challenges.activePolicy(event.getPlayer());
        if (policy != null && policy.blocks(event.getPlayer().getInventory().getItem(event.getHand())))
            event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void blockedFood(@NonNull org.bukkit.event.player.PlayerItemConsumeEvent event) {
        val policy = challenges.activePolicy(event.getPlayer());
        if (policy != null && policy.blocks(event.getItem())) event.setCancelled(true);
    }

    @EventHandler public void quit(@NonNull PlayerQuitEvent event) {
        editor.cancel(event.getPlayer());
        val game = challenges.games.get(event.getPlayer().getWorld());
        if (game != null) game.inputs.release(event.getPlayer());
        if (challenges.quit(event.getPlayer().getUniqueId())) return;
        evacuate(event.getPlayer());
        returns.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void keepItems(@NonNull PlayerDeathEvent event) {
        val i = instance(event.getEntity().getWorld());
        if (i == null || !challenges.owns(i.id) || !challenges.busy(event.getEntity().getUniqueId())) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setKeepLevel(true);
        event.setDroppedExp(0);
        event.setShouldDropExperience(false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void death(@NonNull PlayerDeathEvent event) {
        challenges.death(event.getEntity());
    }

    @EventHandler(ignoreCancelled = true)
    public void damage(@NonNull EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player target) || !inside(target)) return;
        val source = event.getDamager() instanceof Projectile shot ? shot.getShooter() : event.getDamager();
        if (source instanceof Player attacker && challenges.parties.same(attacker, target)) event.setCancelled(true);
    }

    @EventHandler public void respawn(@NonNull PlayerRespawnEvent event) {
        val respawn = challenges.respawn(event.getPlayer());
        if (respawn != null) {
            event.setRespawnLocation(respawn);
            return;
        }
        val i = instance(event.getPlayer().getWorld());
        val target = instance(event.getRespawnLocation().getWorld());
        if (i != null && challenges.owns(i.id) || target != null && challenges.owns(target.id)) {
            event.setRespawnLocation(destination(event.getPlayer()));
        }
        else if (i != null && i.available()) event.setRespawnLocation(i.dungeon.spawn());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void unloading(@NonNull WorldUnloadEvent event) {
        val i = instance(event.getWorld());
        if (i != null && !i.unloading) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void release(@NonNull WorldUnloadEvent event) {
        val i = instance(event.getWorld());
        if (i != null && i.unloading) {
            i.storage.releaseRing();
            event.getWorld().removePluginChunkTickets(plugin);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void loaded(@NonNull ChunkLoadEvent event) {
        val i = publishing.get(event.getWorld());
        if (i == null || i.retire || stopping) return;
        val c = event.getChunk();
        int index = i.template.ticking().index(c.getX(), c.getZ());
        if (index < 0 || !i.unpublished.get(index)) return;
        i.unpublished.clear(index);
        if (!i.unpublished.isEmpty()) return;
        // 加载事件之后 Paper 还要更新邻区和走刻状态，退出发布调用栈再尝试交付。
        publishing.remove(event.getWorld());
        i.storage.enqueue(i::afterPublication);
    }

    @EventHandler
    public void endTick(@NonNull ServerTickEndEvent event) {
        // 每个出队时尚未就绪的实例只复查一次，之后由原逐刻调度接管。
        for (int n = deferred.size(); n > 0; n--) deferred.removeFirst().tryDeliver();
    }

    private void tick() {
        if (stopping || Bukkit.isTickingWorlds()) return;
        tick++;
        publish();
        editor.tick();
        challenges.tick();
        if (filling != null && filling.ready.isDone()) filling = null;
        replenish();
        boolean created = false;
        // 优先交付已领取的地图。仍然每刻最多构造一个世界。
        boolean requested = filling != null && filling.phase == Phase.FILES
                && instances.values().stream().anyMatch(i -> i.reserve == null && i.phase == Phase.FILES && !i.retire && i.task.isDone());
        for (val i : List.copyOf(instances.values())) {
            try {
                if (i.phase == Phase.FILES && i.task.isDone() && !i.retire) {
                    if (created || requested && i.reserve != null) continue;
                    created = true;
                }
                // 同步完成的准备步骤无需额外等待一个 tick。
                do {
                    i.advance();
                } while (i.task.isDone() && (i.phase == Phase.WARM || i.phase == Phase.TICKETS));
            } catch (Exception | LinkageError e) {
                i.fail(e instanceof CompletionException && e.getCause() != null ? e.getCause() : e);
            }
        }
    }

    private enum Phase { FILES, WARM, TICKETS, CHUNKS, READY, DRAIN, CLEANUP, FAILED }

    private final class Instance {
        final @NonNull UUID id = UUID.randomUUID();
        final @NonNull String name = "nd_" + id.toString().replace("-", "");
        final @NonNull Template template;
        final @NonNull WorldAccess storage;
        final @NonNull BitSet unpublished;
        final ConfigSwap.@Nullable Prepared staged;
        final @NonNull CompletableFuture<Dungeon> ready = new CompletableFuture<>();
        @NonNull CompletableFuture<Void> closed = new CompletableFuture<>();
        @NonNull CompletableFuture<Void> task;
        @NonNull Phase phase = Phase.FILES;
        @Nullable World world;
        @Nullable Dungeon dungeon;
        @Nullable Slot reserve;
        boolean retire, unloading, buildFailed;
        int drainTicks;
        long awaitingChunks;

        Instance(@NonNull Template template, @Nullable Slot reserve) {
            this.template = template;
            unpublished = template.immediateDelivery() ? template.ticking().pending() : new BitSet();
            this.reserve = reserve;
            val creator = new WorldCreator(name).type(WorldType.FLAT).generateStructures(false)
                    .keepSpawnLoaded(TriState.FALSE).generator(new VoidGenerator(template));
            storage = new WorldAccess(creator, template.terrain(), template.mainQueue());
            staged = template.configSwap() ? configSwap.new Prepared(storage) : null;
            task = CompletableFuture.runAsync(() -> {
                try {
                    storage.prepare();
                    if (staged != null) staged.prepare();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, worker);
            instances.put(id, this);
        }

        boolean available() { return phase == Phase.READY && reserve == null && !retire; }

        void afterPublication() {
            tryDeliver();
            if (!stopping && !retire && !ready.isDone()) deferred.addLast(this);
        }

        void tryDeliver() {
            if (stopping || retire || ready.isDone() || !task.isDone() || Bukkit.isTickingWorlds()
                    || (phase != Phase.TICKETS && phase != Phase.CHUNKS) || Bukkit.getWorld(name) != world) return;
            try {
                advance();
            } catch (Exception | LinkageError e) {
                fail(e instanceof CompletionException && e.getCause() != null ? e.getCause() : e);
            }
        }

        void advance() throws Exception {
            if (!task.isDone()) return;
            task.join();
            if (phase == Phase.CLEANUP) {
                instances.remove(id);
                if (reserve != null) {
                    reservedChunks -= template.ticking().cost();
                    if (templates.get(template.id()) == reserve.template) {
                        if (buildFailed) retry(reserve);
                        else vacancies.addLast(reserve);
                    }
                }
                closed.complete(null);
                return;
            }
            if (retire) {
                publishing.remove(world);
                if (!ready.isDone()) ready.completeExceptionally(new IllegalStateException("实例已撤销"));
                phase = Phase.DRAIN;
                if (world == null) {
                    cleanup();
                    return;
                }
                if (!storage.idle() && ++drainTicks < 200) return;
                if (!storage.idle()) throw new IllegalStateException("区块队列仍忙，请稍后重试");
                closeLevel(0);
                cleanup();
                return;
            }
            switch (phase) {
                case FILES -> {
                    world = staged == null ? storage.create() : staged.create();
                    if (world == null || world != Bukkit.getWorld(name)) throw new IllegalStateException("世界注册失败");
                    if (world.isAutoSave()) {
                        // WorldLoadEvent 期间被重新开启。只恢复刚登记的本实例，拒绝交付并正常排空。
                        world.setAutoSave(false);
                        throw new IllegalStateException("临时世界被开启自动保存");
                    }
                    task = storage.warm(worker);
                    phase = Phase.WARM;
                }
                case WARM -> {
                    if (template.immediateDelivery()) publishing.put(world, this);
                    task = storage.tickets(plugin, template.ticking(), worker);
                    phase = Phase.TICKETS;
                }
                case TICKETS, CHUNKS -> {
                    if (phase == Phase.TICKETS) awaitingChunks = tick;
                    // 只在票据任务结束后计时，失效的预备任务不能永久阻塞其他地图补位。
                    if (reserve != null && tick - awaitingChunks >= 1200) throw new IllegalStateException("预备区块发布超时");
                    phase = Phase.CHUNKS;
                    // 等级 31 的票已经驱动加载。每刻遇到首个未发布区块立即让出主线程。
                    val plan = template.ticking();
                    for (val cell : plan.getTickets()) {
                        if (!storage.entityTicking(cell.x(), cell.z())) {
                            requireTicket(cell.x(), cell.z());
                            return;
                        }
                    }
                    for (val cell : plan.getNeighbors()) {
                        if (!storage.published(cell.x(), cell.z(), cell.distance())) return;
                    }
                    for (val cell : plan.getTickets()) requireTicket(cell.x(), cell.z());
                    if (!template.terrain().empty() && !(plan.getSelection().isEmpty()
                            ? template.border() ? storage.covered(template.area()) : storage.reads() == template.area().count()
                            : storage.covered(plan.getSelection()))) {
                        throw new IllegalStateException("模板命中不足");
                    }
                    dungeon = new Dungeon(id, template.id(), world, template.x(), template.y(), template.z(),
                            template.targets(), storage.reads(), storage.assembled());
                    publishing.remove(world);
                    phase = Phase.READY;
                    ready.complete(dungeon);
                }
                default -> { }
            }
        }

        private void requireTicket(int x, int z) {
            if (!world.getPluginChunkTickets(x, z).contains(plugin)) {
                throw new IllegalStateException("副本票据丢失 " + x + "," + z);
            }
        }

        void closeLevel(long drainDeadline) {
            if (world == null || Bukkit.getWorld(name) != world || !world.getPlayers().isEmpty()
                    || !Bukkit.isPrimaryThread() || Bukkit.isTickingWorlds()) throw new IllegalStateException("实例无法安全卸载");
            // 正常退场由 advance 跨刻排空。停用时不再有下一刻，只处理本世界的主线程队列。
            if (drainDeadline != 0) {
                while (true) {
                    if (System.nanoTime() - drainDeadline >= 0 || Thread.currentThread().isInterrupted())
                        throw new IllegalStateException("停用时区块任务未排空，保留世界");
                    if (storage.pollMainTask()) continue;
                    if (storage.idle()) break;
                    java.util.concurrent.locks.LockSupport.parkNanos(100_000);
                }
                if (Bukkit.getWorld(name) != world || !world.getPlayers().isEmpty())
                    throw new IllegalStateException("排空区块任务期间实例状态已变化");
            }
            unloading = true;
            try {
                if (!storage.unload(world)) throw new IllegalStateException("世界卸载被取消");
                world = null;
                dungeon = null;
            } finally {
                unloading = false;
            }
        }

        void cleanup() {
            if (Bukkit.getWorld(name) != null) throw new IllegalStateException("实例仍在注册表中");
            phase = Phase.CLEANUP;
            task = CompletableFuture.runAsync(() -> {
                try {
                    storage.cleanup();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, worker);
        }

        void fail(@NonNull Throwable e) {
            if (phase == Phase.FILES && world == null) world = Bukkit.getWorld(name);
            task = CompletableFuture.completedFuture(null);
            if (phase == Phase.DRAIN || phase == Phase.CLEANUP) {
                phase = reserve == null && dungeon != null && Bukkit.getWorld(name) == world ? Phase.READY : Phase.FAILED;
                retire = false;
                drainTicks = 0;
                val previous = closed;
                closed = new CompletableFuture<>();
                previous.completeExceptionally(e);
                plugin.getLogger().warning(id + " " + e.getMessage());
            } else {
                buildFailed = true;
                retire = true;
                ready.completeExceptionally(e);
                plugin.getLogger().log(Level.SEVERE, "创建副本失败 " + id + " " + phase, e);
            }
        }
    }

    public void shutdown() {
        stopping = true;
        challenges.shutdown();
        providers.clear();
        publishing.clear();
        deferred.clear();
        val disabled = new IllegalStateException("NeigeDungeon 已停用");
        if (reloadResult != null) reloadResult.completeExceptionally(disabled);
        worker.shutdown();
        try {
            if (!worker.awaitTermination(30, TimeUnit.SECONDS)) {
                plugin.getLogger().severe("后台任务未结束，保留临时世界等待 Paper 关闭");
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        val drainDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        for (val i : List.copyOf(instances.values())) {
            i.ready.completeExceptionally(disabled);
            try {
                if (i.phase == Phase.CLEANUP) i.task.join();
                else {
                    if (i.world != null) {
                        for (val player : List.copyOf(i.world.getPlayers())) evacuate(player);
                        i.closeLevel(drainDeadline);
                    }
                    if (Bukkit.getWorld(i.name) != null) throw new IllegalStateException("保留已注册世界");
                    i.storage.cleanup();
                }
                i.closed.complete(null);
            } catch (Exception e) {
                i.closed.completeExceptionally(e);
                plugin.getLogger().log(Level.SEVERE, "未清理 " + i.storage.getDirectory(), e);
            }
        }
        instances.clear();
        vacancies.clear();
        counts.clear();
        filling = null;
        returns.clear();
        templates = Map.of();
    }
}
