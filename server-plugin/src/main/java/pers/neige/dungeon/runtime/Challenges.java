package pers.neige.dungeon.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import javax.script.ScriptEngine;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.Dungeon;
import pers.neige.dungeon.api.ChallengeStatus;
import pers.neige.dungeon.api.ChallengeStatus.Phase;
import pers.neige.dungeon.api.ChallengeStatus.Result;
import pers.neige.dungeon.api.event.DungeonCheckEvent;
import pers.neige.dungeon.api.event.DungeonEvent;
import pers.neige.dungeon.config.PluginConfig;
import pers.neige.dungeon.config.Template;
import pers.neige.dungeon.integration.neigeitems.Messages;
import pers.neige.dungeon.integration.neigeitems.NeigeRewards;
import pers.neige.dungeon.integration.neigeitems.ReloadCompiler;
import pers.neige.dungeon.integration.neigeitems.ReloadCompiler.Scripts;
import pers.neige.dungeon.runtime.challenge.ChallengeRules;
import pers.neige.dungeon.runtime.challenge.Launch;
import pers.neige.dungeon.runtime.challenge.PlayPolicy;
import pers.neige.dungeon.runtime.challenge.Recovery;
import pers.neige.dungeon.runtime.encounter.Encounter;
import pers.neige.dungeon.runtime.encounter.EncounterEvents;
import pers.neige.dungeon.runtime.encounter.EncounterPlan;
import pers.neige.dungeon.runtime.item.ItemRules;
import pers.neige.dungeon.runtime.party.Parties;
import pers.neige.engine.data.ItemCondition;

/** 挑战与地图使用不同生命周期。所有流转在主线程完成，Future 仅在已完成时读取。 */
public final class Challenges {
    private final @NonNull JavaPlugin plugin;
    private final @NonNull DungeonService service;
    private final @NonNull Map<UUID, Run> runs = new LinkedHashMap<>();
    private final @NonNull Map<UUID, Run> players = new HashMap<>();
    public final @NonNull Messages messages = new Messages();
    public final @NonNull Parties parties = new Parties(this::busy, messages);
    private record Pending(@NonNull ChallengeStatus status, @NonNull Launch launch, DungeonProviders.@NonNull Binding providers) {}
    private final @NonNull Map<UUID, Pending> waiting = new LinkedHashMap<>();
    private final @NonNull Map<UUID, ChallengeStatus> queued = new HashMap<>();
    private boolean dispatchNeeded;
    private int batchSize, interval, remaining;
    private long refill;
    final @NonNull Map<org.bukkit.World, Encounter> games = new java.util.IdentityHashMap<>();
    final @NonNull EncounterEvents events = new EncounterEvents(games);
    private @NonNull Map<String, ChallengeRules> rules = Map.of();
    @lombok.Getter(lombok.AccessLevel.PACKAGE) private @NonNull Map<String, ItemCondition> items = Map.of();
    private @NonNull Map<String, Template.Draft> sources = Map.of();
    long generation;
    @lombok.Getter private long menuRevision;
    private final @NonNull NeigeRewards compiler;
    private @NonNull Map<String, Scripts> scripts = Map.of();
    private final @NonNull ArrayDeque<Scripts> idleScripts = new ArrayDeque<>();
    private long now;

    public Challenges(@NonNull JavaPlugin plugin, @NonNull DungeonService service) {
        this.plugin = plugin;
        this.service = service;
        compiler = new NeigeRewards(plugin);
        // 分别应对整版替换和只编辑部分玩法（未改的玩法仍会占用原环境）。
        idleScripts.add(ReloadCompiler.standby(compiler));
        idleScripts.add(ReloadCompiler.standby(compiler));
        messages.prepare(PluginConfig.DEFAULTS, compiler).run();
    }

    /** 在主线程截取上一版只读引用。加载期间不读取活跃的队伍、局内状态或提供者。 */
    final class Preparation {
        private final @NonNull Map<String, ChallengeRules> oldRules = rules;
        private final @NonNull Map<String, Template.Draft> oldSources = sources;
        private final @NonNull Map<String, ItemCondition> oldItems = items;
        private final @NonNull Map<String, Scripts> oldScripts = scripts;
        private final @Nullable Scripts borrowed = generation == 0 ? null : idleScripts.peek();
        private final @NonNull ReloadCompiler pending = new ReloadCompiler(compiler, borrowed);
        private final @NonNull Map<String, ChallengeRules> next = new LinkedHashMap<>();
        private final @NonNull Map<String, List<Runnable>> checks = new HashMap<>();
        private final @NonNull Map<String, String> failures = new LinkedHashMap<>();
        private final boolean initial = generation == 0;

        void load(Template.@NonNull Catalog catalog, @NonNull Map<String, Template> previous) {
            val templates = catalog.maps();
            failures.putAll(catalog.failures());
            if (!initial && !failures.isEmpty()) throw new IllegalArgumentException(failures.values().iterator().next());
            // 动态开本可引用其它地图，命名物品条件也可能跨玩法使用。
            // 多次分散编辑后合并脚本环境，避免每个玩法长期占用一份完整的脚本库。
            boolean reuse = oldScripts.values().stream().map(Scripts::engine).distinct().limit(3).count() < 3
                    && templates.keySet().equals(previous.keySet())
                    && templates.values().stream().allMatch(map -> map.compatible(previous.get(map.id())))
                    && catalog.items().keySet().equals(oldItems.keySet()) && catalog.items().entrySet().stream()
                    .allMatch(e -> e.getValue().getRaw().equals(oldItems.get(e.getKey()).getRaw()));
            for (val entry : catalog.encounters().entrySet()) {
                val id = entry.getKey();
                val root = entry.getValue();
                val source = catalog.sources().get(id);
                if (reuse && oldRules.containsKey(id) && source.text().equals(oldSources.get(id).text())) {
                    next.put(id, oldRules.get(id));
                    continue;
                }
                try {
                    val map = templates.get(EncounterPlan.text(root, "template"));
                    if (map == null) throw new IllegalArgumentException("template 引用未载入的地图");
                    next.put(id, compile(map, root, templates::get, source.items(), pending));
                } catch (RuntimeException | LinkageError e) {
                    reject(id, e);
                } finally {
                    checks.put(id, pending.takeChecks());
                }
            }
        }

        private void reject(@NonNull String id, @NonNull Throwable error) {
            val message = "encounters/" + id + ".yml " + error.getMessage();
            if (!initial) throw new IllegalArgumentException(message, error);
            failures.put(id, message);
            next.remove(id);
        }

        @NonNull Map<String, Template> activeMaps(Template.@NonNull Catalog catalog) {
            if (!initial || failures.isEmpty()) return catalog.maps();
            val maps = new HashMap<>(catalog.maps());
            maps.replaceAll((id, map) -> {
                val reserves = new HashMap<>(map.reserves());
                if (!reserves.keySet().removeAll(failures.keySet())) return map;
                return new Template(id, map.area(), map.x(), map.y(), map.z(), Map.copyOf(reserves), map.terrain(),
                        map.configSwap(), map.mainQueue(), map.border(), map.immediateDelivery(), map.ticking());
            });
            return Map.copyOf(maps);
        }

        @NonNull Runnable prepare(Template.@NonNull Catalog catalog) {
            val compiled = pending.bind();
            // 首载时保留已编译的地图约束，附属校验失败也不能掩盖专属预备池的地图错配。
            val candidates = initial ? Map.copyOf(next) : next;
            val bindings = new LinkedHashMap<String, DungeonProviders.Binding>();
            for (val id : List.copyOf(next.keySet())) {
                try {
                    checks.getOrDefault(id, List.of()).forEach(Runnable::run);
                    val plan = next.get(id).encounter();
                    if (plan == null) continue;
                    val binding = service.providers().new Binding();
                    val error = binding.validate(plan, true);
                    if (error != null) plugin.getLogger().warning("encounters/" + id + ".yml " + error);
                    if (!plan.requirements().isEmpty()) bindings.put(id, binding);
                } catch (RuntimeException | LinkageError e) {
                    reject(id, e);
                }
            }
            failures.values().forEach(error -> plugin.getLogger().warning("未启用 " + error));
            for (val map : catalog.maps().values()) {
                for (val id : map.reserves().keySet()) {
                    if (id.isEmpty()) continue;
                    val rule = candidates.get(id);
                    if (rule != null || !failures.containsKey(id)) checkReserve(map, id, rule);
                }
            }
            val notices = messages.prepare(catalog.config(), compiler);
            bindings.forEach((id, binding) -> {
                try {
                    binding.verifyComponents(next.get(id).encounter());
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("encounters/" + id + ".yml " + e.getMessage(), e);
                }
            });
            val owners = new HashMap<String, Scripts>();
            for (val id : next.keySet()) {
                val owner = checks.containsKey(id) ? compiled : oldScripts.get(id);
                if (owner != null) owners.put(id, owner);
            }
            // 旧局可能跨过多次重载。只回收没有任何玩法和运行实例持有的脚本环境。
            val published = Map.copyOf(owners);
            val idle = unused(published);
            return () -> {
                notices.run();
                scripts = published;
                if (compiled != null && borrowed != null) idleScripts.removeFirst();
                if (idle != null && idleScripts.size() < 2) idleScripts.addFirst(idle);
                publish(catalog, next);
            };
        }

        private @Nullable Scripts unused(@NonNull Map<String, Scripts> published) {
            if (oldScripts.isEmpty()) return null;
            val busy = new HashSet<ScriptEngine>();
            published.values().forEach(owner -> busy.add(owner.engine()));
            for (val run : runs.values()) if (run.scripts != null) busy.add(run.scripts.engine());
            for (val old : oldScripts.values()) if (!busy.contains(old.engine())) return old;
            return null;
        }
    }

    private void publish(Template.@NonNull Catalog catalog, @NonNull Map<String, ChallengeRules> next) {
        rules = Map.copyOf(next);
        items = catalog.items();
        if (batchSize != catalog.config().batchSize() || interval != catalog.config().interval()) {
            batchSize = catalog.config().batchSize();
            interval = catalog.config().interval();
            refill = 0;
        }
        sources = catalog.sources();
        generation++;
        menuRevision++;
        parties.clearProposals();
        for (val request : queue()) cancel(request, "queue-reload");
    }

    static void checkReserve(@NonNull Template map, @NonNull String id, @Nullable ChallengeRules rule) {
        val maps = rule == null || rule.encounter() == null ? null : rule.encounter().parameters.get("map");
        if (rule == null || !(maps == null ? rule.map().equals(map.id()) : maps.choices().contains(map.id())))
            throw new IllegalArgumentException("dungeons/" + map.id() + ".yml reserve-for." + id + " 需要可使用该地图的玩法");
    }

    @NonNull ChallengeRules compile(@NonNull Template map, @NonNull ConfigurationSection root, @NonNull ItemRules matchers) {
        return compile(map, root, service::map, matchers, compiler);
    }

    private static @NonNull ChallengeRules compile(@NonNull Template map, @NonNull ConfigurationSection root,
                                                  @NonNull java.util.function.Function<String, Template> lookup,
                                                  @NonNull ItemRules matchers, ChallengeRules.@NonNull Compiler compiler) {
        if (!map.id().equals(EncounterPlan.text(root, "template"))) throw new IllegalArgumentException("template 地图不匹配");
        val plan = root.contains("events") ? new EncounterPlan(map, root, compiler, lookup, matchers) : null;
        if (plan == null) EncounterPlan.keys(root, "template", "challenge", "policy");
        return ChallengeRules.read(map, root, compiler, plan, matchers);
    }

    public boolean editable(@NonNull String id) {
        return rules.containsKey(id) && sources.containsKey(id);
    }

    Template.@NonNull Draft source(@NonNull String id) {
        if (!editable(id)) throw new IllegalArgumentException("未载入关卡 " + id);
        return sources.get(id);
    }

    void install(@NonNull String id, @NonNull ChallengeRules rule, Template.@NonNull Draft source) {
        val updated = new HashMap<>(rules);
        val texts = new HashMap<>(sources);
        updated.put(id, rule);
        texts.put(id, source);
        rules = Map.copyOf(updated);
        sources = Map.copyOf(texts);
        menuRevision++;
        parties.clearProposals();
        for (val request : queue()) if (request.template().equals(id)) cancel(request, "queue-reload");
    }

    static @Nullable String missing(@NonNull ChallengeRules rule, DungeonProviders.@NonNull Binding binding) {
        return rule.encounter() == null ? null : binding.validate(rule.encounter(), false);
    }

    public @NonNull List<String> templates() {
        return rules.keySet().stream().sorted().toList();
    }

    public void team(@NonNull Player player, String @NonNull [] args) {
        if (args.length == 3 && args[1].equals("confirm")) {
            val team = parties.view(player.getUniqueId());
            val proposal = team.proposed();
            if (proposal != null && player.getUniqueId().equals(team.leader()) && args[2].equals(proposal.confirmation())) {
                start(player, proposal.launch());
            } else messages.send(player, "stale");
            return;
        }
        parties.command(player, args);
    }

    public static boolean allowed(@NonNull Player player, @NonNull String node) {
        return player.hasPermission("neigedungeon.admin") ||
                player.hasPermission("neigedungeon.use") && player.hasPermission("neigedungeon." + node);
    }

    public @NonNull PlayPolicy policy(@NonNull String template) {
        val rule = rules.get(template);
        return rule == null ? PlayPolicy.DEFAULT : rule.policy();
    }

    private boolean validate(@NonNull List<UUID> roster, @NonNull Launch launch, @NonNull PlayPolicy policy,
                             DungeonProviders.@NonNull Binding providers, @Nullable Run owner) {
        val name = launch.template();
        val plan = (owner == null ? rules.get(name) : owner.rule).encounter();
        val unavailable = owner == null ? missing(rules.get(name), providers) : owner.problem();
        if (unavailable != null) {
            plugin.getLogger().warning("encounters/" + name + ".yml " + unavailable);
            for (val id : roster) {
                val p = Bukkit.getPlayer(id);
                if (p != null) messages.send(p, "inactive", name);
            }
            return false;
        }
        for (val id : roster) {
            val p = Bukkit.getPlayer(id);
            String problem = null;
            if (p == null || !p.isOnline() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                    || service.inside(p) || service.edit(id) != null || players.get(id) != owner || queued.containsKey(id)) problem = "unavailable";
            else if (Recovery.pending(p)) problem = "pending";
            else if (!allowed(p, "start") || !policy.permitted(p, launch)
                    || plan != null && plan.admission != null && !plan.admission.test(p, launch)) problem = "ineligible";
            else if (policy.cooldown() > 0 && Recovery.cooldown(p, name) > 0) problem = "cooldown";
            else if (!policy.tickets(p, false)) problem = "missing-ticket";
            if (problem == null) continue;
            val detail = problem.equals("cooldown") ? Recovery.cooldown(p, name) : policy.amount();
            for (val member : roster) {
                val recipient = Bukkit.getPlayer(member);
                if (recipient != null) messages.send(recipient, problem, p == null ? id : p.getName(), detail, policy.price());
            }
            return false;
        }
        return true;
    }

    private boolean full(@NonNull String template) {
        int max = policy(template).capacity();
        return max > 0 && runs.values().stream().filter(r -> r.launch.template().equals(template)).count() >= max;
    }

    public @NonNull List<String> arguments(String @NonNull [] args) {
        val rule = rules.get(args[1]);
        if (rule == null || rule.encounter() == null) return List.of();
        val result = new ArrayList<String>();
        val partial = args[args.length - 1];
        rule.encounter().parameters.forEach((name, parameter) -> {
            val prefix = name + "=";
            for (int i = 2; i < args.length - 1; i++) if (args[i].startsWith(prefix)) return;
            if (partial.startsWith(prefix) && !parameter.choices().isEmpty()) {
                for (val choice : parameter.choices()) if ((prefix + choice).startsWith(partial)) result.add(prefix + choice);
            } else if (prefix.startsWith(partial)) result.add(prefix);
        });
        return result;
    }

    public void start(@NonNull Player leader, @NonNull String template, String @NonNull ... args) {
        val rule = rules.get(template);
        if (rule == null) {
            messages.send(leader, "unknown", templates());
            return;
        }
        final Launch launch;
        try {
            launch = Launch.parse(template, rule, args);
        } catch (IllegalArgumentException error) {
            messages.send(leader, "invalid-parameters", error.getMessage());
            return;
        }
        start(leader, launch);
    }

    private void start(@NonNull Player leader, @NonNull Launch launch) {
        val template = launch.template();
        val rule = rules.get(template);
        val roster = parties.roster(leader.getUniqueId());
        if (roster.isEmpty()) {
            if (allowed(leader, "start")) parties.propose(leader, launch);
            else messages.send(leader, "denied");
            return;
        }
        if (roster.size() < rule.min() || roster.size() > rule.max()) {
            messages.send(leader, "size", rule.min(), rule.max());
            return;
        }
        val providers = service.providers().new Binding();
        if (!validate(roster, launch, policy(template), providers, null)) return;
        parties.lock(leader.getUniqueId());
        if (full(template) || throttled() || waiting.values().stream().anyMatch(q ->
                q.status.template().equals(template) || batchSize > 0 && !full(q.status.template()))) {
            val request = new ChallengeStatus(UUID.randomUUID(), template, roster, Phase.QUEUED, null);
            waiting.put(request.id(), new Pending(request, launch, providers));
            dispatchNeeded = true;
            for (val id : roster) {
                queued.put(id, request);
                messages.send(Bukkit.getPlayer(id), "queue", template, position(request));
            }
            return;
        }
        launch(launch, roster, providers);
    }

    private boolean throttled() {
        return batchSize > 0 && now < refill && remaining == 0;
    }

    private void launch(@NonNull Launch launch, @NonNull List<UUID> roster, DungeonProviders.@NonNull Binding providers) {
        val template = launch.template();
        val rule = rules.get(template);
        val claim = service.claim(launch.map(), template);
        if (batchSize > 0) {
            if (now >= refill) {
                remaining = batchSize;
                refill = now + interval;
            }
            remaining--;
        }
        val run = new Run(launch, rule, scripts.get(template), new ArrayList<>(roster), claim, rule.policy(),
                parties.teamId(roster.get(0)), providers);
        run.reviveAt = run.policy.reviveAt();
        runs.put(claim.id(), run);
        for (val id : roster) players.put(id, run);
        if (run.problem() != null || run.check(DungeonCheckEvent.Kind.ADMISSION, roster.get(0)).isCancelled()) {
            run.finish(Result.ENTRY_FAILED);
        } else if (run.result == null) run.tell("preparing", template, roster.size());
    }

    public @NonNull List<ChallengeStatus> queue() {
        return waiting.values().stream().map(Pending::status).toList();
    }

    public int position(@NonNull ChallengeStatus request) {
        int count = 0;
        for (val pending : waiting.values()) {
            val q = pending.status;
            if (q.template().equals(request.template())) count++;
            if (q == request) return count;
        }
        return 0;
    }

    private void cancel(@NonNull ChallengeStatus request, @Nullable String key) {
        waiting.remove(request.id());
        for (val id : request.members()) {
            queued.remove(id, request);
            val p = Bukkit.getPlayer(id);
            if (p != null && key != null) messages.send(p, key);
        }
    }

    private void dispatch() {
        dispatchNeeded = false;
        for (val pending : waiting.values()) {
            val request = pending.status;
            val name = request.template();
            if (full(name)) continue;
            cancel(request, null);
            dispatchNeeded = true;
            try {
                pending.providers.recheck();
                if (validate(request.members(), pending.launch, policy(name), pending.providers, null))
                    launch(pending.launch, request.members(), pending.providers);
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "派发失败 " + request.id(), error);
                cancel(request, "queue-cancel");
            }
            return;
        }
    }

    public @Nullable ChallengeStatus status(@NonNull UUID player) {
        val run = players.get(player);
        return run == null ? queued.get(player) : run.snapshot();
    }

    public void debug(@NonNull org.bukkit.command.CommandSender sender, String @NonNull [] args) {
        if (args.length == 2 && args[1].equals("components")) {
            messages.send(sender, "debug-batch", waiting.size(), batchSize == 0 ? messages.get("unlimited") : now >= refill ? batchSize : remaining);
            service.providers().components().forEach((key, help) -> messages.send(sender, "debug-component", key, help));
            return;
        }
        if (args.length == 2 && args[1].equals("variable")) {
            messages.send(sender, "debug-variables");
            return;
        }
        val target = args.length == 4 ? Bukkit.getPlayerExact(args[2]) : null;
        if (target != null && args[1].equals("variable")) {
            messages.send(sender, "debug-value", args[3], variable(target.getUniqueId(), args[3]));
        } else if (target != null && args[1].equals("group")) {
            val run = players.get(target.getUniqueId());
            if (run == null || run.game == null) messages.send(sender, "debug-empty");
            else messages.send(sender, "debug-group", run.game.preview(args[3], target));
        } else messages.send(sender, "player-missing");
    }

    @NonNull Map<String, Integer> numbers(@NonNull UUID player) {
        val run = players.get(player);
        return run == null || run.game == null || run.result != null || run.game.ending()
                ? Map.of() : run.game.numbers();
    }

    @Nullable String variable(@NonNull UUID player, @NonNull String key) {
        val run = players.get(player);
        val state = status(player);
        if (key.equals("team_id")) return java.util.Objects.toString(run == null ? parties.teamId(player) : run.teamId, "");
        if (key.equals("team_size") || key.equals("leader") || key.equals("is_leader") || key.equals("leader_name")) {
            val members = state == null ? parties.rosterForRead(player) : state.members();
            if (key.equals("is_leader")) return Boolean.toString(members.get(0).equals(player));
            if (key.equals("leader_name")) {
                val leader = Bukkit.getPlayer(members.get(0));
                return leader == null ? null : leader.getName();
            }
            return key.equals("team_size") ? Integer.toString(members.size()) : members.get(0).toString();
        }
        if (state == null) return null;
        if (key.equals("map") || key.startsWith("param_")) {
            val launch = run == null ? waiting.get(state.id()).launch : run.launch;
            return key.equals("map") ? launch.map() : java.util.Objects.toString(launch.parameters().get(key.substring(6)), null);
        }
        return switch (key) {
            case "instance" -> state.id().toString();
            case "template" -> state.template();
            case "phase" -> state.phase().name();
            case "result" -> java.util.Objects.toString(state.result(), "");
            case "queue" -> Integer.toString(run == null ? position(state) : 0);
            case "down" -> Boolean.toString(run != null && run.down.contains(player));
            case "revives" -> run == null ? null : Integer.toString(run.remaining(player));
            case "checkpoint" -> run == null ? null : run.checkpoint;
            case "revive_at" -> run == null ? null : run.reviveAt;
            default -> {
                val p = Bukkit.getPlayer(player);
                if (run == null || run.game == null || p == null) yield null;
                try {
                    yield run.game.variable(p, key);
                } catch (RuntimeException | LinkageError error) {
                    plugin.getLogger().warning("encounters/" + run.launch.template() + ".yml " + error.getMessage());
                    yield null;
                }
            }
        };
    }

    @NonNull Location spawn(@NonNull Dungeon dungeon) {
        val run = runs.get(dungeon.id());
        return run == null ? dungeon.spawn() : run.spawn();
    }

    boolean allowLeave(@NonNull UUID id) {
        val run = players.get(id);
        if (run == null) return true;
        if (run.checking || run.phase == Phase.SETTLING) return false;
        return run.result != null || !run.check(DungeonCheckEvent.Kind.LEAVE, id).isCancelled();
    }

    public boolean owns(@NonNull UUID id) {
        return runs.containsKey(id);
    }

    @Nullable PlayPolicy activePolicy(@NonNull Player player) {
        val run = players.get(player.getUniqueId());
        return run != null && run.dungeon != null && player.getWorld() == run.dungeon.world() ? run.policy : null;
    }

    boolean restrictTravel(@NonNull Player player) {
        val id = player.getUniqueId();
        val run = players.get(id);
        return run != null && run.phase == Phase.RUNNING && !run.departing.contains(id) && run.offline.get(id) == null
                && (run.policy.mode() != null || run.policy.individual() || run.game != null && run.game.plan.usesLocalItems());
    }

    public boolean busy(@NonNull UUID player) {
        return players.containsKey(player) || queued.containsKey(player);
    }

    boolean permitted(@NonNull UUID player, @NonNull UUID target, boolean sameWorld) {
        val run = runs.get(target);
        if (run == null) return !busy(player);
        return players.get(player) == run && (sameWorld || player.equals(run.entering) && run.result == null);
    }

    public boolean abort(@NonNull UUID id) {
        val request = waiting.get(id);
        if (request != null) {
            cancel(request.status, "queue-cancel");
            return true;
        }
        val run = runs.get(id);
        return run != null && run.finish(Result.ABORTED);
    }

    boolean leave(@NonNull UUID id, @NonNull Result reason) {
        val request = queued.get(id);
        if (request != null) return abort(request.id());
        val run = players.get(id);
        if (run == null) return false;
        if (!run.withdraw(id, reason)) run.finish(reason);
        return true;
    }

    boolean quit(@NonNull UUID player) {
        val run = players.get(player);
        if (run != null && run.departing.contains(player)) return true;
        if (run != null && run.phase == Phase.RUNNING && run.policy.reconnect() > 0) {
            run.offline.putIfAbsent(player, now + run.policy.reconnect());
            run.tell("seat", run.policy.reconnect() / 20);
            return true;
        }
        leave(player, Result.DISCONNECTED);
        if (run != null && run.departing.contains(player)) return true;
        parties.quit(player);
        return false;
    }

    void death(@NonNull Player p) {
        val id = p.getUniqueId();
        if (queued.containsKey(id)) {
            leave(id, Result.DEATH);
            return;
        }
        val run = players.get(id);
        if (run == null) return;
        if (run.phase != Phase.RUNNING || run.policy.wipe() == 0) {
            run.finish(Result.DEATH);
            return;
        }
        if (!run.down.add(id)) return;
        run.deaths.put(id, p.getLocation());
        if (run.game != null) run.game.inputs.release(p);
        if (run.down.size() == run.roster.size()) {
            run.wipeAt = now + run.policy.wipe();
            run.tell("wipe", run.policy.wipe() / 20);
        }
        messages.send(p, "down", run.remaining(id));
        run.event(DungeonEvent.Kind.DOWNED, id);
    }

    public @Nullable Location respawn(@NonNull Player player) {
        val id = player.getUniqueId();
        val run = players.get(id);
        return run != null && run.phase == Phase.RUNNING && run.down.contains(id) && !run.departing.contains(id)
                ? run.rescuePoint(id) : null;
    }

    public void describe(@NonNull Player player) {
        val id = player.getUniqueId();
        val request = queued.get(id);
        if (request != null) messages.send(player, "queue", request.template(), position(request));
        val run = players.get(id);
        if (run != null && run.phase == Phase.RUNNING)
            messages.send(player, "lives", run.remaining(id), run.down.size(), run.offline.size());
    }

    public void trigger(@NonNull Player player, @NonNull String key) {
        val game = games.get(player.getWorld());
        if (game != null) game.inputs.command(player, key);
    }

    public @NonNull String details(@NonNull UUID id) {
        val request = queued.get(id);
        if (request != null) return messages.get("queue", request.template(), position(request));
        val run = players.get(id);
        if (run == null || run.phase != Phase.RUNNING) return "";
        return messages.get("lives", run.remaining(id), run.down.size(), run.offline.size());
    }

    public boolean revive(@NonNull Player player, boolean force) {
        val id = player.getUniqueId();
        val run = players.get(id);
        if (run == null || run.phase != Phase.RUNNING || run.reviving || run.expired() || !run.down.contains(id)
                || run.offline.containsKey(id) || run.departing.contains(id) || !player.isOnline() || player.isDead() || player.getWorld() != run.dungeon.world()
                || !force && (run.remaining(id) <= 0 || !allowed(player, "revive"))) return false;
        run.reviving = true;
        try {
            val spawn = run.rescuePoint(id);
            if (!DungeonService.safe(spawn) || !player.teleport(spawn.clone()) || run.result != null
                    || !player.isOnline() || player.isDead() || player.getWorld() != run.dungeon.world()
                    || player.getLocation().distanceSquared(spawn) > 0.01 || !run.mode(player)
                    || run.result != null || player.isDead() || !player.isOnline() || player.getWorld() != run.dungeon.world()) return false;
            run.down.remove(id);
            run.deaths.remove(id);
            run.wipeAt = Long.MAX_VALUE;
            if (!force) run.revived.merge(id, 1, Integer::sum);
            run.tell("revived", player.getName(), run.remaining(id));
            run.event(DungeonEvent.Kind.REVIVED, id);
            if (run.result != null) return true;
            if (run.policy.revive() != null) {
                try {
                    val log = plugin.getLogger();
                    val label = "复活动作未确认 " + run.claim.id() + " " + id;
                    run.policy.revive().give(player, run.launch, run.claim.id()).whenComplete((v, error) -> {
                        if (error != null) log.log(Level.WARNING, label, error);
                    });
                } catch (RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "复活动作异常 " + run.claim.id(), error);
                }
            }
            return true;
        } finally {
            run.reviving = false;
        }
    }

    void join(@NonNull Player player) {
        val id = player.getUniqueId();
        val run = players.get(id);
        if (run == null) {
            if (Recovery.pending(player)) service.recover(player);
            return;
        }
        if (run.phase == Phase.CLOSING && Recovery.pending(player)) {
            service.returnMember(player);
            return;
        }
        if (run.phase != Phase.RUNNING || !run.offline.containsKey(id) || run.expired() || run.departing.contains(id)) return;
        if (!Recovery.matches(player, run.claim.id()) || !allowed(player, "start")) {
            run.finish(Result.DISCONNECTED);
            return;
        }
        run.entering = id;
        try {
            if (player.isDead()) player.spigot().respawn();
            val spawn = run.checkpointPoint();
            if (run.down.contains(id)) player.setGameMode(GameMode.SPECTATOR);
            if (!DungeonService.safe(spawn) || !player.teleport(spawn.clone()) || !player.isOnline()
                    || player.getWorld() != run.dungeon.world() || player.getLocation().distanceSquared(spawn) > 0.01
                    || run.result != null || !run.down.contains(id) && !run.mode(player)) {
                run.finish(Result.DISCONNECTED);
                return;
            }
            run.offline.remove(id);
            if (run.game != null && !run.down.contains(id)) run.game.rejoined(id);
            run.tell("rejoined", player.getName());
            run.event(DungeonEvent.Kind.REJOINED, id);
        } finally {
            run.entering = null;
        }
    }

    void tick() {
        now++;
        if (dispatchNeeded && !throttled()) dispatch();
        if (runs.isEmpty()) return;
        for (val run : List.copyOf(runs.values())) {
            try {
                run.advance();
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "挑战异常 " + run.claim.id() + " " + run.phase + " encounters/" + run.launch.template() + ".yml", error);
                run.finish(run.phase == Phase.RUNNING || run.game != null ? Result.CONTENT_ERROR : Result.ENTRY_FAILED);
                run.retry = now + 20;
            }
        }
    }

    void shutdown() {
        games.values().forEach(Encounter::dispose);
        games.clear();
        runs.clear();
        players.clear();
        waiting.clear();
        queued.clear();
    }

    @RequiredArgsConstructor
    private final class Run {
        final @NonNull Launch launch;
        final @NonNull ChallengeRules rule;
        final @Nullable Scripts scripts;
        final @NonNull List<UUID> roster;
        final DungeonService.@NonNull Claim claim;
        final @NonNull PlayPolicy policy;
        final @Nullable UUID teamId;
        final DungeonProviders.@NonNull Binding providers;
        final @NonNull Map<UUID, Long> offline = new HashMap<>();
        final @NonNull Set<UUID> down = new HashSet<>();
        final @NonNull Map<UUID, Integer> revived = new HashMap<>();
        final @NonNull Map<UUID, Location> deaths = new HashMap<>();
        final @NonNull Map<UUID, CompletableFuture<Void>> rewards = new HashMap<>();
        final @NonNull Set<UUID> departing = new java.util.LinkedHashSet<>();
        @Nullable String checkpoint;
        @NonNull String reviveAt = "spawn";
        long wipeAt = Long.MAX_VALUE;
        boolean reviving;
        @NonNull Phase phase = Phase.PREPARING;
        @Nullable Result result;
        @Nullable UUID entering;
        @Nullable Dungeon dungeon;
        @Nullable Encounter game;
        @Nullable CompletableFuture<Void> work;
        long deadline, retry;
        long completeAt;
        boolean checking, returned;

        @NonNull ChallengeStatus snapshot() {
            return new ChallengeStatus(claim.id(), launch.template(), roster, phase, result);
        }

        @Nullable String problem() {
            return missing(rule, providers);
        }

        @NonNull Location spawn() {
            return rule.encounter() == null ? dungeon.spawn() : rule.encounter().spawn.center(dungeon.world());
        }

        boolean mode(@NonNull Player player) {
            val mode = policy.mode();
            if (mode == null) return Recovery.mode(player);
            if (player.getGameMode() != mode) player.setGameMode(mode);
            return player.getGameMode() == mode;
        }

        @NonNull Location checkpointPoint() {
            if (checkpoint != null) {
                val at = game.plan.checkpoints.get(checkpoint).center(dungeon.world());
                if (DungeonService.safe(at)) return at;
            }
            return spawn();
        }

        @NonNull Location rescuePoint(@NonNull UUID id) {
            if (reviveAt.equals("death")) {
                val at = deaths.get(id);
                if (at != null && service.onMap(dungeon, at) && dungeon.world().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                        && DungeonService.safe(at)) return at.clone();
            }
            return reviveAt.equals("spawn") ? spawn() : checkpointPoint();
        }

        void control(@NonNull String op, @NonNull String value, @Nullable Player actor) {
            switch (op) {
                case "nd-revive-at" -> reviveAt = value;
                case "nd-revive" -> {
                    for (val member : List.copyOf(down)) {
                        val p = Bukkit.getPlayer(member);
                        if (p != null && (value.equals("all") || p == actor)) revive(p, true);
                    }
                }
                case "nd-checkpoint", "nd-teleport" -> {
                    val point = game.plan.checkpoints.get(value).center(dungeon.world());
                    if (!DungeonService.safe(point)) throw new IllegalStateException("checkpoints." + value + " 不安全");
                    if (op.equals("nd-checkpoint")) checkpoint = value;
                    else if (game.eligible(actor) && (!actor.teleport(point.clone()) || actor.getWorld() != point.getWorld()
                            || actor.getLocation().distanceSquared(point) > 0.01)) throw new IllegalStateException("传送未确认 " + value);
                }
                default -> throw new IllegalArgumentException(op);
            }
        }

        boolean withdraw(@NonNull UUID id, @NonNull Result reason) {
            if (departing.contains(id)) return true;
            if (!policy.individual() || phase != Phase.RUNNING || reason != Result.LEFT && reason != Result.DISCONNECTED
                    || roster.size() - departing.size() <= 1) return false;
            departing.add(id);
            val player = Bukkit.getPlayer(id);
            if (game != null && player != null) game.inputs.release(player);
            return true;
        }

        // 返程可能被别的插件拒绝。确认返程或离线后，在事件栈外同时更新两份名册。
        boolean departures() {
            for (val id : List.copyOf(departing)) {
                val p = Bukkit.getPlayer(id);
                if (p != null && !service.returnMember(p)) {
                    retry = now + 20;
                    return false;
                }
                if (result != null) return false;
                departing.remove(id);
                roster.remove(id);
                players.remove(id, this);
                down.remove(id);
                offline.remove(id);
                deaths.remove(id);
                revived.remove(id);
                if (game != null) game.departed(id);
                val successor = roster.stream().filter(member -> !offline.containsKey(member) && !departing.contains(member))
                        .findFirst().orElse(roster.get(0));
                if (id.equals(parties.view(id).leader())) {
                    roster.remove(successor);
                    roster.add(0, successor);
                }
                parties.depart(id, roster.get(0));
                menuRevision++;
            }
            if (down.size() == roster.size() && wipeAt == Long.MAX_VALUE) wipeAt = now + policy.wipe();
            return departing.isEmpty();
        }

        void event(DungeonEvent.@NonNull Kind kind, @Nullable UUID player) {
            Bukkit.getPluginManager().callEvent(new DungeonEvent(kind, snapshot(), teamId, player));
        }

        @NonNull DungeonCheckEvent check(DungeonCheckEvent.@NonNull Kind kind, @NonNull UUID player) {
            val event = new DungeonCheckEvent(kind, snapshot(), teamId, player);
            checking = true;
            try {
                Bukkit.getPluginManager().callEvent(event);
            } finally {
                checking = false;
            }
            return event;
        }

        void tell(@NonNull String key, Object @NonNull ... args) {
            for (val id : List.copyOf(roster)) {
                val p = Bukkit.getPlayer(id);
                if (p != null) messages.send(p, key, args);
            }
        }

        int remaining(@NonNull UUID id) {
            return policy.revives() - revived.getOrDefault(id, 0);
        }

        boolean expired() {
            if (now >= deadline) finish(Result.TIMEOUT);
            else if (now >= wipeAt) finish(Result.DEATH);
            else for (val entry : offline.entrySet()) {
                if (now >= entry.getValue() && !withdraw(entry.getKey(), Result.DISCONNECTED)) {
                    finish(Result.DISCONNECTED);
                    break;
                }
            }
            return result != null;
        }

        void advance() {
            if (now < retry) return;
            if (result == null && rule.encounter() != null && !rule.encounter().requirements().isEmpty()) {
                val issue = problem();
                if (issue != null) {
                    plugin.getLogger().warning("encounters/" + launch.template() + ".yml " + issue);
                    finish(Result.CONTENT_ERROR);
                    return;
                }
            }
            switch (phase) {
                case PREPARING -> {
                    if (!claim.ready().isDone()) return;
                    dungeon = claim.ready().join();
                    phase = Phase.ENTERING;
                    if (rule.encounter() != null) rule.encounter().apply(dungeon.world());
                    for (val id : roster) {
                        if (check(DungeonCheckEvent.Kind.ENTRY, id).isCancelled() || result != null) {
                            finish(Result.ENTRY_FAILED);
                            return;
                        }
                    }
                    // 等待世界交付期间，附属可能重载过动作参数、怪物类型或变量声明。
                    providers.recheck();
                    if (!validate(roster, launch, policy, providers, this) || result != null) {
                        finish(Result.ENTRY_FAILED);
                        return;
                    }
                    // 所有人扣票并登记补偿后才发起第一笔传送，防止中途取消漏退。
                    for (val id : roster) {
                        if (!Recovery.begin(Bukkit.getPlayer(id), claim.id(), policy)) {
                            finish(Result.ENTRY_FAILED);
                            return;
                        }
                    }
                    for (val id : roster) {
                        val player = Bukkit.getPlayer(id);
                        entering = id;
                        try {
                            if (result != null || player == null || player.isDead() || !service.enter(player, claim.id()) || !mode(player)) {
                                finish(Result.ENTRY_FAILED);
                                return;
                            }
                        } finally {
                            entering = null;
                        }
                    }
                    if (result != null) return;
                    if (!present()) {
                        finish(Result.ENTRY_FAILED);
                        return;
                    }
                    deadline = now + rule.ticks();
                    if (rule.encounter() != null) {
                        game = new Encounter(rule.encounter(), dungeon, launch, roster, providers, messages, this::snapshot,
                                () -> phase == Phase.RUNNING && completeAt == 0 && !checking && offline.isEmpty()
                                        && now < deadline && departing.isEmpty() && down.size() < roster.size(), this::control);
                        games.put(dungeon.world(), game);
                        game.start();
                    }
                    if (result != null || !present()) {
                        finish(Result.ENTRY_FAILED);
                        return;
                    }
                    for (val id : roster) Recovery.admitted(Bukkit.getPlayer(id), launch.template(), policy.cooldown());
                    phase = Phase.RUNNING;
                    tell(game == null ? "started" : "encounter", rule.ticks() / 20, rule.x(), rule.y(), rule.z());
                    event(DungeonEvent.Kind.STARTED, null);
                }
                case ENTERING -> throw new IllegalStateException("入场未结束");
                case RUNNING -> {
                    if (expired()) return;
                    if (!departing.isEmpty() && !departures()) return;
                    for (val id : down) {
                        val p = Bukkit.getPlayer(id);
                        if (p == null || offline.containsKey(id)) continue;
                        if (p.isDead()) p.spigot().respawn();
                        if (result != null) return;
                        if (p.getGameMode() != GameMode.SPECTATOR) p.setGameMode(GameMode.SPECTATOR);
                        if (p.getGameMode() != GameMode.SPECTATOR || p.getWorld() != dungeon.world()) {
                            finish(Result.DEATH);
                            return;
                        }
                    }
                    if (!offline.isEmpty() || down.size() == roster.size()) return;
                    if (!present()) {
                        finish(Result.LEFT);
                        return;
                    }
                    if (completeAt > 0) {
                        if (now >= completeAt) finish(Result.COMPLETE);
                        return;
                    }
                    if (game != null) {
                        game.advance();
                        if (result != null || !departing.isEmpty() || !offline.isEmpty() || !present() || down.size() == roster.size()) return;
                        if (game.outcome() != null) {
                            if (game.outcome() == Encounter.Outcome.FAILURE) finish(Result.FAILED);
                            else complete(roster.stream().filter(id -> !down.contains(id)).findFirst().orElseThrow());
                            return;
                        }
                    }
                    for (val id : roster) {
                        val player = Bukkit.getPlayer(id);
                        if (!down.contains(id) && rule.reached(player.getLocation()) && (game == null || game.ready(player))) {
                            complete(id);
                            break;
                        }
                    }
                }
                case SETTLING -> {
                    if (!work.isDone() && now < deadline) return;
                    boolean confirmed = work.isDone() && !work.isCompletedExceptionally();
                    if (!confirmed) {
                        tell("unconfirmed", claim.id());
                        rewards.forEach((id, task) -> plugin.getLogger().warning("奖励核对 " + claim.id() + " " + id
                                + (task.isDone() && !task.isCompletedExceptionally() ? " 已确认" : " 待人工核对，不自动重放")));
                    }
                    phase = Phase.RETURNING;
                    event(confirmed ? DungeonEvent.Kind.SETTLED : DungeonEvent.Kind.UNCONFIRMED, null);
                }
                case RETURNING -> {
                    if (game != null) game.dispose();
                    boolean clear = true;
                    for (val id : roster) {
                        val p = Bukkit.getPlayer(id);
                        if (p != null && !service.returnMember(p)) clear = false;
                    }
                    if (!clear) {
                        retry = now + 20;
                        return;
                    }
                    if (!returned) {
                        returned = true;
                        event(DungeonEvent.Kind.RETURNED, null);
                    }
                    work = service.retire(claim.id());
                    phase = Phase.CLOSING;
                }
                case CLOSING -> {
                    if (!work.isDone()) return;
                    if (work.isCompletedExceptionally() && service.exists(claim.id())) {
                        phase = Phase.RETURNING;
                        retry = now + 20;
                        return;
                    }
                    if (game != null) games.remove(dungeon.world());
                    runs.remove(claim.id());
                    dispatchNeeded = !waiting.isEmpty();
                    for (val id : roster) {
                        players.remove(id, this);
                        if (Bukkit.getPlayer(id) == null) parties.quit(id);
                    }
                    event(DungeonEvent.Kind.CLOSED, null);
                }
            }
        }

        void complete(@NonNull UUID id) {
            val decision = check(DungeonCheckEvent.Kind.COMPLETE, id);
            if (result != null) return;
            if (decision.isCancelled() || !present() || !offline.isEmpty() || down.contains(id)) finish(Result.ABORTED);
            else if (decision.getDelayTicks() == 0) finish(Result.COMPLETE);
            else completeAt = now + decision.getDelayTicks();
        }

        boolean present() {
            for (val id : roster) {
                val p = Bukkit.getPlayer(id);
                if (p == null || !p.isOnline() || p.getWorld() != dungeon.world() || !allowed(p, "start")
                        || phase == Phase.ENTERING && !Recovery.matches(p, claim.id()) || p.isDead()
                        || down.contains(id) != (p.getGameMode() == GameMode.SPECTATOR)
                        || !down.contains(id) && policy.mode() != null && p.getGameMode() != policy.mode()) return false;
            }
            return true;
        }

        boolean finish(@NonNull Result reason) {
            if (result != null) return false;
            // 剧情动作与 COMPLETE 回调可能撤掉本局的提供者，不能等到下一刻才发现。
            if (reason == Result.COMPLETE) {
                val issue = problem();
                if (issue != null) {
                    plugin.getLogger().warning("encounters/" + launch.template() + ".yml " + issue);
                    reason = Result.CONTENT_ERROR;
                }
            }
            result = reason;
            phase = reason == Result.COMPLETE ? Phase.SETTLING : Phase.RETURNING;
            val noReward = game != null && game.outcome() == Encounter.Outcome.NO_REWARD;
            // RESULT 会触发附属清理，先为每位可领奖成员固定战绩。
            val progress = reason == Result.COMPLETE && !noReward && game != null && rule.actions() != null
                    ? game.progress(roster, down) : Map.<UUID, Map<String, Object>>of();
            if (game != null) game.stop();
            if (game != null && game.plan.usesLocalItems()) for (val id : roster) {
                val p = Bukkit.getPlayer(id);
                if (p != null) Recovery.clean(p);
            }
            event(DungeonEvent.Kind.RESULT, null);
            plugin.getLogger().info("挑战结果 " + claim.id() + " " + launch.template() + " " + reason + " " + roster);
            if (reason != Result.COMPLETE) {
                tell(reason.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'), claim.id());
                return true;
            }
            // 先锁定唯一结果，再调用可能触发其他事件的外部动作。失败只记录，不重复发奖。
            tell("complete");
            if (noReward) {
                work = CompletableFuture.completedFuture(null);
                return true;
            }
            for (val id : roster) {
                if (down.contains(id)) continue;
                try {
                    val player = Bukkit.getPlayer(id);
                    if (player == null) throw new IllegalStateException("结算时成员不在线");
                    if (rule.experience() > 0) player.giveExp(rule.experience());
                    if (rule.actions() != null) {
                        val logger = plugin.getLogger();
                        val runId = claim.id();
                        val data = progress.getOrDefault(id, Map.of());
                        rewards.put(id, rule.actions().give(player, launch, runId, data).whenComplete((ignored, error) -> {
                            if (error != null) logger.log(Level.WARNING, "通关动作失败 " + runId + " " + id, error);
                        }));
                    } else rewards.put(id, CompletableFuture.completedFuture(null));
                } catch (RuntimeException | LinkageError e) {
                    plugin.getLogger().log(Level.WARNING, "结算失败 " + claim.id() + " " + id, e);
                    rewards.put(id, CompletableFuture.failedFuture(e));
                }
            }
            work = CompletableFuture.allOf(rewards.values().toArray(CompletableFuture[]::new));
            deadline = now + 600;
            return true;
        }
    }
}
