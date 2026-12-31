# 单人和组队挑战

[使用手册](getting-started.md) · [内置模板](../server-plugin/src/main/resources/dungeons/demo.yml) · [公开招募与批次](extensions.md) · [运营与恢复](operations.md)

本页介绍基础挑战。仅写 `template` 和 `challenge` 即可开本，按需补充 [policy 运营策略](operations.md)。加入 `events` 后按[完整关卡](encounters.md)运行，普通出口还要满足 `finish-condition`，且本局已生成的波次全部结束。也可使用[脚本结局](flow.md#请求结局)。生成失败或局内动作出错时返回 `CONTENT_ERROR` 并撤离，不发通关奖。

## 先走完一局

新服等地图预热完成后，普通玩家执行 `/nd start demo`。进入石砖平台后向 X 正方向走 8 格，脚所在的方块变为 (8, 65, 0) 即通关。每人得到 5 点经验，随后回到各自的原位置。正式服开放前应调整奖励或移出 `encounters/demo.yml`。点灯试炼也使用这张地图，请按需保留 `dungeons/demo.yml`。

两人挑战时，甲依次执行 `/nd team create` 和 `/nd team invite 乙`，乙执行 `/nd team accept 甲`。两人都能用 `/nd team` 查看名单。由甲执行 `/nd start demo`，任一成员到达终点，双方都结算一次。队伍仍在，回收完成后可再开一局。

|命令|使用条件和结果|
|---|---|
|`/nd team create`|无队且没有正在处理的挑战时，以自己为队长。|
|`/nd team invite <玩家>`|队长邀请可见的本服在线玩家。每人保留最后一份邀请，60 秒内有效。|
|`/nd team accept <队长>`|重查在线身份、邀请来源、队伍和挑战锁。加入后不能再加入另一队。|
|`/nd team` 或 `/nd team info`|列出队长和成员。|
|`/nd team leave`、`/nd team disband`|队员退出队伍，队长解散。排队及挑战期间锁定手动改队。开启个人退场时由挑战更新名册并按顺序继任。|
|`/nd status`|查看可挑战的玩法，或查看自己的局号、阶段和结果。|
|`/nd start <玩法>`|无队玩家走单人路径，有队时队员可提议，由队长发起或确认。即使队长只有自己一人也要满足玩法人数。|
|`/nd leave`|默认结束整队挑战。开启[个人退场](assets.md)后，运行中尚有其他成员时仅本人退出。已确认的通关结果不能通过离开重置。|
|`/nd list`、`/nd abort <实例 UUID>`|管理员查看局号，取消准备中或进行中的挑战。已在结算或回收中的局不可重新决定结果。|

## 开放自己的模板

先准备 `dungeons/ruins.yml`，再新建 `encounters/ruins.yml`，重载后执行 `/nd start ruins`。没有任何玩法引用时，地图只提供管理和 API 入口。以下坐标适用于 回声石室的 64 区块地图，X、Z 的区块范围均为 12 至 19，出生脚部坐标 (204, 66, 204)。其他地图需要按实际地面调整。

```yaml
# 引用同名的地图。
template: ruins
# 设置玩家挑战规则。
challenge:
  # 最少人数，默认 1。
  min-players: 1
  # 最多人数，默认 4。
  max-players: 4
  # 必填。全体入场后开始计时，每秒按 20 刻计算。
  timeout-seconds: 60
  # 必填。终点脚部方块 X。
  finish-x: 212
  # 必填。终点脚部方块 Y。
  finish-y: 66
  # 必填。终点脚部方块 Z。
  finish-z: 204
  # 逐人给予的原版经验点数，默认 0。
  reward-experience: 3
  # 可选。空列表只发放上方配置的经验。
  reward-actions:
    - "delay: 3"
    - "give-exp: 7"
```

重载时检查字段、整数、正时限、非负经验、人数范围和终点边界。终点不能与出生脚部方块重合。可达性要在地图中实际验证。重载失败保留原有版本，成功也只改变新请求。不会自动把旧模板改为公开挑战。

### 动作与奖励

- 按每局冻结的成员名单逐人结算。先发原版经验，再求值各自的 NeigeItems Actions。上例每人合计 10 点，内置奖励和动作可以单独使用。只发原版经验时删除 `reward-actions` 或写空列表，仍需安装 NeigeItems。
- 动作列表在配置加载时交给 NeigeItems 的 `BaseActionManager` 编译。每人使用新的 `ActionContext`，执行者是本人，参数 `dungeonId` 是本局 UUID 字符串，`templateId` 是玩法 ID，`mapId` 是地图 ID。没有 Kether 或 JEXL 解析器。不要把玩家输入当成可执行配置。
- 通关和复活动作没有局内事件上下文。若 NeigeItems 将某项编译为调用局内操作的 `StringAction`，例如 `nd-component: record accepted` 或 `neigedungeon.nd-component: record accepted`，加载时会指出 `challenge.reward-actions[0].actions[0]` 或 `policy.revive-actions[0]` 等子项。将此调用移到[局内事件](extensions.md#校验每处调用)。普通消息、条件或 JS 文本中提及动作名不受影响。
- NeigeDungeon 不修改 OP 身份，也不为奖励临时授权。动作是服主管理的可信配置，执行权限和副作用仍取决于动作本身。请勿配置提权、重复派发或引用已卸载世界的长时间任务。
- 本局只确认一次结果。停止、异常或超过 600 刻仍未完成的动作会提示核对局号，避免自动重放已生效的奖励。外部动作可能已产生部分效果，超时不会撤回外部操作。这里没有跨崩溃发奖账本。
- 组队指令和 NeigeEngine 界面见[运营手册](operations.md)。关卡内的门票、死亡和断线规则按玩法配置。终点和通关奖只计算存活成员。

### 通关战绩

带 `events` 和 `challenge.reward-actions` 的关卡在有奖通关时，先冻结一次全队进度，为名册中每位未倒地成员填入各自的 `playerKills`，再停止关卡并发出 `RESULT`。即使监听器随后清理局内数据，所有领奖人的动作仍读取同一时刻的计数和列表。

若 `slay` 提前请求结局，战绩仍包含[同批死亡及结局前的同步击杀](combat.md#波次复用与归属)。发奖时成员须在线且未倒地，已经复活的队员可以领奖。`memberCount` 是当前名册人数，可能多于实际领奖人数。以下只读变量可在每人自己的 NeigeItems 奖励上下文中直接使用。

| 统计范围 | 可读字段 |
| --- | --- |
| 整局 | `tick`、`memberCount`、整数表 `numbers`、各命名字符串列表 `lists`、实体区域计数 `entityCounts` |
| 按波次名 | 累计有效死亡 `kills`、本轮死亡 `roundKills`、轮次 `rounds`、累计清完轮数 `clears`、剩余目标 `remaining`、当前已清完的波次名集合 `cleared` |
| 按怪物定义 ID | `mobKills` 统计本局有效死亡。`playerKills` 只统计本次领奖成员获得归属的击杀。无队员归属的死亡不会给任何成员增加个人击杀 |

例如在测试服的[原版回声石室](../examples/echo/encounters/echo.yml)中，把下列条件动作追加到 `challenge.reward-actions`，保留原有动作。若两人分别击杀两只和一只守卫，只有第一人额外获得 5 点经验。改用自定义怪物时，将 `HUSK` 改为对应的 `type`。

```yaml
# 合并到已有 challenge，保留人数、时限、终点和经验配置。
challenge:
  # 将此列表项追加到现有通关动作中。
  reward-actions:
    # 按当前领奖成员判断。
    - type: condition
      # 守卫波有三次有效死亡，且本人击杀至少两只尸壳。
      condition: "kills.getOrDefault('guard', 0) >= 3 && playerKills.getOrDefault('HUSK', 0) >= 2"
      # 满足条件时追加五点经验。
      actions: ["give-exp: 5"]
      # 未满足条件时只提示，不补发额外经验。
      deny: ["tell: 未达成守卫击杀目标"]
```

未记录的键用 `getOrDefault` 读取。战绩不读取外部变量或执行条件回调，不包含 `variables`、`checks`、`timers` 和 `areaCounts`。普通无 `events` 的挑战和 `policy.revive-actions` 只有原有的开本与实例参数。`nd-end: no-reward` 跳过经验和奖励动作。异步重载后新开的关卡也使用相同的战绩字段。失败或超时按局号和玩家 UUID 核对，禁止从 `RESULT` 或恢复逻辑重发。

## 状态与清理

主线程调用 `DungeonService.challenge(玩家 UUID)` 查询快照。返回 null 表示未参与。`id` 在排队阶段是请求 ID，领取后是地图实例 ID，`members` 中队长排在首位。以下状态与区块加载阶段分开。

|阶段|含义|
|---|---|
|QUEUED|排队等待容量，不领取实例、不收费。|
|PREPARING|发起人和成员均已锁定。无论是否领取预备实例，都等地图实际就绪。没有队伍的预备实例不计时、不发奖。|
|ENTERING|主线程按顺序传送并复核全员。传送被取消、改落点或失去资格都中止，已入场者返回。非成员不能通过呼叫传送或地图 API 混入。|
|RUNNING|全员已到场。每刻检查存活、成员所在世界和终点。超时与通关在同一次检查出现时优先超时。到达以服务端脚部方块为准，无需点击或执行通关指令。|
|SETTLING|结果已经固定为 COMPLETE。等待奖励动作完成，不阻塞主线程。|
|RETURNING|允许失败后重试返程。实例中的挑战成员死亡会保留背包、经验，主线程在死亡事件后执行重生和撤离。原世界不可用时回主世界出生点。|
|CLOSING|等待地图服务完成注销、队列关闭和目录回收。取消卸载或关闭失败时退回上一步重试，不会重新结算。关闭完成后解除成员锁。|

失败原因包括 TIMEOUT、LEFT、DISCONNECTED、DEATH、ENTRY_FAILED、CONTENT_ERROR、ABORTED 和脚本判负 FAILED。默认死亡或掉线结束本局。可按玩法开启复活、留位和门票。票据在成功开场前可退，失败不发通关奖。返程和待退票随玩家存档，队伍和战斗状态仅保留在当前进程。若第三方持续拦截传送或卸载，管理员应先排查该插件，禁止在有人或区块队列仍忙时强行删除世界。
