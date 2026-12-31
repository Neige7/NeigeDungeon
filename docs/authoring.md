# 内容制作、扩展与安全发布

[回声石室](encounters.md) · [运营与返程](operations.md)

[制作手册](studio.md)补充新建玩法、导入预览、选点、对象和脚本行编辑、子权限、独立地形与跨地图回滚。下文保留已有玩法的基本操作及接口说明。

可直接配置[引导员、投影刷新及逐行交互](extensions.md)，也可注册动作、条件和右击机关，监听队伍和剧情通知。用 Display 接口接入时仍由附属管理显示句柄。

[宝库](assets.md)需要带原箱的地图。检查和发布时应同时核对双箱另一半是否已被登记、放置位置、`source` 指向以及关卡中的 `policy.game-mode`。在副本中用测试身份操作，编辑预览不会代替真实领取、扣票和离本。

[交互与战斗](combat.md)在原有公开变量入口提供人数、实体、轮次、死亡与个人贡献。编辑检查也会核对混合波次、候选安全点数、原墙材质和任务方块。先在文件中声明新增节点，发布前用本地图实际走一遍。

编辑单位是一个已有的 `encounters/<关卡>.yml`。多人可以同时打同一关卡。写草稿时按底层地图加锁，使用同一地图的不同难度也不能同时编辑。运行局、编辑世界与源地图各自独立。只支持单服 Paper。

## 在游戏里改回声石室

完整编辑权限为 `neigedungeon.edit`，默认仅 OP。此权限能编写服务端脚本，**只授予可信脚本管理员**。权限检查与 `neigedungeon.admin` 分开。仅需定位或检查时可按[制作角色](studio.md#权限)授权。不要把可执行条件、外部变量键或者提供者名交给不可信输入。编辑期间不临时授予 OP。

1. 安装本版[回声石室](encounters.md)和 NeigeItems，等待预热完成。在其他世界执行 `/nd edit open echo`。进入独立副本后用 `/nd edit info` 查看会话。不会执行关卡脚本、扣票或发奖。
2. 站在第一室 (203, 66, 204)，执行 `/nd edit spawn` 和 `/nd edit block GOLD_BLOCK`。出生点变成当前脚部位置，脚下预览金块。执行 `/nd edit undo` 可撤销最后一次修改。
3. 用 `/nd edit action events.lock-hall add nd-broadcast: 欢迎来到回声石室` 追加一条动作。用 `/nd edit condition events.lock-hall numbers.get('charges') == 0` 设置条件。修改后先用 NeigeItems 编译，出错不替换当前草稿。
4. 执行 `/nd edit check` 核对引用、脚本、波次位置、出生点、终点、门与机关，再执行 `/nd edit publish`。保存备份 UUID 并确认收到发布成功提示。若仅提示文件已写入，按[发布与回滚](studio.md#发布地形和回滚)处理。成功后新开局使用新版本，已经领取地图的挑战仍持有旧版。该关卡的排队请求取消，旧版菜单和开本提议失效。
5. 如需撤回，仍在该关卡编辑会话中执行 `/nd edit rollback <备份 UUID>`。这一步只把历史文本读成草稿。再次检查并发布，当前版也会成为一份新备份。最后用 `/nd edit cancel` 退出。

### 命令速查

下表都省略 `/nd edit`。位置取当前脚部方块，坐标保持原图坐标系。

|参数|效果|
|---|---|
|`open <关卡>`、`info`|领取独立编辑世界，查看实例、阶段、可撤销数、最近备份和错误。外部可在主线程调用 `DungeonService.edit(UUID)` 读取 EditStatus。|
|`pos1`、`pos2`、`region <区域名>`|记录两个角点，新增或更新含端点的命名区域。|
|`spawn`、`finish`|修改本关卡的出生点或出口。复活、重连使用同一关卡出生点。|
|`wave <波次名> <序号>`、`device <机关名>`|修改已有波次的第几个位置或移动磁石、宝箱，序号从 1 起。|
|`block <材质>`|在脚下预览一处方块变更。最多 256 格，禁止覆盖方块实体。|
|`action <节点> add <动作>`、`action <节点> <行号> <动作>`|追加或替换成功分支动作，行号从 1 起。节点包括 `events.<名>`、`interactions.<名>`、`groups.<名>` 和 `timelines.<名>.<刻>`。失败分支、排序和奖励见[编排动作和条件](studio.md#编排动作和条件)。|
|`condition <节点或 finish> <表达式>`|设置上述节点或出口的 NeigeItems 条件。|
|`undo`、`cancel`|撤销一个草稿版本，最多保留 32 次。取消整个编辑会话可用 cancel 或 `/nd leave`。|
|`check`、`publish`、`rollback <UUID>`|检查、提交当前草稿、读取历史版本。发布或读档进行中禁止继续改稿。已经提交的文件写入会在退出前完成。|

普通放置、破坏与点击不计入草稿。方块修改保存在关卡 YAML 的 `blocks` 中，只影响该关卡世界。支持 STONE、STONE_BRICKS、COBBLESTONE、DEEPSLATE、POLISHED_ANDESITE、GOLD_BLOCK、GLASS、SEA_LANTERN、AIR。移动前确认有安全落脚点。地形大修请离线制作同版 MCA。重启或断线不保留未提交的草稿，返程沿用玩家的恢复记录。

### 文件生命周期

- 全量重载成功后需重新打开编辑会话，重载失败保留有效版本和原会话。首次加载时，无效的关卡、策略或脚本会单独报告并关闭相应挑战。地图地形等基础配置仍需完整可读。
- 发布已有的关卡时，工作线程在目标目录写临时文件，核对打开时的原文，把原文另存为 `revisions/<关卡>/<UUID>.yml`，再次核对后以原子移动替换。主线程确认成功才替换这一关的内存规则。出错时查看 info 和控制台，原稿未变可重试。遇到外部改动请保留其内容、取消会话、重载后重新编辑。
- `policy` 随同一份关卡校验、发布和回滚。发布前检查所选修订的门票及准入条件，省略 `policy` 会恢复默认免票规则。已领取的局始终使用开本时的规则。
- 不允许在路径中放符号链接。文件系统必须支持同目录原子替换。检查只能发现比对时已经存在的差异，不提供跨进程写锁。不要让另一个程序同时发布。发布可能重新格式化 YAML，备份保留原文。定期离线归档历史版本。
- 只读检查不会运行脚本或试刷怪物。动态条件、模型尺寸和实际玩法仍要开局验证。依赖失效时先恢复插件再检查对应文件。发生脚本执行错误，按关卡文件、节点与局号查日志。回滚不会回收已发出的奖励。

## 可选配置

省略 `schema-version` 等同于结构 1，显式旧版和未知版本均拒绝。可在现有关卡顶层加入下列字段。提供者示例需要先注册对应附属。

```yaml
# 关卡结构版本。
schema-version: 1
# 本关卡独立出生点。
spawn: [203, 66, 204]
# 只在本关卡应用的方块。
blocks:
  # 出生点下方的地板。
  203_65_204: GOLD_BLOCK
# 只允许服务端事先声明的外部只读键。
variables:
  # 由自有 quest 附属返回章节名。
  chapter_name: quest current_chapter
  # 通过 PlaceholderAPI 查询已安装的扩展，不写两侧百分号。
  player_name: papi player_name
# 外部显示定义。
displays:
  # 入口引导。
  hint:
    # 注册显示的附属名。
    provider: guide
    # 实例内原图坐标。
    at: [204, 69, 204]
    # 传递给附属的文本或显示预设名。
    content: 回声石室
```

在事件动作中使用 `"nd-show: hint"` 与 `"nd-hide: hint"`。同局同名重复显示只创建一次。结束自动关闭所有仍然显示的对象。需要 NeigeEngine 世界 GUI 时，附属可在 `Display.show` 中按当前世界筛选本局成员，核对客户端会话后使用 `EnginePlayer.showWorldGui`，实例键包含局号与显示 ID。关闭句柄调用 `hideOverlay`，并撤销自己创建的观察者和任务。不要把画面状态作为通关依据。原版客户端通过指令组队和选本，图形操作见[组队界面](operations.md#组队界面)。

## NeigeMobs 波次

本例在同版 Paper 上使用开源 NeigeMobs 1.3.1、NeigeItems 1.22.3 和已就绪的 MySQLSaferModified。将[示例守卫](../examples/neigemobs/mobs/echo-guard.yml)放进 `plugins/NeigeMobs/mobs/`，确认定义已生效。修改[回声石室](../examples/echo/encounters/echo.yml)的 `waves.guard`，保留原有 `name`、`positions`，删去该波的 `health`，将 `type` 替换成下面两项。首领可以继续走原版。

```yaml
# 由 NeigeMobs 创建实体。
provider: neigemobs
# 已生效的完整定义 ID。
type: dungeon:echo_guard
```

执行 `/nd reload` 后用 `/nd start echo` 验证。外部波次可省略 `health`，此时保留提供者生成的生命上限与当前血量，示例为 36。显式提供 1 至 1024 时会调用 Bukkit 设置上限和当前血量，后续属性仍由外部插件管理。波次仍会设置显示名、禁止拾取和远离消失。原版波次仍须填写血量。

开本前按完整 ID 检查活动定义。每个坐标通过 NeigeMobs 的生成服务创建新实体，只按实际返回实体的 UUID 记账。派生召唤物不自动计数。生成被拒绝或运行中提供者被撤销时引用局按内容错误结束。停用后新局不能使用该提供者。副本不会冻结外部插件的定义版本，修改定义前应先排空相关挑战。

接入使用开源版 `getApi()`。怪物登记和死亡确认可跨刻。副本以未取消的 Bukkit 死亡事件推进关卡，只清空该事件的原版掉落和经验。NeigeMobs 自身的技能、额外掉落与死亡账本独立。由副本统一发奖时，应在专用怪物定义中关闭相应额外奖励。不要对同一死亡再发一份副本奖励。

PlaceholderAPI 是可选依赖。编译接口为 2.11.6，部署前请确认所用发行版支持当前 Paper 且正常启用。

## 公开接口

独立附属在 plugin.yml 声明依赖 NeigeDungeon，使用对应服务端构件作为 compileOnly。由 `JavaPlugin.getPlugin(NeigeDungeonPlugin.class).dungeons()` 取得服务。以下操作、回调和事件都在 Paper 主线程。不要阻塞等待或把 Bukkit 对象带到异步任务。

### 注册提供者

```java
var providers = service.providers();
var guard = providers.mob(this, "guard", (type, at) -> {
    if (!type.equals("stone")) throw new IllegalArgumentException(type);
    return at.getWorld().spawn(at, Husk.class);
});
var key = providers.variable(this, "quest", (player, status, name) -> status.template());
var sign = providers.display(this, "guide", (instance, at, content) -> {
    var text = at.getWorld().spawn(at, TextDisplay.class);
    text.setText(content);
    return text::remove;
});
```

- 名称以小写字母开头，最长 48 字符，仅使用小写字母、数字、下划线和短横线。相同类别重名直接拒绝。主动撤销调用返回值的 `close()`，插件停用时自动撤销。同名重新注册不能接管旧局。只结束引用失效提供者的对局。
- 若生成器借用另一插件登记实体，调用 `providers.mob(this, "guard", provider, dependency)`，最后一项传登记插件的 `Plugin` 实例。注册时两者都要启用。任一停用时，副本先撤销注册并在登记服务关闭前移除该提供者的波次怪物。自己管理实体时继续用三参数注册。
- Mob 必须返回新建、有效、属于本局世界的非玩家生物。关卡覆盖名称，显式指定 `health` 时覆盖生命值，以 UUID 记录归属。提供者自行负责额外召唤物和外部奖励。Display 返回的句柄负责撤销本次显示及相关任务。提供者初始化到一半抛错时，自行清理尚未交出的资源。
- Variable 只读，接收当前玩家、不可变挑战快照和固定键。Mob 与 Variable 可实现 `supports`，用于在发布及开局前验证 ID。PAPI 只检查扩展是否注册，具体参数需在有玩家时验证。不要在读取器里扣物、执行指令或递归解析占位符。

### 按波次生成怪物

在上例的附属中导入 `pers.neige.dungeon.runtime.DungeonProviders`、`org.bukkit.Location` 和 `org.bukkit.entity.Husk`。仍用 `providers.mob` 注册。需要读取本局信息时，实现 `DungeonProviders.WaveMob`。下面的提供者只接受 `stone` 类型，允许用 `glow` 标记整组守卫。

```java
var waves = providers.mob(this, "stone-wave", new DungeonProviders.WaveMob() {
    @Override public boolean supports(String type) {
        return "stone".equals(type);
    }

    @Override public void validate(String type, String argument) {
        if (!argument.isEmpty() && !"glow".equals(argument)) {
            throw new IllegalArgumentException("仅支持 glow 或省略 argument");
        }
    }

    @Override public Husk spawn(String type, Location at, DungeonProviders.WaveContext ctx) {
        int floor = ctx.numbers().getOrDefault("floor", 1);
        getLogger().fine(ctx.challenge().id() + " " + ctx.wave() + " round=" + ctx.round() + " floor=" + floor);
        var mob = at.getWorld().spawn(at, Husk.class);
        mob.setGlowing("glow".equals(ctx.argument()));
        return mob;
    }
});
```

在测试服的 [`encounters/echo.yml`](../examples/echo/encounters/echo.yml) 中，合并以下片段到 `waves.guard`。替换原有 `type`，保留 `name`、`positions` 和 `health`。启用附属后执行 `/nd reload` 和 `/nd start echo`，在大厅集结，检查三名守卫是否发光。把 `glow` 改为 `glo` 后重载应定位到 `waves.guard.argument`，原配置继续生效。

```yaml
# 本附属注册的波次怪物提供者。
provider: stone-wave
# 由该提供者识别的类型。
type: stone
# 本组生成发光守卫，省略时不发光。
argument: glow
```

首次生成本组怪物时创建 `WaveContext`，组内实体共用该快照。`challenge().id()` 为本局 UUID，`wave()` 为波次名，`round()` 是该波从 1 开始的轮次。`numbers()` 是当时本局整数的只读副本。关卡可自行声明 `numbers.floor` 表示楼层，示例未声明时取 1。`argument()` 是该组的固定字符串，省略时收到空串。混编时将 `argument` 写在 `waves.<波次>.packs.<组名>` 下，各组独立。

`validate(type, argument)` 默认不做检查。附属可在主线程校验静态参数并用 `IllegalArgumentException` 说明原因。`supports(type)` 仍单独检查类型可用性。`WaveMob` 也可用三参数 lambda 实现。不要直接调用它的两参数 `spawn`，缺少波次上下文时会抛出 `IllegalStateException`。旧 `Mob` 的两参数 lambda 保持有效。原版怪物和旧提供者都应省略 `argument`，显式空串也会被配置检查拒绝。

### 变量

使用 `service.variable(playerId, key)` 或 `%neigedungeon_<key>%`。未知键及无对应会话时 Java 返回 null。异步 PAPI 请求返回空文本。名称只在前缀处分隔一次，支持含下划线的键。

附属需要多个整数时，可在 Paper 主线程按成员 UUID 读取[局内整数快照](server-api.md#局内整数快照)。留位期间也可查询。重连时需要运行关卡动作请使用 [`trigger: rejoin`](operations.md#重连后执行个人动作)。

|键|含义|
|---|---|
|`team_id`、`team_size`、`leader`、`leader_name`、`is_leader`|队伍 UUID、人数、队长 UUID、在线队长名、本人是否队长。单人无队时队伍 ID 为空，按本人一人计算。|
|`instance`、`template`、`phase`、`result`、`queue`|局号或排队请求号、玩法 ID、阶段、已确定的结果、队列位置。尚无结果时返回空文本。|
|`map`、`param_<名称>`、`script_outcome`|所选地图、开本参数与脚本请求的结局。请求可能被否决，最终结果以 RESULT 为准。见[关卡流程](flow.md)。|
|`down`、`revives`、`tick`|本人是否倒地、剩余复活次数、局内逻辑刻。|
|`checkpoint`、`revive_at`|本局已激活的检查点名和当前复活策略。尚未激活时没有检查点值。|
|`number_<名>`、`list_<名>`、`kills_<波次>`、`cleared_<波次>`、`timer_<名>`|本局整数、逗号连接的列表、击杀、清波与计时器已走刻数。|
|`var_<别名>`|本关卡声明的外部变量。局内 NeigeItems 条件还可直接用 `variables.get('chapter_name')`。外部返回值不拼接到动作名、脚本或命令中。|

### 事件时序

使用 Bukkit 的 `@EventHandler`。两类事件提供 `getKind()`、`getChallenge()`、`getTeamId()` 和 `getPlayerId()`。队伍 ID 可能为空，整局通知没有玩家 ID。快照只含 UUID、成员顺序、玩法、阶段和结果。

|事件|时点与结果|
|---|---|
|DungeonCheckEvent.ADMISSION、ENTRY|申请领取实例后整队检查一次，地图准备完成后按成员检查。任一取消则整队不扣票、不入场。|
|DungeonCheckEvent.LEAVE|可否决主动离开。断线、跨世界离场、强制终止及系统撤离不允许拦截。|
|DungeonCheckEvent.COMPLETE|满足通关条件后只发一次。取消按 ABORTED 处理。可调用 `defer(12)` 延迟 12 刻，多监听器取最大延迟，范围 0 至 200 刻。仍检查时限、在场和生存状态。若剧情或回调撤销本局提供者，提交成功结果时改为 `CONTENT_ERROR`，不发奖。|
|DungeonEvent.STARTED、DOWNED、REVIVED、REJOINED|开场成功、倒地、复活、按原席位重连。只读通知。|
|DungeonEvent.RESULT|结果已锁定，有奖关卡的[奖励动作战绩](challenges.md#通关战绩)已经冻结，动作尚未执行。不得在此重复发奖。|
|DungeonEvent.SETTLED 或 UNCONFIRMED|通关奖励已确认，或执行报错、等待超时。未确认时人工核对，不重放奖励。|
|DungeonEvent.RETURNED、CLOSED|在线成员已撤离，随后世界关闭并解除成员锁。离线角色另由返程记录恢复。|

表内枚举写法省略了 `Kind`，例如 `event.getKind() == DungeonCheckEvent.Kind.COMPLETE`。监听器应按局号区分不同对局。Bukkit 会记录抛错监听器，后续事件不重放。断服后的整局恢复、跨进程发奖去重和跨服集结不在本次范围内。
