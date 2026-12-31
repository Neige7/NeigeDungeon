# 地图导入与游戏内制作

[地图模板](maps.md) · [发布与回滚](authoring.md) · [动作与条件](flow.md)

## 试玩回声石室

按[配置实例](recipes.md)安装同版回声石室和 NeigeMobs 守卫。把 [studio.yml](../examples/echo/encounters/studio.yml) 放到 `encounters/`，再执行 `/nd reload`。关卡和制作面板均兼容原版客户端。

饥饿值至少 10 点时，执行 `/nd start studio`，从金块上的 (204, 66, 204) 出发。击败附近的石室守卫，再走到 (212, 66, 204)，每名合格成员获得 6 点经验。示例没有冷却，正式运营前请设置[策略](operations.md)。管理员在局外执行 `/nd edit open studio`、`/nd edit panel` 查看草稿。

`finish-condition` 要求击杀后的进度为 2。开场把进度设为 1，击杀本局守卫后才能领取奖励。

示例另有一个可选投递目标 `trial`，在 `tile` 区域接收一张纸。用 `/nd edit set deliveries.trial.item-condition.material DIAMOND` 可把它改为钻石。等待 `/nd edit info` 从 `READING` 回到 `EDITING`，检查错误信息。执行 `/nd edit undo` 可将物品条件还原为纸。详见[物品匹配](assets.md#物品匹配)。

## 权限

所有制作命令要求玩家身份和 `neigedungeon.edit.view`。`neigedungeon.edit` 默认仅 OP，包含下列全部子权限。单独授权时用表内全名。持有 `neigedungeon.admin` 不会自动取得制作权。

| 权限 | 允许的操作 |
|---|---|
| `neigedungeon.edit.view` | 打开已有玩法、查看会话、检查、取消 |
| `neigedungeon.edit.layout` | 选点、区域、出生和出口、方块、移动机关与波次位置 |
| `neigedungeon.edit.script` | 对象明细、增删改、条件、动作组、准入和奖励、读取历史草稿 |
| `neigedungeon.edit.publish` | 将本人有权修改的草稿发布到当前玩法 |
| `neigedungeon.edit.terrain` | 读取导入目录、预览与发布新地形。实际写入还需 publish |

建议勘图人员只授 view，搭建人员再加 layout。脚本权限能编写服务端执行的条件和奖励，只授予可信管理员。撤权后不能靠旧面板、选点器或未提交的采集任务完成发布。已交给工作线程的原子提交会完成，退出不会撤回这次写入。未发布的草稿仅在当前会话中存在。

## 盘点离线副本

先在服务器外备份原世界。仅将有权使用的、同一游戏版本的离线普通世界 `region/` 放到 `plugins/NeigeDungeon/imports/oldroom/region/`。可把 DungeonPlus 中某一个副本的玩法文件按下表放到 `oldroom/` 下。无需放整个插件目录、启动配置、账户或数据库。不要使用链接、运行中的世界或跨版本存档。

| 允许的来源 | 盘点与转换范围 |
|---|---|
| `region/r.X.Z.mca` | 统计区块头中的非空索引和外接矩形。预览另按坐标、DataVersion、FULL 状态和实际解压数据校验选区及外围 |
| `option.yml` 的 `dungeon-area` | 映射列表中形如 `hall: "206,68,206/201,66,201"` 的两角转成 `regions.hall`。保留端点，运行时按各轴最小值和最大值判定 |
| `option.yml` 其余字段 | 开场、条件、奖励按项报告，手工改写成 NeigeItems 动作或条件 |
| `monster.yml`、`obstacle.yml` | 分别对照开源 NeigeMobs 波次、区域和障碍 |
| `interact/*.yml`、`interct/*.yml`、`task/*.yml` | 两种目录拼写都会盘点，手工重建机关和时间线 |
| `actionscript/*.yml`、`kethers/*.yml`、`hologram/*.yml` | 对照动作组和显示。Kether、JEXL、提权及指令类旧脚本不导入 |

执行 `/nd import scan oldroom`。每页 8 条，用 `/nd import report 2` 看下一页。报告保留当前连接最近一次结果，附属可在主线程用 `DungeonService.importReport(UUID)` 读取只读列表。**已映射**是能转换的结构，扫描阶段还不知道本次选区，预览可能再拒绝越界项。**需手改**标出旧路径和目标。**拒绝**列出不安全、不支持或无效的内容。分类用于提示，所有旧脚本都不会进入编译器，原始脚本文本不写进报告。

只检查表内文件，分目录仅检查一层。一次最多 256 个 MCA、128 份玩法文件，每份玩法文件最多 256 KiB，合计最多 2 MiB。仅盘点玩法时允许没有 region。扫描不创建世界，不改源文件。未映射的旧准入、门票和奖励均不生效，准备运营前请逐项补齐。

## 从 64 区块地图新建关卡

先将同版本回声石室的 `r.0.0.mca` 放进 `plugins/NeigeDungeon/imports/oldroom/region/`。`gallery` 是新地图名，`studio` 是新玩法名。如果已安装本页的 `studio.yml`，请另选未占用的玩法名。

```text
/nd import preview oldroom gallery studio 12 12 19 19 204 66 204 212 66 204
/nd edit info
/nd edit check
/nd edit publish
```

前三个名字依次为来源、地图、玩法，限小写字母或数字开头，后续可用小写字母、数字、短横线和下划线，总长 1 至 48。随后四个数字为最小区块 X、Z 与最大区块 X、Z，两端都包含。最后六个为出生和出口的脚部方块坐标，每组按 X、Y、Z 排列。地图名在 `templates/`、`dungeons/` 中查重，玩法名在 `encounters/` 中查重，允许二者同名。

示例使用 12 至 19 的 8×8 区块，额外读取 10 至 21 的两圈外围，共 144 个完整区块。预览要求含外围最多 1024 个区块，每块解压后最多 8 MiB，总量最多 256 MiB。主线程从预载数据创建独立预览世界，玩家可实地查看入口和终点。进入不会扣票、运行关卡事件或发奖。

- 读取中用 `/nd import cancel` 放弃结果。已经进入预览用 `/nd edit cancel` 返程。
- 新骨架有 300 秒时限、开场提示、出口条件和可映射的区域，默认到达出口即可通关，无奖励。确认补齐需要的限制后再发布。第一次发布生成新地形、地图配置和玩法文件，不产生虚假的旧版本。
- 使用 `/nd edit info` 确认写入完毕。新开局无需全量重载。需要检查磁盘恢复时可在退出后 `/nd reload`，等待预热完成再开局。

## 游戏内编辑

进入编辑世界后用 `/nd edit panel`。按 T 打开聊天，点击文字可把命令填入输入框。可继续修改，回车才会提交。用 `panel waves` 或 `panel events.begin` 查看对象或脚本行。面板不会接管普通聊天或往背包发放工具。新增投递和放置机关时，编辑器会写入 `item-condition.material`。可用 `edit set` 修改该材质或 `rule`，详见[物品匹配](assets.md#物品匹配)。世界投影使用开源 NeigeEngine，没有引擎 Mod 的玩家看到[原版文字](extensions.md)。

下表省略 `/nd edit`。所有对象 ID 和引用都会交给关卡编译器再次校验。先创建被引用项，删除时先移除引用。失败不写入草稿。普通放置、破坏不计入修改。

| 操作示例 | 效果 |
|---|---|
| `select corners`、`region hall` | 主手左、右键指定两个方块，记录包含端点的区域。也可站在目标处用 pos1、pos2 |
| `select position` | 点选一个方块，下一次定位以该方块为准。默认用玩家脚部位置 |
| `select device key`、`select wave guard add` | 点击移动已有机关，或在方块上方添加怪物候选点 |
| `select block GOLD_BLOCK`、`select off` | 单次改动目标方块，或关闭选择器并丢弃待用坐标。点击需本人主手、同一编辑世界、六格内对准目标且事件未被取消 |
| `spawn`、`finish`、`block STONE` | 设置脚部位置或修改脚下方块。材质与方块实体限制沿用[基本编辑器](authoring.md) |
| `add wave guard dungeon:echo_guard 石室守卫` | 当前脚部建立使用开源 NeigeMobs 的波次 |
| `add pack mixed.front dungeon:echo_guard 前排` | 为新建或已有混合波次增加一组。简单波次和混合波次不能在同一节点混写 |
| `wave guard add`、`wave guard 1`、`wave guard remove 2` | 追加、移动、删除候选点。混合组可写 `mixed.packs.front` |
| `add door gate original` | 引用同名区域作为原墙，也可写实心门材质。先定义 gate |
| `add interaction key right GOLD_BLOCK` | 在选中的方块添加机关。可用 left、right、break、place、container，component 还需附属名。switch 省略材质，chest 改填战利品材质 |
| `add event secured slay guard`、`set events.secured.once true` | 创建事件或改触发参数。事件必须按配置显式启用机关和波次 |
| `add group call all`、`add step clock.20` | 新建命名动作组或时间点，目标、触发和循环遵守[流程约束](flow.md) |
| `add number stage 0`、`add checkpoint center` | 定义局内整数或脚部检查点 |
| `add zone guards hall 1`、`add delivery gift hall PAPER 2` | 检查区域实体数或投递指定材料 |
| `add display hint dungeon-guide 回声石室` | 增加局内显示，可再设 `set displays.hint.npc true` |
| `set waves.guard.amount 1`、`delete waves.guard` | 设置受支持的单值字段、删除对象。可选字段用 clear 移除。不能绕过引用和类型校验 |

### 编排动作和条件

以新建的 studio 为例，先在安全位置添加 guard，再按顺序编辑。命名组、事件、机关、投递、实体区域和时间点都可在相应节点下编辑。行号从一开始。新建脚本节点自带一条提示，请在发布前按玩法替换。

```text
/nd edit add number stage 0
/nd edit condition entry player.getFoodLevel() >= 10
/nd edit condition finish numbers.get('stage') == 2
/nd edit add group welcome all
/nd edit condition groups.welcome numbers.get('stage') > 0
/nd edit else groups.welcome add nd-set: stage 1
/nd edit action events.begin add nd-call: welcome
/nd edit action events.begin move 2 1
/nd edit action events.begin remove 2
/nd edit action events.begin add nd-wave: guard
/nd edit add event secured slay guard
/nd edit action events.secured 1 nd-set: stage 2
/nd edit action reward add give-exp: 6
/nd edit check
```

`action` 编辑成功分支，`else` 编辑失败分支，支持 add、行号替换、remove 和 move。失败分支要求有条件。删除最后一个必需动作会被拒绝。用 `condition <节点> clear` 清除可选条件。清除 finish 会恢复为恒真。根节点 `entry-condition` 使用 NeigeItems 准入上下文，在整队验证时与运营策略中的同名条件同时生效，不读尚未创建的局内变量。条件应无副作用。通关奖励按原结算机制只执行一次。

## 发布地形和回滚

`/nd edit check` 和 `/nd edit publish` 都要求依赖已注册，逐项检查[组件动作](extensions.md#校验每处调用)和[怪物参数](authoring.md#按波次生成怪物)。编辑命令行号从 1 开始，诊断中的 `actions[0]` 表示第一项。校验不会执行动作或生成怪物。

地形采集完成后、写盘前会再次检查，文件写入后安装新规则前也会复核。若提示文件已写入但依赖已变化，当前运行规则不会替换。保留文件与备份 UUID，核对模板、提供者身份和参数定义，恢复依赖或修正文件后执行 `/nd reload`。不要仅凭备份 UUID 判定发布成功。

| 命令 | 磁盘变化 |
|---|---|
| `/nd edit publish` | 已有玩法只更新关卡 YAML。方块以 blocks 保存，其他玩法不受影响 |
| `/nd edit publish edition` | 将固定 region 地图的预览修改写入新模板 edition。切换本玩法的 template，移除已写进地形的 blocks。旧地图不被替换 |
| `/nd edit rollback <备份 UUID>` | 只载入历史草稿。旧稿引用不同地图时，需先撤销未提交改动，系统会退出当前世界并打开历史地图。再 check 和 publish 才会真正回退 |

地形另存只支持已发布的固定 region 地图。含动态 `parameters.map` 的玩法需要先明确固定底图。编辑器每刻最多从当前世界提取一个有草稿方块改动的区块。未改区块与两圈外围取自只读原图。方块实体不得被编辑器替换。不要让其它插件在编辑世界写入临时方块或容器内容，改动区块会按实际区块快照导出。独立实体、玩家、POI 和世界元数据不随地形发布。

压缩、写文件和回读校验均在工作线程完成。新文件要求支持同目录硬链接，已有玩法要求原子替换。提交前复查原稿，发现冲突只撤回本次新建的条目，保留外部更改。不要让其他程序并发编辑或替换目录。多文件更新不能保证断电时全部完成，异常停服后先检查目标 ID 的地图、地形和玩法是否齐全，保留现场再从备份恢复。

地图版本保存在 `templates/<地图>/region/` 和 `dungeons/<地图>.yml`。关卡历史保存在 `revisions/<玩法>/<UUID>.yml`。回滚只切换一个玩法，原局继续用原版本。历史玩法引用的地图要一起保留。每个载入的地形版本都会占用预热内存，确认没有活动局、引用与回滚需求后再停服归档。
