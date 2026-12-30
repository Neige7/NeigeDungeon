package pers.neige.dungeon;

import java.io.File;
import java.util.logging.Level;
import lombok.NonNull;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.integration.DungeonExpansion;
import pers.neige.dungeon.integration.DungeonMetrics;
import pers.neige.dungeon.integration.NeigeMobsProvider;
import pers.neige.dungeon.platform.WorldAccess;
import pers.neige.dungeon.runtime.DungeonService;
import pers.neige.dungeon.runtime.party.TeamScreen;

public final class NeigeDungeonPlugin extends JavaPlugin implements Listener {
    private @Nullable DungeonService service;
    private @Nullable AutoCloseable metrics;
    private @Nullable Runnable unregister;
    private @Nullable Plugin itemsDependency;
    private @Nullable Plugin engineDependency;

    @Override public void onEnable() {
        val items = Bukkit.getPluginManager().getPlugin("NeigeItems");
        val engine = Bukkit.getPluginManager().getPlugin("NeigeEngine");
        if (items == null || !items.isEnabled() || engine == null || !engine.isEnabled()) {
            getLogger().severe("NeigeDungeon 需要 NeigeItems 和 NeigeEngine 均成功启用");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        if (!WorldAccess.supported()) {
            getLogger().severe("仅支持 Paper 1.20.1 #117 和 26.3 #277 (1f0289c)，当前 " + Bukkit.getVersion());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        if (!new File(getDataFolder(), "dungeons").exists()) {
            saveResource("dungeons/demo.yml", false);
            if (!new File(getDataFolder(), "encounters").exists()) {
                saveResource("encounters/demo.yml", false);
                saveResource("encounters/zenith.yml", false);
            }
        }
        if (!new File(getDataFolder(), "item-conditions").exists()) saveResource("item-conditions/example.yml", false);
        saveDefaultConfig();
        // Bukkit 可以通过 provides 查到名称不同的依赖。停用时按本次实际接入的插件对象判断。
        itemsDependency = items;
        engineDependency = engine;
        TeamScreen.install(this, engine);
        service = new DungeonService(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        metrics = DungeonMetrics.start(this, items);
        for (val other : Bukkit.getPluginManager().getPlugins()) if (other.isEnabled()) hook(other);
        for (val p : Bukkit.getOnlinePlayers()) service.recover(p);
        service.reload().whenComplete((v, error) -> {
            if (error != null) getLogger().log(Level.SEVERE, "预热失败，可修复后执行 /nd reload", error);
            else getLogger().info("模板预热完成 " + service.templates());
        });
    }

    @Override public void onDisable() {
        itemsDependency = null;
        engineDependency = null;
        stopMetrics();
        if (service != null) {
            try {
                TeamScreen.shutdown();
            } catch (RuntimeException | LinkageError error) {
                getLogger().log(Level.WARNING, "无法关闭 NeigeEngine 队伍界面", error);
            }
        }
        removeExpansion();
        if (service != null) service.shutdown();
        service = null;
    }

    private void hook(@NonNull Plugin other) {
        try {
            switch (other.getName()) {
                case "PlaceholderAPI" -> unregister = DungeonExpansion.install(this, other);
                case "NeigeMobs" -> NeigeMobsProvider.install(dungeons().providers(), other);
            }
        } catch (RuntimeException | LinkageError error) {
            getLogger().log(Level.WARNING, "无法接入 " + other.getName(), error);
        }
    }

    private void stopMetrics() {
        val current = metrics;
        metrics = null;
        if (current == null) return;
        try {
            current.close();
        } catch (Exception | LinkageError error) {
            getLogger().log(Level.WARNING, "关闭 NeigeDungeon bStats 统计失败", error);
        }
    }

    private void removeExpansion() {
        val remove = unregister;
        unregister = null;
        if (remove == null) return;
        try {
            remove.run();
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "PlaceholderAPI 已失效", e);
        }
    }

    @EventHandler public void enabled(@NonNull PluginEnableEvent event) {
        hook(event.getPlugin());
    }

    @EventHandler public void disabled(@NonNull PluginDisableEvent event) {
        val other = event.getPlugin();
        if (service == null || other == this) return;
        if (other == itemsDependency || other == engineDependency) {
            getLogger().warning(other.getName() + " 已停用，正在关闭 NeigeDungeon");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        if (other.getName().equals("PlaceholderAPI")) removeExpansion();
    }

    public @NonNull DungeonService dungeons() {
        if (service == null) throw new IllegalStateException("NeigeDungeon 未启用");
        return service;
    }
}
