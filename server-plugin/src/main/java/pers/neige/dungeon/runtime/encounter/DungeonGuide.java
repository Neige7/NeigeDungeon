package pers.neige.dungeon.runtime.encounter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.NonNull;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.runtime.Challenges;

/** 点击只经过服务端实体。刷新替换命中实体，旧包和待处理的点击一起失效。 */
final class DungeonGuide implements AutoCloseable {
    private record Viewer(@NonNull Player player, @Nullable List<String> sessions) {}
    private record Click(@NonNull Viewer viewer, @NonNull Entity target) {}
    private final @NonNull JavaPlugin plugin = JavaPlugin.getProvidingPlugin(DungeonGuide.class);
    private final @NonNull Encounter game;
    private final @NonNull String name;
    private final @NonNull String overlay;
    private final EncounterPlan.@NonNull Display display;
    private final @NonNull Location at;
    private final @NonNull Map<UUID, DungeonGuide> targets;
    private final @NonNull Map<UUID, Viewer> viewers = new HashMap<>();
    private final @NonNull Map<UUID, Click> pending = new HashMap<>();
    private final @NonNull List<Entity> hitboxes = new ArrayList<>();
    private final @NonNull List<TextDisplay> labels = new ArrayList<>();
    private @NonNull List<String> lines = List.of();

    DungeonGuide(@NonNull Encounter game, @NonNull String name, @NonNull Map<UUID, DungeonGuide> targets) {
        this.game = game;
        this.name = name;
        this.targets = targets;
        display = game.plan.displays.get(name);
        overlay = "nd-" + game.dungeonId() + "-" + name;
        at = display.at().center(game.world);
        val toward = game.plan.spawn.center(game.world).subtract(at).toVector().setY(0);
        if (toward.lengthSquared() > 0) at.setDirection(toward);
    }

    void update(@NonNull String content) {
        clearEntities();
        lines = List.of(content.split("\n", -1));
        if (display.npc()) {
            val npc = game.world.spawn(at, Villager.class, it -> {
                prepare(it);
                it.setAI(false);
                it.setSilent(true);
                it.setCollidable(false);
                it.setRemoveWhenFarAway(false);
            });
            track(npc);
        }
        for (int i = 0; i < lines.size(); i++) {
            val pos = position().add(0, -0.32 * i, 0);
            val line = lines.get(i);
            labels.add(game.world.spawn(pos, TextDisplay.class, it -> {
                prepare(it);
                it.setText(line);
                it.setBrightness(new Display.Brightness(15, 15));
                it.setShadowed(true);
                it.setBillboard(Display.Billboard.CENTER);
            }));
            track(game.world.spawn(pos, Interaction.class, it -> {
                prepare(it);
                it.setInteractionWidth(1.2f);
                it.setInteractionHeight(0.30f);
                it.setResponsive(true);
            }));
        }
        sync(true);
    }

    private @NonNull Location position() {
        return at.clone().add(0, (display.npc() ? 2.1 : 0) + (lines.size() - 1) * 0.32, 0);
    }

    private static void prepare(@NonNull Entity entity) {
        entity.setVisibleByDefault(false);
        entity.setInvulnerable(true);
        entity.setPersistent(false);
        entity.setGravity(false);
    }

    private void track(@NonNull Entity entity) {
        hitboxes.add(entity);
        targets.put(entity.getUniqueId(), this);
    }

    private void sync(boolean refresh) {
        viewers.values().removeIf(viewer -> {
            if (game.eligible(viewer.player) && Bukkit.getPlayer(viewer.player.getUniqueId()) == viewer.player) return false;
            hide(viewer);
            return true;
        });
        for (val id : game.members) {
            val player = Bukkit.getPlayer(id);
            if (!game.eligible(player)) continue;
            val old = viewers.get(id);
            List<String> sessions = null;
            try {
                sessions = Projection.show(player, display.gui(), overlay, labels, old == null ? null : old.sessions, lines, refresh);
            } catch (RuntimeException ignored) {
                // 投影不可用时保留原版入口。
            }
            if (old != null && !refresh && java.util.Objects.equals(old.sessions, sessions)) continue;
            if (old != null && old.sessions != null && sessions == null) hideProjection(old);
            if (old == null || refresh) for (val entity : hitboxes) player.showEntity(plugin, entity);
            for (val label : labels) {
                if (sessions == null) player.showEntity(plugin, label);
                else player.hideEntity(plugin, label);
            }
            viewers.put(id, new Viewer(player, sessions));
        }
    }

    private void hide(@NonNull Viewer viewer) {
        val player = viewer.player;
        if (!player.isOnline() || Bukkit.getPlayer(player.getUniqueId()) != player) return;
        // Paper 在 onDisable 前已将插件标记为停用，关闭时会直接移除这些实体。
        if (plugin.isEnabled()) {
            for (val entity : hitboxes) player.hideEntity(plugin, entity);
            for (val label : labels) player.hideEntity(plugin, label);
        }
        hideProjection(viewer);
    }

    private void hideProjection(@NonNull Viewer viewer) {
        if (viewer.sessions != null) {
            try {
                Projection.hide(viewer.player, overlay, viewer.sessions);
            } catch (RuntimeException | LinkageError ignored) {
                plugin.getLogger().warning("无法关闭投影 " + overlay);
            }
        }
    }

    void click(@NonNull Player actor, @NonNull Entity target) {
        val viewer = viewers.get(actor.getUniqueId());
        if (viewer != null && viewer.player == actor && valid(viewer, target))
            pending.putIfAbsent(actor.getUniqueId(), new Click(viewer, target));
    }

    private boolean valid(@NonNull Viewer viewer, @NonNull Entity target) {
        val actor = viewer.player;
        if (!game.inputs.active() || !game.eligible(actor) || Bukkit.getPlayer(actor.getUniqueId()) != actor
                || !Challenges.allowed(actor, "trigger") || viewers.get(actor.getUniqueId()) != viewer
                || !target.isValid() || target.getWorld() != game.world || targets.get(target.getUniqueId()) != this
                || !actor.canSee(target) || actor.getEyeLocation().distanceSquared(target.getLocation()) > 25
                || !actor.hasLineOfSight(target)) return false;
        if (viewer.sessions == null) return true;
        try {
            return Projection.current(actor, overlay, viewer.sessions);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    void advance(long tick) {
        if (hitboxes.isEmpty()) return;
        if (tick % 10 == 0) sync(false);
        if (pending.isEmpty()) return;
        val clicks = List.copyOf(pending.values());
        pending.clear();
        for (val click : clicks) {
            if (!valid(click.viewer, click.target)) continue;
            int line = hitboxes.indexOf(click.target) + (display.npc() ? 0 : 1);
            game.fire(line == 0 ? "npc " + name : "touch " + name + " " + line, click.viewer.player);
        }
    }

    private void clearEntities() {
        pending.clear();
        for (val entity : hitboxes) {
            targets.remove(entity.getUniqueId());
            entity.remove();
        }
        hitboxes.clear();
        labels.forEach(Entity::remove);
        labels.clear();
    }

    @Override public void close() {
        try {
            viewers.values().forEach(this::hide);
        } finally {
            viewers.clear();
            clearEntities();
        }
    }

    /** 投影仅发送给已建立引擎会话的玩家。 */
    private static final class Projection {
        static @Nullable List<String> show(@NonNull Player player, @NonNull String gui, @NonNull String id,
                                           @NonNull List<TextDisplay> labels, @Nullable List<String> previous,
                                           @NonNull List<String> lines, boolean refresh) {
            val api = pers.neige.engine.NeigeEnginePlugin.getInstance().getApi();
            val view = api.player(player);
            val link = view.link();
            if (link == null || !link.ready()) return null;
            if (previous != null && current(player, id, previous)) {
                if (refresh) for (int i = 0; i < lines.size(); i++) view.setOverlayVariable(id + "-" + i, "line", lines.get(i));
                return previous;
            }
            if (previous != null) hide(player, id, previous);
            if (!api.guiIds().contains(gui)) return null;
            for (int i = 0; i < lines.size(); i++) if (view.session(id + "-" + i) != null) return null;
            // 世界投影以屏幕像素布局，每行独立锚定才能在不同距离对准实体。
            val sessions = new ArrayList<String>();
            try {
                for (int i = 0; i < lines.size(); i++) {
                    val key = id + "-" + i;
                    view.showWorldGui(gui, key, labels.get(i).getLocation().add(0, 0.15, 0), 0);
                    sessions.add(java.util.Objects.requireNonNull(view.session(key)));
                    view.setOverlayVariable(key, "line", lines.get(i));
                }
                return List.copyOf(sessions);
            } catch (RuntimeException | LinkageError e) {
                hide(player, id, sessions);
                throw e;
            }
        }

        static boolean current(@NonNull Player player, @NonNull String id, @NonNull List<String> sessions) {
            val view = pers.neige.engine.NeigeEnginePlugin.getInstance().getApi().player(player);
            val link = view.link();
            if (link == null || !link.ready()) return false;
            for (int i = 0; i < sessions.size(); i++) if (!sessions.get(i).equals(view.session(id + "-" + i))) return false;
            return true;
        }

        static void hide(@NonNull Player player, @NonNull String id, @NonNull List<String> sessions) {
            val view = pers.neige.engine.NeigeEnginePlugin.getInstance().getApi().player(player);
            for (int i = 0; i < sessions.size(); i++) {
                val key = id + "-" + i;
                if (sessions.get(i).equals(view.session(key))) view.hideOverlay(key);
            }
        }
    }
}
