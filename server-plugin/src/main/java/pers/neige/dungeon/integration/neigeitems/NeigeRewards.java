package pers.neige.dungeon.integration.neigeitems;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import lombok.NonNull;
import lombok.val;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import pers.neige.dungeon.runtime.challenge.ChallengeRules;
import pers.neige.dungeon.runtime.challenge.Launch;
import pers.neige.dungeon.runtime.encounter.Encounter;
import pers.neige.dungeon.runtime.encounter.EncounterPlan;
import pers.neige.neigeitems.action.Action;
import pers.neige.neigeitems.action.ActionContext;
import pers.neige.neigeitems.action.ActionResult;
import pers.neige.neigeitems.action.Condition;
import pers.neige.neigeitems.action.ResultType;
import pers.neige.neigeitems.action.ScriptWithSource;
import pers.neige.neigeitems.action.impl.RawStringAction;
import pers.neige.neigeitems.action.impl.StringAction;
import pers.neige.neigeitems.action.result.Results;
import pers.neige.neigeitems.manager.BaseActionManager;

/** 本插件共用的 NeigeItems 动作和条件编译器。 */
public final class NeigeRewards extends BaseActionManager implements ChallengeRules.Compiler, Messages.Compiler {
    final @NonNull String library;
    private record Source(@NonNull List<?> definitions, @NonNull String path) {}
    private final @NonNull ThreadLocal<Source> preparing = new ThreadLocal<>();

    public NeigeRewards(@NonNull Plugin plugin) {
        super(plugin);
        val items = org.bukkit.Bukkit.getPluginManager().getPlugin("NeigeItems");
        try (val input = items.getResource("JavaScriptLib/lib.js")) {
            if (input == null) throw new IllegalStateException("缺少 NeigeItems 脚本库");
            library = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            getEngine().eval(library);
        } catch (java.io.IOException | javax.script.ScriptException e) {
            throw new IllegalStateException("无法加载 NeigeItems 脚本库", e);
        }
        addConsumer("nd-controls", (context, text) -> {
            if (context.getPlayer() != null && context.getGlobal().get("controls") instanceof net.kyori.adventure.text.Component row)
                context.getPlayer().sendMessage(row);
        });
        addConsumer("nd-copy", (context, text) -> {
            if (context.getPlayer() != null && context.getGlobal().get("clipboard") instanceof String)
                Messages.copy(context.getPlayer(), text, context.getGlobal());
        });
        for (val op : EncounterPlan.OPERATIONS) {
            addFunction(op, false, (context, value) -> {
                if (!(context.getGlobal().get("encounter") instanceof Encounter run)) {
                    throw new IllegalStateException(op + " 只可用于局内事件");
                }
                run.apply(op, value, context.getPlayer());
                return CompletableFuture.completedFuture(run.ending() ? Results.STOP : Results.SUCCESS);
            });
        }
    }

    @Override public Messages.@NonNull Notice notice(@NonNull String key, @NonNull List<?> definitions) {
        val action = compile(definitions.stream().map(line -> {
            val parsed = compile(line);
            if (parsed == NULL_ACTION) throw new IllegalArgumentException("无效的动作对象");
            if (parsed instanceof StringAction text) {
                val id = text.getKey();
                if (getAction(id) == null || EncounterPlan.OPERATIONS.contains(id)
                        || id.equals("nd-copy") && !key.equals("save-region")
                        || id.equals("nd-controls") && !key.equals("edit-controls"))
                    throw new IllegalArgumentException("无效提示动作 " + id);
            }
            return parsed;
        }).toList());
        return (sender, values) -> {
            val context = new ActionContext(sender instanceof Player p ? p : null, values, new HashMap<>(values));
            context.setSync(true);
            action.eval(context).whenComplete((result, error) -> {
                if (error != null) org.bukkit.Bukkit.getLogger().log(java.util.logging.Level.WARNING,
                        "[NeigeDungeon] actions." + key + " 执行失败", error);
            });
        };
    }

    private @NonNull Condition checked(@NonNull String source) {
        val test = new Condition(this, source);
        if (test.getCondition() == null) throw new IllegalArgumentException("条件没有成功编译");
        return test;
    }

    @Override public @NonNull BiPredicate<Player, Launch> admission(@NonNull String source) {
        return admission(checked(source).getCondition());
    }

    @NonNull BiPredicate<Player, Launch> admission(@NonNull ScriptWithSource script) {
        return (player, launch) -> {
            val context = new ActionContext(player, new HashMap<>(), launch.bindings());
            context.setSync(true);
            return parseCondition(script, context).getType() == ResultType.SUCCESS;
        };
    }

    @Override public EncounterPlan.@NonNull Test condition(@NonNull String source) {
        // 使用 NeigeItems Condition 已编译的脚本和同一套绑定，保留异常以便指明关卡节点。
        return condition(checked(source).getCondition());
    }

    EncounterPlan.@NonNull Test condition(@NonNull ScriptWithSource script) {
        return (run, player) -> {
            try {
                val result = script.eval(context(run, player, false, false).getBindings());
                if (result instanceof ActionResult decision) return decision.getType() == ResultType.SUCCESS;
                if (result instanceof Boolean matched) return matched;
                throw new IllegalStateException("关卡条件需要返回布尔值或 NeigeItems 动作结果");
            } catch (javax.script.ScriptException e) {
                throw new IllegalStateException("NeigeItems 条件执行异常", e);
            }
        };
    }

    @Override public EncounterPlan.@NonNull Effect actions(@NonNull List<String> definitions) {
        // 参数均已校验，不能让占位符二次改写波次、门或时间线 ID。
        val lines = definitions.stream().map(line -> new RawStringAction(this, line)).toList();
        val action = lines.size() == 1 ? lines.get(0) : compile(lines);
        val internal = lines.stream().allMatch(line -> EncounterPlan.OPERATIONS.contains(line.getKey()));
        // 上下文每次独立创建，直接交给 NeigeItems 调度，无需再克隆一次。
        return (run, player) -> {
            val result = action.evalAsyncSafe(context(run, player, true, internal)).getNow(null);
            if (result == null || result.isStop() && !run.ending()) throw new IllegalStateException("局内动作未完成或中止");
        };
    }

    private static @NonNull ActionContext context(@NonNull Encounter run, @Nullable Player player, boolean effect, boolean internal) {
        val global = new HashMap<String, Object>();
        if (effect) global.put("encounter", run);
        // nd-* 处理器只读本局引用和执行者。保留外部变量读取及其失败语义。
        val params = internal && (player == null || run.plan.variables.isEmpty()) ? null : run.parameters(player);
        val context = new ActionContext(player, global, params);
        context.setSync(true);
        return context;
    }

    // NeigeItems 递归编译每个可执行分支。只检查已识别的动作，不扫描消息、脚本或条件文本。
    @Override public @NonNull Action compile(@Nullable Object raw) {
        val action = super.compile(raw);
        if (action instanceof StringAction text) {
            val key = text.getKey();
            val op = key.substring(key.indexOf('.') + 1);
            if (EncounterPlan.OPERATIONS.contains(op) && getAction(key) == getAction(op)) {
                val source = preparing.get();
                if (source != null) {
                    val path = locate(source.definitions(), raw, source.path());
                    throw new IllegalArgumentException((path == null ? source.path() : path) + " " + key + " 只可用于局内事件");
                }
            }
        }
        return action;
    }

    // 仅在拒绝时按原对象定位，避免相同文本或被权重筛掉的条目导致下标错误。
    private static @Nullable String locate(@Nullable Object node, @Nullable Object raw, @NonNull String path) {
        if (node == raw) return path;
        if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                val found = locate(list.get(i), raw, path + "[" + i + "]");
                if (found != null) return found;
            }
        } else if (node instanceof Map<?, ?> map) {
            for (val entry : map.entrySet()) {
                val found = locate(entry.getValue(), raw, path + "." + entry.getKey());
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override public ChallengeRules.@NonNull Reward prepare(@NonNull List<?> definitions) {
        return prepare(definitions, "challenge.reward-actions");
    }

    @Override public ChallengeRules.@NonNull Reward prepare(@NonNull List<?> definitions, @NonNull String path) {
        val previous = preparing.get();
        preparing.set(new Source(definitions, path));
        final Action action;
        try {
            action = compile(definitions);
        } finally {
            if (previous == null) preparing.remove();
            else preparing.set(previous);
        }
        return (ChallengeRules.Reward.WithProgress) (player, launch, instance, progress) -> {
            val params = launch.bindings();
            params.putAll(progress);
            params.put("dungeonId", instance.toString());
            val context = new ActionContext(player, new HashMap<>(), params);
            context.setSync(true);
            return action.eval(context).thenAccept(result -> {
                if (result == null || result.isStop()) throw new IllegalStateException("通关动作中止");
            });
        };
    }
}
