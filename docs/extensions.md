# 公开组队、批次开本与关卡扩展

[使用手册](getting-started.md) · [回声引路人关卡](../examples/echo/encounters/guide.yml) · [引擎投影](../examples/neigeengine/gui/dungeon-guide.yml)

## 体验回声引路人

1. 按[配置实例](recipes.md)安装 `ruins` 地形，把上方的 `guide.yml` 合并到 `encounters/`。备份现有文件，避免覆盖同名玩法。
2. 安装 NeigeDungeon、NeigeItems、开源 NeigeEngine、开源 NeigeMobs 及其运行依赖。确认 [dungeon:echo_guard](../examples/neigemobs/mobs/echo-guard.yml) 生效。要看金色世界投影，还需同版引擎客户端 Mod 和随包的 `NeigeEngine/gui/dungeon-guide.yml`。原版玩家不需要安装 Mod。
3. 启动后由单人或两人队长执行 `/nd start guide`。新局使用 8×8 回声石室，出生于 (204, 66, 204)。朝西北走近 (201, 66, 202) 的村民，右击接取试炼。全队共用进度，守卫只产生一只。
4. 击败守卫后，标题从 1/2 更新为 2/2。走近并对准头顶第二行文字右击，所有留在本局的合格成员各获得八点经验，随后返程。第一行、提前交付和旧目标均无效。示例允许反复挑战，正式服应自行配置冷却和奖励。

## 招募与审批

新队默认不列入目录。沿用 `neigedungeon.use` 和 `neigedungeon.team` 权限。[NeigeEngine 菜单](operations.md#组队界面)还要 `neigedungeon.menu`。没有公开的队伍仍可按已知队长名申请，队长批准后才加入。

| 操作 | 命令 | 菜单 |
|---|---|---|
| 创建、公开 | `/nd team create`、`/nd team public 2` | 队长点击名册下方按钮切换招募 |
| 撤下招募 | `/nd team private` | 撤下会清空本队待处理的申请 |
| 查找队伍 | `/nd team list [队长名前缀]`、`/nd team info <队长>` | 在「找队伍」中查看有空位的公开队伍 |
| 申请 | `/nd team apply <队长>` | 左击公开队伍 |
| 同意或拒绝 | `/nd team approve <玩家>`、`/nd team reject <玩家>` | 队长在「申请」中左击同意，右击拒绝 |
| 邀请与答复 | `/nd team invite <玩家>`、`/nd team accept <队长>`、`/nd team decline <队长>` | 队长点击候选人，受邀方选接受或拒绝 |
| 转让与踢人 | `/nd team transfer <队员>`、`/nd team kick <队员>` | 队长在「成员」中左击转让，右击移出 |

名额包含队长，可选 1 至 9999，不能小于当前人数。新队不传上限时不限制，之后省略则保留原值。挑战本身的最少与最多人数仍独立校验。列表按队长名排序，命令展示前 12 队，菜单可翻页。双方不可互见、队伍已满或队长已进入队列及挑战时不招募。

同一玩家各保留一份最新邀请和申请，有效期 60 秒。发邀请或申请不预占席位，接受和批准时重新核对。进入队列时冻结名单并撤销待处理邀请和申请。菜单只消费一次，在下一刻检查当前窗口、玩家会话、双方队伍和挑战状态。换队、换队长、重载、旧提案或过期操作需重新打开菜单。

## 限制短时间内的开本数量

修改 `plugins/NeigeDungeon/config.yml` 的 `dispatch`，然后执行 `/nd reload`。例如要让所有挑战合计每 40 个服务端刻最多启动两局，可以写成下面的配置。

```yaml
# 全局调度。
dispatch:
  # 每批可启动的挑战数，1 至 64。
  batch-size: 2
  # 每批的持续刻数，1 至 72000。
  interval-ticks: 40
```

两项默认都是 0，表示不限。只填一项、混用零和正数或写错字段会拒绝重载。计时从本批第一次领取地图开始。未用完的额度不累积。取消等待不占额度，已领取地图后即使准入被取消也会计入本批，避免失败重试导致集中建图。管理员单独创建地图和预备世界不计入挑战配额。

- 同时遵守各玩法 `max-instances`。同玩法先进先出，已满的玩法不阻塞其他有空位的玩法。队列每刻最多派发一份请求，显示的位置仍按同玩法计算。
- 等待时不扣票。出队会重新核对资格、物品、组件身份和怪物定义。成员离开、掉线或成功重载可取消等待，重载相同配额不会重置在用的批次。
- `/nd list` 查队列，`/nd abort <请求 UUID>` 取消等待。实际开本后改用挑战的实例 UUID。

## 显示、刷新和点击

`displays.<名称>` 同时声明 `provider: neigeengine` 和 `gui` 时使用内置适配。仅写提供者名时仍走原有 Display 扩展。

| 字段或动作 | 行为 |
|---|---|
| `at`、`npc` | 整数方块坐标。默认只显示文字，设为 true 后在此生成无 AI、不可交易的临时村民，文字移到头顶。请预留空间和视线。 |
| `content` | 双引号字符串中用 `\n` 分成 1 至 3 行，每行最多 80 字。显示和刷新时替换已声明的 `{number_变量名}`。模板长度应适配实际画布。 |
| `gui` | 引擎 GUI 定义 ID。每行使用独立世界投影，以 `line` 变量传入这一行。示例为短文本设计，长句请调整字号、宽度和偏移。 |
| `nd-show: keeper` | 同局同名只显示一次，按玩家分别选择投影或原版文字。 |
| `nd-refresh: keeper` | 只刷新已显示的对象。内置投影保留仍有效的会话，更新行内容并更换点击目标。外部 Display 关闭旧句柄后重新调用 show。 |
| `nd-hide: keeper` | 隐藏并释放。局结束也会清理未显式隐藏的对象。 |
| `trigger: npc keeper` | 主手右击引导员本体。 |
| `trigger: touch keeper 2` | 主手右击从上往下第二行。行号和 NPC 类型在加载期校验。 |

服务端以本局的实体和玩家身份决定是否接收点击，不接受客户端传入的进度或奖励。交互时和消费前都检查玩家在线会话、实例世界、名册、存活、`neigedungeon.trigger`、可见性、视线和五格距离上限。客户端自身的可达范围仍有效。已取消的点击不推进。每名玩家对同一处显示每轮只保留一次输入。事件条件须另行检查当前进度。使用一次性事件时，若条件失败并执行了 `else-actions` 也会消耗该次机会。示例的交付事件没有失败分支。

玩家没有可用的引擎会话或定义缺失时使用原版文字。每十个运行刻复查观察者。投影会话失效后旧点击不再生效，重连或恢复就绪时重新展示。其它附属自行创建的显示仍由其句柄负责。本功能提供局内村民和文字交互，不复制外部 NPC 数据库。

## 为附属注册组件

在主线程取得 `NeigeDungeonPlugin.dungeons().providers()` 返回的 [DungeonProviders](../server-plugin/src/main/java/pers/neige/dungeon/runtime/DungeonProviders.java)。服务与注册表位于 `pers.neige.dungeon.runtime`，状态快照位于 `pers.neige.dungeon.api`，事件位于 `pers.neige.dungeon.api.event`。以下代码放在依赖 NeigeDungeon 的 JavaPlugin 实例中，参数 `registry` 为该注册表。示例日志只记录机关结果。

导入 `pers.neige.dungeon.runtime.DungeonProviders`、`pers.neige.dungeon.api.ChallengeStatus` 和 `java.util.UUID`。`Action.validate` 中只检查参数，真正记录结果的代码放在 `execute`。

```java
var action = registry.action(this, "record", "记录交互结果", new DungeonProviders.Action() {
    @Override public void validate(String argument) {
        if (!"accepted".equals(argument) && !"rejected".equals(argument)) {
            throw new IllegalArgumentException("需要 accepted 或 rejected");
        }
    }
    @Override public void execute(ChallengeStatus state, UUID actor, String argument) {
        getLogger().info(state.id() + " " + argument);
    }
});
var condition = registry.condition(this, "member", "需要玩家触发", (state, actor) ->
        actor != null && state.members().contains(actor));
var interaction = registry.interaction(this, "floor", "核对出生点地板", (state, actor, device) ->
        device.equals("slab") && state.members().contains(actor));
```

在关卡中用 `nd-arm: slab` 启用下面的机关。未注册对应组件时，依赖它的玩法不能开本。

```yaml
# 地图的原有方块交互。
interactions:
  # 出生点地板。
  slab:
    # 使用附属的主手右击复核。
    type: component
    # 注册的交互类型名。
    provider: floor
    # 回声石室出生点脚下。
    at: [204, 65, 204]
    # 目标原方块材质。
    material: CHISELED_STONE_BRICKS
    # 经 NeigeItems 条件执行组件。
    condition: "nd-test: member"
    # 经 NeigeItems 动作传入固定参数。
    actions: ["nd-component: record accepted"]
    # 条件未通过时传入另一个经过校验的参数。
    else-actions: ["nd-component: record rejected"]
```

### 校验每处调用

`nd-component: record accepted` 将 `accepted` 交给 `record`，省略参数则传空串。`validate` 默认不做检查，原来的三参数动作 lambda 可继续使用。重写该方法时只检查静态参数，失败抛出 `IllegalArgumentException`。主线程可能多次调用校验器，执行时仍要复核会变化的条件。

在测试服把上例的 `rejected` 拼成 `rejectd`，即使每次交互都满足条件，`/nd reload` 也应指出 `interactions.slab.else-actions[0]` 和 `action:record`。路径里的序号从 0 起。改回后再重载。每处 `nd-component` 和[波次怪物参数](authoring.md#按波次生成怪物)分别检查，相同提供者不会只检查第一次调用。

- 加载时缺少提供者会告警，相关玩法无法开局。用 `/nd debug components` 核实注册名和所有者。即使同一关卡还缺少其他提供者，已注册组件的非法参数仍会报错。
- 已注册组件拒绝参数时，首次加载停用出错关卡并跳过该 ID 的[专用预备份额](scale.md)。后续重载拒绝整次变更，保留旧规则和预备池。
- 所有关卡校验结束后，发布前逐一核对各关卡引用的全部提供者。即使是另一个关卡的校验器撤销了先前的注册、换了同名实现或补上原先缺失的提供者，也会拒绝本次发布。遇到 `校验期间提供者已变化` 时，先让附属完成注册，再重新加载。
- 开本、队列派发及世界交付后入场前均复核提供者身份、静态参数、怪物类型和变量键。即使关卡只引用变量，等待期间该键失效也会阻止入场。[编辑器](studio.md#发布地形和回滚)也会在检查和发布时复核。

组件名以小写字母开头，后续可含小写字母、数字、下划线和短横线，最多 48 字符。同类型同名注册会失败。帮助为单行，最多 256 字。动作可接收一个原样传递的字符串参数。条件和动作在实例上下文执行时，玩家 UUID 可为空。交互收到的是成员 UUID 与机关 ID，返回 false 保留本次机关。条件及交互校验应无副作用，修改只在动作中做。不要阻塞主线程或跨线程操作 Bukkit。

保存返回的 Registration，卸载功能时调用 `close()`。插件停用自动按所有者注销。排队和活动局绑定各自使用的注册身份，同名新实现不能接管，旧句柄也不能注销新实现。缺少依赖会拒绝派发或令相关活动局以 CONTENT_ERROR 收尾。仅依赖其它组件的局继续运行。

## 事件和管理员调试

- [DungeonTeamEvent](../server-plugin/src/main/java/pers/neige/dungeon/api/event/DungeonTeamEvent.java) 通知创建、公开、撤下、邀请、拒邀、申请、拒绝申请、加入、离开、踢人、转让和解散。可读队伍 UUID、队长、关联玩家及名册快照。解散保留解散前的名单。申请获批和接受邀请都有 JOINED。
- [DungeonTriggerEvent](../server-plugin/src/main/java/pers/neige/dungeon/api/event/DungeonTriggerEvent.java) 提供挑战快照、配置名和可空玩家 UUID。MATCHED、OTHERWISE 表示执行过相应事件分支。ARMED、DISARMED 表示机关启停。SHOWN、REFRESHED、HIDDEN 表示显示状态变化。条件不通过且没有失败分支时不通知。
- 二者是主线程只读通知。需要否决准入、入场、离开或完成时，继续用 [DungeonCheckEvent](authoring.md)。不要在通知监听器内重复发奖。

| 需要 `neigedungeon.admin` 的命令 | 返回内容 |
|---|---|
| `/nd debug components` | 等待数、本批余量、注册名、所有者和帮助 |
| `/nd debug variable` | 常用变量及命名规则 |
| `/nd debug variable 玩家 number_stage` | 按在线玩家读取当前值，缺失时返回 null |
| `/nd debug group 玩家 welcome` | 本局 UUID、运行刻、目标类型与当前候选人。不会执行组条件或动作，不代表执行时一定命中 |
