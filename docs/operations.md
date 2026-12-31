# 玩家状态与运营

[运营与扩展](extensions.md)介绍公开招募、成员管理和跨模板批次配额。统一在 `config.yml` 的 `dispatch` 配置。未启用配额时仍按下文的玩法容量排队。

[使用手册](getting-started.md) · [挑战流程](challenges.md) · [关卡配置](encounters.md) · [运营策略示例](../examples/echo/encounters/echo.yml)

## 组队界面

`/nd menu` 和 `/nd team menu` 只打开开源 NeigeEngine 的组队界面。以 NeigeEngine 1.10.1 为例，服务端安装对应版本的引擎、NeigeItems 1.22.3 和 MySQLSaferModified，玩家安装匹配的 Forge 或 NeoForge 引擎 Mod。经过代理时按引擎说明配置转发。

首次启用时，若引擎尚未注册 `neigedungeon-party` 且同名文件不存在，插件会安装[内置布局](../server-plugin/src/main/resources/neigeengine/neigedungeon-party.yml)到 `plugins/NeigeEngine/gui/neigedungeon-party.yml` 并刷新界面定义。修改布局后执行 `/neigeengine reload`。通过 `/nd menu` 打开才能绑定玩家和队伍快照。没有可用的引擎连接时，按 `config.yml` 的 `actions.menu-unavailable` 提示使用 `/nd team help` 和 `/nd start 玩法名`。

![队长在副本页查看队员、玩法和门票](images/party.png)

右侧每页显示四项，底部可以翻页。队长可切换到「申请」和「成员」处理队务。队员提出挑战后，队长可在[提议确认页](images/party-confirm.png)逐项核对地图和开本参数。已在排队或副本中的玩家会看到当前进度和可用操作。

## 体验回声石室

按[安装说明](recipes.md)合并同版回声石室，确认 `encounters/echo.yml` 的 `policy`，执行 `/nd reload`。每名玩家准备两张未改名的纸和至少 6 点饥饿值。

1. 甲打开 `/nd menu` 创建队伍，在「邀请」中选择乙。乙打开 `/nd team menu` 接受邀请。左侧查看名册，底部刷新和翻页。
2. 队长在「副本」中点击 echo 开本。队员点击会先提出建议，队长在「查看提议」中核对参数再确认。相同玩法已有队伍时显示排队位置，等候期间不扣票。
3. 击败守卫、操作磁石、开箱、击败首领并前往出口。成员倒下时可用 `/nd revive`，每人一次，团灭后有 5 秒抢救时间。返回入口的路由须与地图的门和机关设计配合。
4. 主动退出用 `/nd leave`，这会取消全队排队或结束整局。掉线时保留席位 120 秒。通关经验只发给存活的成员，宝箱物品按原规则保留。演示地图没有每日次数限制。

## 组队和权限

|入口|服务器处理|
|---|---|
|`/nd menu`、`/nd team menu`|NeigeEngine 主界面。申请和成员按钮另支持右键拒绝与移出。下一刻重查界面会话、双方在线身份、队伍、挑战快照和权限。|
|`/nd team create`、`invite <玩家>`、`accept <队长>`|创建、邀请和接受。每名被邀请人只保留最近一份邀请。|
|`/nd team apply <队长>`、`/nd team approve <玩家>`|发起申请和批准。邀请和申请均有效 60 秒。|
|`/nd team transfer <队员>`|仅空闲队长可转让。新队长排在名册首位，原邀请和申请失效。|
|`/nd start <玩法> [名称=值 ...]`、`/nd team confirm <确认标识>`|队长或单人直接发起。无参数时确认标识为玩法名，[参数化提议](flow.md)使用消息中的玩法名和编号。最后一份建议有效 60 秒，变更名册、转让或成功重载后失效。|
|`/nd chat <文字>`|只向队内在线玩家发送文本。不会执行输入内容。实例内阻止队友的直接伤害和投射物伤害。|
|`/nd status`、`/nd leave`|查看当前请求或实例、排队名次、复活次数、倒下和断线人数。任意成员可以取消排队。运行中按该玩法的退场策略处理。|
|`/nd list`、`/nd abort <UUID>`|管理员查询实例和排队请求，按完整编号终止。排队编号和获派后的实例编号不同。|
|`/nd revive [玩家]`|普通玩家只能救起自己。管理员指定在线玩家可免次数救起，仍须在本局有效窗口内。|
|`/nd recover`|没有正在处理的挑战时重试本人未完成的返程或退票。|

`neigedungeon.use` 是普通玩家的基础权限。`neigedungeon.menu`、`neigedungeon.team`、`neigedungeon.chat`、`neigedungeon.start`、`neigedungeon.revive`、`neigedungeon.trigger` 分别控制菜单、组队、队聊、参战、主动复活与[关卡口令](combat.md)，默认开放。管理员权限为 `neigedungeon.admin`。每人都须通过配置的额外准入条件。离开和补偿不要求持有原入场权限。

编辑 [config.yml](../server-plugin/src/main/resources/config.yml) 的 `actions` 修改玩家、编辑和管理员提示，用 `menu` 设置纯文本标题和按钮。删除单项恢复内置默认值，动作列表设为 `[]` 可静默。未知配置项、空菜单文字或无法编译的提示会让重载失败，保留原配置。见[动作示例](config.md)。

如需额外的快捷入口，把[入口示例](../examples/neigeengine/gui/dungeon.yml)放进引擎的 `gui/`，重载后用 `/neigeengine open dungeon` 打开。按钮使用 NeigeItems 的玩家命令动作。客户端无权指定要扣的物品、队员或局号。

## 策略按玩法隔离

[宝库手册](assets.md)给出带 NeigeItems 门票、个人退场和动态复活点的完整配置。上面的 `echo` 仍使用普通纸和默认整队退场。

在 `encounters/<玩法>.yml` 中将 `policy` 与 `template`、`challenge` 并列。两个玩法即使共用地形，容量、排队和冷却仍独立。以下字段均写在 `policy` 下，可按需省略。若完整关卡还定义了顶层 `entry-condition`，则两处条件都要通过。

```yaml
# 追加到现有玩法的顶层。
policy:
  # 每位成员都需要挑战权限和至少 6 点饥饿值。
  entry-condition: "player.hasPermission('neigedungeon.start') && player.getFoodLevel() >= 6"
  # 只允许一队同时挑战。
  max-instances: 1
  # 每人收取指定的门票。
  ticket:
    # 菜单和提示显示的名称。
    name: 纸
    # 可从不同储物格收取。
    amount: 2
    # 引擎逐叠匹配。
    item-condition:
      # 这里只要求材质为纸，允许改名。
      material: PAPER
  # 每人可自行复活一次。
  revives: 1
  # 团灭后保留五秒自救时间。
  wipe-seconds: 5
```

|字段|规则|
|---|---|
|`max-instances`|默认 0 表示不限。正数统计从准备到关闭结束的挑战，不统计未领取的预备世界。相同玩法先进先出，队列每刻最多处理一份有空位的请求。|
|`entry-condition`|NeigeItems Condition，支持用 `player.hasPermission('节点')` 与其他条件组合。申请、队列派发和地图交付时逐人检查。只写无副作用的条件，不在表达式里扣物品。|
|`ticket`|可省略表示免票。配置后必须提供 `amount` 与 [`item-condition` 或 `rule`](assets.md#物品匹配)。可选 `name` 只用于提示，默认显示“门票”。|
|`ticket.amount`|每人 1 至 64 张。只合计储物格里满足本玩法门票规则的物品，忽略副手、装备和局内物品。保留每一叠的原始数据。|
|`continue-on-leave`|默认 false。开启后运行中个人离开或超出留位时间时，允许剩余成员继续并自动继任队长。|
|`game-mode`|可选 SURVIVAL 或 ADVENTURE，有局内物品时必须指定。|
|`blocked-items`|使用与门票相同的物品条件语法。`rule` 只能引用本条 `this` 和 `NeigeDungeon/item-conditions/` 中的名称。命中时禁止使用、对实体交互或食用。省略时不额外限制。|
|`blocked-projectiles`、`blocked-commands`|分别配置投射物类型和命令根列表，默认均为空。|
|`cooldown-seconds`|默认 0。成功开场时按玩家和玩法写入冷却到期时间，按现实时间计，离线仍计时。|
|`revives`、`wipe-seconds`|默认均为 0，死亡结束挑战。设置正数抢救时间开启死亡旁观和团灭窗口。个人可用次数不得为负，正数次数要求启用窗口。|
|`revive-actions`|成功复活后以本人身份执行 NeigeItems Actions，参数同通关动作。执行异常按局号记录，不自动重放。|
|`revive-at`|默认 spawn。另支持 checkpoint 和 death。优先原地时，危险位置退回检查点或入口。|
|`reconnect-seconds`|默认 0，掉线立即按离开处理。正数允许原成员在到期前回到原局检查点或入口，倒下者仍旁观。|

玩法权限写在 `policy.entry-condition` 中。命令管理权限不能绕过玩法条件。

重载成功时取消未派发队列，已领取实例使用原规则。死亡窗口、重连宽限和副本限时使用每秒 20 个服务端刻，卡顿时现实时间会更长。断线等待期间暂停关卡脚本和终点检查，世界本身仍走刻，挑战限时和团灭倒计时照常推进。不能把断线当暂停世界的手段。

## 重连后执行个人动作

设置正数 `policy.reconnect-seconds` 后，未倒地的成员在留位期内成功返回原实例才排入 `rejoin`，首次入场不会触发。Java 的 `DungeonEvent.REJOINED` 通知席位恢复。关卡动作等本局下一次允许推进时再执行，先于清波和口令。此时只处理仍在线、存活、在本局且非旁观的返回者。同一成员的多次待处理重连合并为一次，退场或结算时清除。

下面的片段合并到 `plugins/NeigeDungeon/encounters/<玩法>.yml` 的现有 `events` 中。玩法须已声明 `numbers.floor` 和 `numbers.phase`，用阶段 1 表示正在战斗。先在 NeigeAttribute 的 `neige-dungeon/` 定义并加载 `fatigue` 属性包，用 `/nd debug components` 确认 `na-choose` 已注册。

```yaml
# 关卡事件，保留已有事件。
events:
  # 只向返回的成员补发本层疲劳。
  restore-fatigue:
    # 成功回到原实例后排队。
    trigger: rejoin
    # 允许同局多人和同一成员重复重连。
    once: false
    # 偶数层且仍在战斗。
    condition: "numbers.get('phase') == 1 && numbers.get('floor') % 2 == 0"
    # 使用独立的本层规则组，不代替玩家选择。
    actions: ["nd-component: na-choose floor rule fatigue"]
```

`once` 默认是 `true`，同一事件在整局首次匹配成功后即消耗。上例只补发疲劳，个人自选项不会自动恢复。执行 `/nd reload` 后新开一局，对照偶数层战斗和选择阶段的重连结果。

## 扣票、补偿与重启

- 等全队校验通过、地图交付后才逐人扣票，并在第一人传送前为所有付款人登记原世界 UUID、位置、朝向、原模式和待退物品。失败时已进入的队员撤离，未进入的也会清算。背包满时只保留尚未放入的数量。腾出空间后执行 `/nd recover`，或下次登录重试。
- 全员到位并成功执行开场事件才确认收费。确认前的传送取消、落点偏移、开场刷怪异常都会退票。开场后的失败、超时、主动退出、关服或管理员中止不退已消费的门票。普通战斗物品不做背包快照回滚。
- 死亡保留背包和经验。原版重生进入旁观，不扣复活次数。复活要检查本人、局号、时限和安全落点，确认传送与模式恢复后才扣次数。倒下者不触发区域、机关、终点或通关奖。全员倒下且未在时限内救起成员就团灭，超时优先。
- 只认原玩家 UUID 和仍有效的实例 UUID。保留期满、原局结束或后端重启时按未完成记录返程，原世界不可用或位置不合适时使用主世界出生点。返程被拦截会保留记录。成功后再次登录或执行恢复命令不会重复返程。
- 记录存于玩家的 Bukkit 持久数据容器，与背包一起由 Paper 保存。正常停服与重新登录可恢复。异常断电受最近一次成功的玩家存档限制，不提供跨玩家原子事务、跨重启战斗续跑或第三方奖励重放。外部奖励状态不明时，按局号、玩家 UUID 和服务器日志人工核对。

出现异常先用 `/nd status`、`/nd list` 核对请求和实例。检查 `ENTRY_FAILED` 的传送拦截与准入条件、`CONTENT_ERROR` 的首个关卡异常、`DISCONNECTED` 的原席位与重连时限。不要根据世界名前缀清目录，不要在玩家数据恢复前降级。
