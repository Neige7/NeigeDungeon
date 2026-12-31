package pers.neige.dungeon.platform;

import com.destroystokyo.paper.util.misc.AreaMap;
import io.papermc.paper.chunk.system.io.RegionFileIOThread;
import io.papermc.paper.chunk.system.io.RegionFileIOThread.ChunkDataController;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import lombok.NonNull;
import lombok.val;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.WorldServer;
import net.minecraft.world.level.ChunkCoordIntPair;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileCache;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.craftbukkit.v1_20_R1.CraftWorld;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.common.Area;
import pers.neige.dungeon.runtime.ChunkPlan;

public final class WorldAccess extends WorldFiles {
    private final @NonNull LegacySession session;
    private @Nullable LegacyQueues queues;
    private @Nullable WorldServer level;

    private final boolean fastQueue;

    @NonNull Object configKey() {
        return new net.minecraft.resources.MinecraftKey("minecraft", creator.name());
    }

    public WorldAccess(@NonNull WorldCreator creator, @NonNull Terrain terrain, boolean fastQueue) {
        super(creator, terrain, Bukkit.getWorldContainer().toPath().resolve(creator.name()));
        session = new LegacySession(directory.getParent(), creator.name());
        this.fastQueue = fastQueue;
    }

    public static boolean supported() {
        return Bukkit.getVersion().equals("git-Paper-117 (MC: 1.20.1)");
    }

    /** 主线程只为首位玩家预留空表容量，覆盖 PlayerChunkMap 固定的 40 区块半径。 */
    public static void reservePlayerIndex(@NonNull World world) {
        if (world.getPlayerCount() != 0 || !(world instanceof CraftWorld craft)) return;
        try {
            val general = craft.getHandle().k().a.playerGeneralAreaMap;
            val field = AreaMap.class.getDeclaredField("areaMap");
            if (field.trySetAccessible() && field.get(general) instanceof Long2ObjectOpenHashMap<?> map && map.isEmpty()) {
                // 1.20.1 随服的 fastutil 8.5.9 还没有公开此方法。
                val reserve = Long2ObjectOpenHashMap.class.getDeclaredMethod("ensureCapacity", int.class);
                if (reserve.trySetAccessible()) reserve.invoke(map, 81 * 81);
            }
        } catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {
            // 非标准构建仍由 Paper 自行扩容。
        }
    }

    @Override void open() throws IOException { session.open(); }
    @Override void closeUnused() { session.closeUnused(); }

    public @NonNull World create() throws Exception {
        return session.createWorld(creator, this);
    }

    @Override @NonNull RegionFile region(@NonNull Path path) throws IOException {
        return new RegionFile(path, path.getParent(), false, true) {
            @Override public boolean e(@NonNull ChunkCoordIntPair pos) {
                return terrain.has(pos.e, pos.f) || super.e(pos);
            }

            @Override public boolean b(@NonNull ChunkCoordIntPair pos) {
                return terrain.has(pos.e, pos.f) || super.b(pos);
            }
        };
    }

    void attach(@NonNull World world) throws ReflectiveOperationException {
        world.setAutoSave(false);
        level = ((CraftWorld) world).getHandle();
        queues = new LegacyQueues(world);
        if (terrain.empty()) return;
        if (fastQueue) queue = new QueueAdapter(level, terrain);
        val original = level.chunkDataControllerNew;
        val cache = original.getCache();
        val hook = new SectionHook(level, assembled);
        synchronized (cache) {
            if (original.hasTasks() || !cache.c.isEmpty()) throw new IllegalStateException("区块存储已使用");
            for (long key : regions.keySet()) {
                if (cache.doesRegionFileNotExistNoIO(new ChunkCoordIntPair((int) key << 5, (int) (key >> 32) << 5))) {
                    throw new IllegalStateException("区域已标记为不存在");
                }
            }
            val controller = new ChunkDataController(original.type) {
                @Override public @NonNull RegionFileCache getCache() { return cache; }
                @Override public void writeData(int x, int z, @Nullable NBTTagCompound tag) throws IOException {
                    original.writeData(x, z, tag);
                }
                @Override public @Nullable NBTTagCompound readData(int x, int z) throws IOException {
                    long key = Area.key(x, z);
                    val tag = terrain.copy(key);
                    if (tag == null) return original.readData(x, z);
                    reads.add(key);
                    hook.bind(tasks.get(new RegionFileIOThread.ChunkCoordinate(key)), x, z, tag, terrain.snapshot(key));
                    return tag;
                }
            };
            val field = WorldServer.class.getField("chunkDataControllerNew");
            field.setAccessible(true);
            field.set(level, controller);
            if (level.chunkDataControllerNew != controller) throw new IllegalStateException("未接入实例读取器");
            regions.forEach((key, region) -> cache.c.putAndMoveToFirst(key.longValue(), region));
            installed = true;
        }
    }

    public @NonNull CompletableFuture<Void> warm(@NonNull Executor worker) {
        if (terrain.empty() || terrain.warmed()) return CompletableFuture.completedFuture(null);
        return CompletableFuture.runAsync(() -> terrain.warm(level), worker);
    }

    public static final int LIGHT_BORDER = 0;

    public @NonNull CompletableFuture<Void> tickets(@NonNull Plugin plugin, @NonNull ChunkPlan plan, @NonNull Executor worker) {
        val manager = level.chunkTaskScheduler.chunkHolderManager;
        for (val cell : plan.getTickets()) {
            int x = cell.x(), z = cell.z();
            if (!manager.addTicketAtLevel(TicketType.PLUGIN_TICKET, x, z, 31, plugin)) {
                throw new IllegalStateException("重复区块票");
            }
        }
        manager.processTicketUpdates();
        return CompletableFuture.completedFuture(null);
    }

    /** 和 CraftChunk.getLoadLevel 使用同一个已发布区块及状态，不触发同步加载。 */
    public boolean entityTicking(int x, int z) {
        val chunk = level.getChunkIfLoaded(x, z);
        return chunk != null && chunk.D() == FullChunkStatus.d;
    }

    public boolean published(int x, int z, int distance) {
        val chunk = level.getChunkIfLoaded(x, z);
        return chunk != null && chunk.D().a(distance == 1 ? FullChunkStatus.c : FullChunkStatus.b);
    }

    public void enqueue(@NonNull Runnable task) {
        level.chunkTaskScheduler.scheduleChunkTask(0, 0, task);
    }

    public boolean pollMainTask() {
        return level.chunkTaskScheduler.executeMainThreadTask();
    }

    public void releaseRing() {
        // 1.20.1 只使用插件票。
    }

    public boolean idle() {
        return queues != null && queues.idle();
    }

    public boolean unload(@NonNull World world) {
        if (level == null || level.getWorld() != world || queues == null) throw new IllegalStateException("世界不匹配");
        if (!Bukkit.unloadWorld(world, false)) return false;
        if (Bukkit.getWorld(world.getUID()) != null || !queues.stopped()) {
            throw new IllegalStateException("世界关闭未完成，保留目录");
        }
        if (queue != null) queue.restore();
        return true;
    }
}
