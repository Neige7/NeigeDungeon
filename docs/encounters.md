# 配置可复用的副本关卡

[地图](maps.md) · [基础挑战](challenges.md) · [回声石室地图定义](../examples/echo/dungeons/ruins.yml) · [完整玩法配置](../examples/echo/encounters/echo.yml)

## 安装回声石室

支持 Paper 1.20.1 #117 和 26.3 #277。安装对应版本的 NeigeDungeon、NeigeItems、NeigeEngine 及其前置。原版客户端可用指令组队。NeigeEngine 队伍界面见[运营手册](operations.md)，按行点击、刷新和 NPC 见[回声引路人](extensions.md)。

[宝库](assets.md)使用带双箱的专用地形，增加 `checkpoints` 和 `type: container`。`echo` 和 `siege` 没有启用局内物品限制。

本页介绍 `echo`。[封印石墙](combat.md)还演示混合波次、石墙开合、任务方块、投递和区域人数。

1. 按[配置实例](recipes.md)将同版 EchoChamber ZIP 合并到 `plugins/`。每人带两张未改名的纸，饥饿值至少 6 点。
2. 确认有 `templates/ruins/region/r.0.0.mca`、`dungeons/ruins.yml`、`encounters/echo.yml`。使用普通难度或更高，确保其它插件允许关卡生成生物。重启或由管理员执行 `/nd reload`，等待地图预热完成。安装依赖后需要重启。
3. 用 `/nd status` 查看关卡。单人直接执行 `/nd start echo`。双人时按[组队说明](challenges.md)邀请并接受，再由队长发起。仅引用地形的 `ruins` 没有公开挑战入口。
4. 试服建议带好武器和食物。演示关卡没有每日限制，宝箱奖励可带回主世界。正式服上线前请调整奖励、保护规则与开放权限。

### 游玩路线

|位置|推进方式|可观察结果|
|---|---|---|
|出生大厅 (204, 66, 204)|全队到齐|南门与东门关闭，生成 3 名各 20 血的回声守卫|
|第一室东门 X=222|击败本局三名守卫|36 格铁门恢复为空气，第二室出现磁石和宝箱|
|磁石 (227, 66, 207)|主手右击，等待 10 刻复位后再右击一次|全队共享两次充能，连续抢按不会越过冷却|
|宝箱 (227, 66, 209)|充满后留出一格背包，主手右击|第一位有效领取者得到 2 颗绿宝石，全队获得印记|
|第二室 (235, 66, 207)|开箱 20 刻后出现生命值 80 的石室执斧者|击败首领后 X=254 的封印门开启|
|出口 (259, 66, 207)|任意存活成员抵达脚部方块|核对首领、印记和充能状态，每名存活成员发 12 点经验，撤离并回收|

## 一张地图，多套玩法

`dungeons/<地图>.yml` 定义地形、坐标、走刻范围和预备实例。`encounters/<关卡>.yml` 的 `template` 引用地图名，`challenge` 定义人数、时限、出口和奖励，`policy` 定义门票、容量、复活和局内限制。复制 `echo.yml` 为 `hard.yml`，修改守卫的 `health` 和 `policy.ticket.amount`，即可用 `/nd start hard` 进入独立难度。只安装地图不会额外开放玩家入口。

关卡与地图 ID 可以同名。文件名使用小写英数、短横线和下划线，首字符必须是小写字母或数字，至多 48 个字符。每次重载将地图、引用、坐标、策略及脚本一起校验和发布。重载失败保留上个版本，已领取的局也保留当时的规则。预备实例没有队伍和玩法进度，未领取前不计时、不关门、不生成生物。

地图 API 的 `templates()`、`Dungeon.template()` 仍描述地形。用 `challenge(playerId).template()` 查询玩家实际选择的玩法 ID。关卡的 `/nd start` 走原有准备、全员入场、超时、结算、撤离和关闭流程。管理员 `/nd create ruins` 只领取地图，不能触发关卡奖励。

## 配置字段

用 `entity-zones` 检查区域内的实体，用 `deliveries` 接收投递。区域判定、原墙的 `original`、混编 `packs`、随机数量 `amount`、任务方块和击杀归属见[交互与战斗](combat.md)。

用 `parameters` 定义开本参数，用 `groups` 复用动作，用 `else-actions` 处理条件不满足的情况。循环时间线示例见[回声石室守点试炼](flow.md)。独立关卡条件允许非空列表，表达式必须返回布尔值或动作结果。

支持可选的 `schema-version`、`spawn`、`blocks`、`variables`、`displays`、波次 `provider` 和动作 `nd-show`、`nd-hide`。使用 [NeigeMobs 波次](authoring.md#neigemobs-波次)时可省略 `health` 继承怪物定义。不填提供者时按下表处理原版怪物。

配置以[完整示例](../examples/echo/encounters/echo.yml)为准。坐标均为原图的方块整数坐标，运行时按当前实例的世界解析。

|节点|格式和约束|
|---|---|
|`template`、`challenge`|必填。地图 ID 与[基础挑战配置](challenges.md)。每局有独立的角色名单、时间线和结果。|
|`policy`|可选。[运营策略](operations.md#策略按玩法隔离)仅作用于当前玩法。省略时默认免票，无额外准入限制。|
|`regions.<名称>`|两个三维角点，顺序任意，包含边界。按脚部方块判断。|
|`doors.<区域名>`|使用同名区域，指定实心、不受重力影响且遮光的材质。每扇门至多 256 格，仅填充空气。活物占位或已有方块会中断本局，避免关门覆盖玩家或容器。|
|`waves.<名称>`|`type` 为 Bukkit 可生成的 Monster，`name` 为显示名，`health` 为 1 至 1024，`positions` 为 1 至 64 个不重复的脚部坐标。必须在配置的实体走刻范围内。按实际怪物尺寸预留空间。|
|`numbers`、`lists`|整数和字符串列表的初始值。每局重新创建列表，动作仅修改本局已声明的变量。|
|`interactions.<名称>`|必填 `type`、`at` 和 `actions`，可加 `condition`。磁石用 `switch`。箱子用 `chest`，另填原版物品 `loot` 及一组内的 `amount`。|
|`events.<名称>`|必填 `trigger` 和 `actions`。可加 `condition` 与布尔 `once`，默认每局条件首次通过时执行一次。|
|`timelines.<名称>.<相对刻>`|按正整数刻升序执行，时间点可用引号。每个点有 `actions` 和可选 `condition`。|
|`finish-condition`|必填 NeigeItems 条件。仅在仍有资格、未超时、抵达出口且本局没有尚未结算的波次生物时求值。应明确写入必杀首领，防止尚未刷怪就能通关。|

## 事件、条件与动作

事件以每局全员实际入场为起点。玩家死亡、退出、断线、时间耗尽或管理员终止沿用基础挑战语义。超时优先于该刻的局内事件和通关。实体死亡与交互先记录，下一次挑战检查时才推进。人数采样之后依次处理重连、死亡及清波、区域实体、玩家区域变化、方块变更和点击、口令、投递、时间线、终点。初始入场也会检查所在区域。

|trigger 值|触发者和时机|
|---|---|
|`start`|全员成功传送后执行一次，队长为执行者。|
|[`rejoin`](operations.md#重连后执行个人动作)|留位成员成功返回原实例，以该成员为执行者。每次重连都要处理时设 `once: false`。|
|`enter hall`、`exit hall`|成员进入或离开 hall 时触发，执行者为该成员。要重复响应请设 `once: false`。|
|`gather hall`|从未到齐变成全员同时在 hall 时触发，由队长执行。|
|`kill guard`|本局 guard 波次的每个实体死亡时触发。按死亡计数，队内击杀者为执行者，其余情况由队长执行。|
|`clear guard`|本波全部绑定实体死亡后触发，执行者与最后一次死亡一致。显示名相同的其它生物不计入。|

所有条件由 NeigeItems 的 `Condition` 在加载时编译。表达式可用 `player`、`dungeonId`、`templateId`（关卡名）、`tick`（入场刻为 0）、`numbers`、`lists`、`kills` 和 `cleared`。后三类集合与数值表提供只读快照。例如 `kills.get('guard') == 3` 或 `!lists.get('keys').contains('echo')`。条件应保持无副作用。配置只交给可信管理员，NeigeItems 的脚本环境不提供不可信代码隔离。

局内 `actions` 由本插件的 NeigeItems 动作管理器编译并按序执行。这里接受下列即时字符串动作，每行用 `动作名: 参数`，外层加引号。参数按原文处理，禁止运行时把外部输入拼成目标。延时请用局内时间线。通关后的 `reward-actions` 仍使用[原有 NeigeItems 动作](challenges.md)，单独等待结果。

|写法|效果|
|---|---|
|`tell: 文本`、`nd-broadcast: 文本`|原生 NeigeItems 消息发给执行者，或向当前局全体广播。|
|`nd-wave: guard`|只启动首轮。主动开启下一轮用 `nd-next: guard`。生成被取消、实体被异常移除不会算作击杀。|
|`nd-close: bridge`、`nd-open: bridge`|先记录本局原方块数据再封门，开门时按快照恢复。同状态重复调用无副作用。|
|`nd-arm: stone`|首次放置机关，使用后再次调用可重新武装磁石。空闲或已领取的宝箱都不会因再次调用多发物品。|
|`nd-call: welcome`|执行命名动作组，按组选择目标和分支。|
|`nd-timeline: pulse`|启动时间线，沿用启动者。运行中重复启动不重置。一次性时间线自动结束，`cycle: true` 时各时间键分别循环。|
|`nd-stop: pulse`、`nd-restart: pulse`|停止或重新计时。新任务最早下一剧情刻触发。|
|`nd-end: success`、`nd-end: no-reward`、`nd-end: failure`|请求有奖通关、无奖通关或失败。允许绕过出口和清波要求，务必先检查关卡目标。|
|`nd-unset: charges`|删除本局当前整数值，仍保留声明。|
|`nd-set: charges 2`、`nd-add: charges -1`|设置、增加或减小整数。溢出按运行错误结束。|
|`nd-push: keys echo`、`nd-remove: keys echo`、`nd-clear: keys`|追加字符串、移除第一个相同值、清空列表。|

## 运行边界

- 机关和门只在动作明确执行时修改本局方块。箱子由服务端接管右击，不打开普通箱子菜单。只认主手、在场成员、近距离和未被其它插件拒绝的交互。同一玩家每刻最多提交一个有效目标。背包无空位时不消耗领取资格，不向地面丢物品。箱内奖励在领取时发放，后续挑战失败不会撤回。
- 在关卡内阻止常规挖掘、放置和爆炸破坏。仅在显式开启的任务格放行指定操作。没有覆盖所有外部插件、流体、活塞或物品带出路径。不要把高价值物品放进未受保护的普通容器。
- 每局用实际世界及生成实体 UUID 判定归属。波次生物不掉落原版战利品或经验，结束后清理仍存活的所属实体。关卡停止时取消未执行的时间点和交互。生成被取消或运行异常返回 `CONTENT_ERROR`，管理员按局号检查日志。
- 结算只在当前服务进程内去重。没有跨重启的发奖账本。断线保留和复活次数由[运营策略](operations.md)控制。现有地图、关卡编辑和服务器数据均应先备份。
