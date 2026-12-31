# 安装、升级与回退

[1.0.0 首次发行说明](../server-plugin/src/main/resources/migrations/1.0.0.md)和[版本索引](../server-plugin/src/main/resources/migrations/index.yml)随插件提供。首次安装无需手动迁移。先核对[对应构建](compatibility-1201.md)和所有前置。

## 1.2.0 的重连动作和计数

从 1.1.0 升级[无需手动迁移](../server-plugin/src/main/resources/migrations/1.2.0.md)。按需启用[重连动作](operations.md#重连后执行个人动作)。用两名玩家分别检查首次入场、重复重连和倒地旁观。附属可在留位时读取[局内整数快照](server-api.md#局内整数快照)。回退时一并还原使用 `rejoin` 的玩法和调用新接口的附属。

## 1.1.0 的波次、动作与战绩

从 1.0.3 升级[无需手动迁移](../server-plugin/src/main/resources/migrations/1.1.0.md)。旧怪物、动作和奖励 lambda 可继续使用。先升级 NeigeDungeon，再启用依赖 [`WaveMob`](authoring.md#按波次生成怪物) 或 [`Reward.WithProgress`](server-api.md#关卡扩展与结算) 的附属。原版怪物和旧提供者省略 `argument`。

- 首次启动检查日志和[专用预备份额](scale.md)。出错关卡会跳过对应的 `reserve-for`，共享份额及其他正常玩法的名额保留。若仅缺少提供者，相关玩法不能开局。
- 执行 `/nd debug components` 核对注册，再执行 `/nd reload`。已注册组件拒绝参数或发布前发现提供者变更时，旧规则继续有效。按[具体路径](extensions.md#校验每处调用)修正并等注册稳定后重试。编辑器若仅提示文件已写入，请核对备份和依赖后再重载。
- 若[奖励或复活动作](challenges.md#动作与奖励)提示 `只可用于局内事件`，将报错子项移入局内事件。由其他插件登记怪物的附属可采用[四参数注册](authoring.md#注册提供者)，核对任一插件停用时的回收。
- 两人组队验证[通关战绩](challenges.md#通关战绩)，再复核复活和无奖励通关。回退时一并还原使用新参数、接口或战绩字段的附属与配置。按局号审计已发奖励，避免重复结算。

## 1.0.3 的停用清理

从 1.0.2 升级[无需手动迁移](../server-plugin/src/main/resources/migrations/1.0.3.md)。停用时，插件会关闭投影并直接移除引导实体。卸载世界前先处理本副本的主线程区块任务。若无法排空，插件会保留实例目录。

在隔离测试服按[回声引路人](extensions.md)配置示例，执行 `/nd start guide`。在玩家能看到引路人时测试停用，核对返程、引导显示关闭以及世界回收。若清理失败，保留局号、实例目录和首条相关异常，按[排查说明](troubleshooting.md)处理。

## 1.0.2 的依赖停用

[无需手动迁移](../server-plugin/src/main/resources/migrations/1.0.2.md)。NeigeDungeon 跟踪启动时实际提供 NeigeItems 和 NeigeEngine 的两个插件实例。任一实例停用时，NeigeDungeon 会随之关闭，安排玩家返程并回收副本世界。同名旧实例的停用事件不会影响当前挑战。

使用 `plugin.yml` 的 `provides` 别名时，日志显示提供者的真实名称。请确认提供者具备所需 API，且其自身的前置已先启用。尤其在 Paper 1.20.1 #117 上，要核对启动日志中的加载顺序。恢复前置后重启服务器。

## 1.0.1 的关卡脚本

[无需手动迁移](../server-plugin/src/main/resources/migrations/1.0.1.md)。使用 NeigeItems 1.22.3 完整插件提供的 Nashorn 15.11.10，无需另装脚本引擎。重启后在测试服运行已有脚本关卡，核对脚本效果、结算和返程。

## 更换插件包

1. 暂停新开本，通知玩家完成或离开。用 `/nd list` 区分活跃局、排队和空闲预备世界。让玩家完成返程，未确认的奖励先按局号核对。
2. 正常停服，备份整个世界、玩家数据、`plugins/NeigeDungeon/`、关联插件配置和数据库。保留原始地图、`revisions/` 与对应版本的 JAR。只在停服后替换插件。
3. 同一后端只保留一个匹配的 NeigeDungeon JAR。示例先解压到临时目录，按文件合并。若修改 NeigeEngine 布局，单独检查其 `gui/` 目录。
4. 重启并等待预热完成。确认 `/nd st`、`/nd pool <地图>` 和 `/nd list`，用普通玩家检查开本、结算、返程、物品和实例回收。正式放开入口前再验证自己的付费关卡。

## 如何回退

单一玩法可以用[编辑器](studio.md)打开历史稿，检查并再次发布。更换插件版本或发生异常中断时，请先停服，恢复同一备份中的程序、世界、玩家、配置和数据库。不要用另一个游戏版本读取现有地形。已发出的外部奖励需与对应系统的记录一起核对。

修改普通配置只需 `/nd reload`。重载失败保留原有效配置，成功后旧局按原规则结束，旧排队取消。不要用第三方热卸载工具替换运行中的插件。
