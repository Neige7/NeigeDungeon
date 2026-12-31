package pers.neige.dungeon.platform;

import ca.spottedleaf.moonrise.common.PlatformHooks;
import ca.spottedleaf.moonrise.common.misc.NearbyPlayers;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkTaskScheduler;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import lombok.NonNull;
import lombok.val;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.util.CraftNamespacedKey;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.common.Area;
import pers.neige.dungeon.runtime.ChunkPlan;

public final class WorldAccess extends WorldFiles {
    private final @NonNull RegionStorageInfo info;
    private @Nullable ModernQueues queues;
    private @Nullable ServerLevel level;

    private final boolean fastQueue;

    @NonNull Object configKey() {
        return net.minecraft.resources.Identifier.withDefaultNamespace(creator.name());
    }

    public WorldAccess(@NonNull WorldCreator creator, @NonNull Terrain terrain, boolean fastQueue) {
        super(creator, terrain, ((CraftServer) Bukkit.getServer()).getServer().storageSource
                .getDimensionPath(CraftNamespacedKey.toResourceKey(Registries.DIMENSION, creator.key())));
        val key = CraftNamespacedKey.toResourceKey(Registries.DIMENSION, creator.key());
        info = new RegionStorageInfo(creator.name(), key, "chunk");
        this.fastQueue = fastQueue;
    }

    public static boolean supported() {
        return Bukkit.getVersion().startsWith("26.3-277-1f0289c");
    }

    /** GENERAL 半径至少为 32 + 1。仅预留空表容量，归属、回调和引用计数仍由 Moonrise 维护。 */
    public static void reservePlayerIndex(@NonNull World world) {
        if (world.getPlayerCount() != 0 || !(world instanceof CraftWorld craft)) return;
        try {
            val nearby = craft.getHandle().moonrise$getNearbyPlayers();
            val chunks = NearbyPlayers.class.getDeclaredField("byChunk");
            val lists = NearbyPlayers.class.getDeclaredField("directByChunk");
            if (chunks.trySetAccessible() && lists.trySetAccessible()
                    && chunks.get(nearby) instanceof Long2ReferenceOpenHashMap<?> map && map.isEmpty()
                    && lists.get(nearby) instanceof Long2ReferenceOpenHashMap<?>[] direct) {
                val general = direct[NearbyPlayers.NearbyMapType.GENERAL.ordinal()];
                if (!general.isEmpty()) return;
                map.ensureCapacity(67 * 67);
                general.ensureCapacity(67 * 67);
            }
        } catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {
            // 非标准构建仍由 Paper 自行扩容。
        }
    }

    @Override void open() throws IOException {
        if (java.nio.file.Files.exists(Path.of(creator.name()))) throw new IOException("存在同名旧存档");
    }
    @Override void closeUnused() {}

    public @NonNull World create() throws Exception {
        return ModernWorld.create(creator, directory, this);
    }

    @Override @NonNull RegionFile region(@NonNull Path path) throws IOException {
        return new RegionFile(info, path, path.getParent(), false) {
            @Override public boolean hasChunk(@NonNull ChunkPos pos) {
                return terrain.has(pos.x(), pos.z()) || super.hasChunk(pos);
            }
            @Override public boolean doesChunkExist(@NonNull ChunkPos pos) {
                return terrain.has(pos.x(), pos.z()) || super.doesChunkExist(pos);
            }
            @Override public @Nullable DataInputStream getChunkDataInputStream(@NonNull ChunkPos pos) throws IOException {
                val stream = terrain.stream(pos.x(), pos.z());
                if (stream == null) return super.getChunkDataInputStream(pos);
                reads.add(Area.key(pos.x(), pos.z()));
                return stream;
            }
        };
    }

    @SuppressWarnings("unchecked")
    void attach(@NonNull World world) throws ReflectiveOperationException {
        world.setAutoSave(false);
        level = ((CraftWorld) world).getHandle();
        queues = new ModernQueues(world);
        if (terrain.empty()) return;
        if (fastQueue) queue = new QueueAdapter(level, terrain);
        val controller = level.moonrise$getChunkDataController();
        val cache = controller.getCache();
        val field = RegionFileStorage.class.getDeclaredField("regionCache");
        field.setAccessible(true);
        val entries = (Long2ObjectLinkedOpenHashMap<Optional<RegionFile>>) field.get(cache);
        synchronized (cache) {
            if (controller.hasTasks() || !entries.isEmpty()) throw new IllegalStateException("区块存储已使用");
            for (long key : regions.keySet()) {
                if (cache.moonrise$doesRegionFileNotExistNoIO((int) key, (int) (key >> 32))) {
                    throw new IllegalStateException("区域已标记为不存在");
                }
            }
            regions.forEach((key, region) -> entries.putAndMoveToFirst(key.longValue(), Optional.of(region)));
            installed = true;
        }
    }

    public @NonNull CompletableFuture<Void> warm(@NonNull Executor worker) {
        return CompletableFuture.completedFuture(null);
    }

    // 保留一圈光照邻居，避免 Moonrise 复核边缘时改变原图方块光。
    public static final int LIGHT_BORDER = 1;
    private @Nullable Area lightCore;
    private @Nullable Long lightId;

    private void lightRing(@NonNull Area core, boolean add) {
        val manager = level.moonrise$getChunkTaskScheduler().chunkHolderManager;
        for (int z = core.minZ() - 3; z <= core.maxZ() + 3; z++) {
            for (int x = core.minX() - 3; x <= core.maxX() + 3; x++) {
                if (core.distance(x, z) != 3) continue;
                if (add) {
                    if (!manager.addTicketAtLevel(ChunkTaskScheduler.CHUNK_LOAD, x, z, 33, lightId)) {
                        throw new IllegalStateException("光照外围票重复 " + x + "," + z);
                    }
                } else manager.removeTicketAtLevel(ChunkTaskScheduler.CHUNK_LOAD, x, z, 33, lightId);
            }
        }
    }

    public void releaseRing() {
        if (lightCore == null) return;
        lightRing(lightCore, false);
        lightCore = null;
        lightId = null;
    }

    public @NonNull CompletableFuture<Void> tickets(@NonNull Plugin plugin, @NonNull ChunkPlan plan, @NonNull Executor worker) {
        val storage = level.getChunkSource().chunkMap.getDistanceManager().ticketStorage;
        val manager = level.moonrise$getChunkTaskScheduler().chunkHolderManager;
        if (plan.getRadius() == 3) {
            lightCore = plan.getCore();
            lightId = ChunkTaskScheduler.getNextChunkLoadId();
            lightRing(lightCore, true);
        }
        for (val cell : plan.getTickets()) {
            int x = cell.x(), z = cell.z();
            if (!storage.addPluginRegionTicket(new ChunkPos(x, z), plugin)) {
                throw new IllegalStateException("重复区块票");
            }
        }
        if (PlatformHooks.get().allowAsyncTicketUpdates()) {
            return CompletableFuture.runAsync(manager::processTicketUpdates, worker);
        }
        manager.processTicketUpdates();
        return CompletableFuture.completedFuture(null);
    }

    /** 和 CraftChunk.getLoadLevel 使用同一个已发布区块及状态，不触发同步加载。 */
    public boolean entityTicking(int x, int z) {
        val chunk = level.getChunkIfLoaded(x, z);
        return chunk != null && chunk.getFullStatus() == FullChunkStatus.ENTITY_TICKING;
    }

    public boolean published(int x, int z, int distance) {
        val chunk = level.getChunkIfLoaded(x, z);
        return chunk != null && chunk.getFullStatus().isOrAfter(distance == 1 ? FullChunkStatus.BLOCK_TICKING : FullChunkStatus.FULL);
    }

    public void enqueue(@NonNull Runnable task) {
        level.moonrise$getChunkTaskScheduler().scheduleChunkTask(0, 0, task);
    }

    public boolean pollMainTask() {
        return level.moonrise$getChunkTaskScheduler().executeMainThreadTask();
    }

    public boolean idle() {
        return queues != null && queues.idle() && !level.getDataStorage().hasPendingWrites();
    }

    public boolean unload(@NonNull World world) {
        if (level == null || level.getWorld() != world || queues == null) throw new IllegalStateException("世界不匹配");
        if (!((InstanceStorage) level.getDataStorage()).unload(world)) return false;
        if (Bukkit.getWorld(world.getUID()) != null || !queues.stopped()) {
            throw new IllegalStateException("世界关闭未完成，保留目录");
        }
        if (queue != null) queue.restore();
        return true;
    }
}
