# 服务端 API

入口类 `NeigeDungeonPlugin` 和交付结果 `Dungeon` 位于 `pers.neige.dungeon`。参阅[事件与提供者](authoring.md)和[组件注册](extensions.md)。

|相对包名|职责|
|---|---|
|`api`、`api.event`|`ChallengeStatus`、`EditStatus` 和四种公开事件|
|`runtime`|`DungeonService`、`DungeonProviders`、挑战与编辑会话的生命周期|
|`runtime.challenge`、`runtime.encounter`|开本参数、策略、返程补偿、关卡编译与执行|
|`runtime.party`、`runtime.item`、`runtime.editor`|队伍和菜单、物品条件与来源、编辑和地形文件|
|`config`、`command`|配置读取、指令和帮助|
|`integration`、`integration.neigeitems`|外部插件接入、统计、NeigeItems 动作与条件|
|`platform`|两个 Paper 版本的世界与区块适配|

主线程用 `pool(地图 ID)` 取得只读 `DungeonService.PoolStatus`，用 `loadedChunks(world)` 取得图内已加载的区块坐标对。详见[统计口径](scale.md#查询和导出)。

使用目标版本插件作为 `compileOnly` 依赖，在调用方的 plugin.yml 声明对 NeigeDungeon 的依赖。主线程通过 `JavaPlugin.getPlugin(NeigeDungeonPlugin.class).dungeons()` 取得服务。等 `templates()` 已包含目标 ID 再创建。不要在主线程上对未完成的 Future 调用 get 或 join。

主线程调用 `challenge(玩家 UUID)` 取得只读快照，未参与时返回 null。`QUEUED` 阶段只提供请求 UUID，派发后改用实例 UUID。挑战管理的地图也会出现在活跃列表中，外部 `enter`、`destroy` 不能接管。调用 `leave` 会取消排队，运行中按[退场策略](assets.md)处理。详见[状态与清理](challenges.md)。

```java
var api = JavaPlugin.getPlugin(NeigeDungeonPlugin.class).dungeons();
var playerId = player.getUniqueId();
api.create("demo").whenComplete((dungeon, error) -> {
    if (error != null) {
        getLogger().log(Level.WARNING, "创建副本失败", error);
        return;
    }
    var online = Bukkit.getPlayer(playerId);
    if (online == null || !api.enter(online, dungeon.id())) {
        api.destroy(dungeon.id());
        return;
    }
    // 保存 dungeon.id()，同队玩家可用同一 ID 进入。结算时先 api.leave 再 api.destroy。
});
```

`active()` 只包含已被领取且允许进入的实例。`states()` 也列出尚在准备、待清理和预备实例。生命周期方法在主线程调用，完成通知由主线程发布。销毁结果等到 Paper 注销世界、关闭队列且目录清理完成才成功。遇到插件取消卸载、队列持续忙或清理失败时检查日志与 `/nd list`，处理后重试。关闭成功后释放业务侧对世界和实体的所有引用。

## 局内整数快照

1.2.0 起，在 Paper 主线程用 `DungeonService.numbers(UUID player)` 按成员 UUID 读取当前实例的 `numbers`。返回的 `Map<String, Integer>` 是调用时的只读副本。玩家断线但席位仍有效时也可查询。未进场、没有剧情关卡或本局已结束时返回空表。

```java
var numbers = api.numbers(playerId);
Integer floor = numbers.get("floor");
if (floor != null) getLogger().info("当前楼层 " + floor);
```

上例保留楼层值 0。缺失或被 `nd-unset` 移除的键返回 `null`。计数变化后重新查询，旧快照不会更新。

## 关卡扩展与结算

`api.providers()` 保留原有 `mob` 与 `action` 签名。另可通过 [`mob(owner, name, provider, dependency)`](authoring.md#注册提供者) 关联实体登记插件。选择 [`DungeonProviders.WaveMob`](authoring.md#按波次生成怪物) 获取波次和局内计数，或重写 [`Action.validate`](extensions.md#校验每处调用) 检查参数。`EncounterPlan.componentCalls()` 是只读调用列表，保留每处提供者键、怪物类型、参数和配置路径。动作的 `type()` 为 `null`，未给参数时 `argument()` 为空串。`requirements()` 仍按提供者去重。

`ChallengeRules.Compiler.prepare(actions, path)` 区分 `challenge.reward-actions` 与 `policy.revive-actions`，用于[定位非法局内动作](challenges.md#动作与奖励)。默认转交旧的 `prepare(actions)`。

`pers.neige.dungeon.runtime.challenge.ChallengeRules.Reward` 保留三参数 `give(player, launch, instance)`。调用四参数重载时，旧实现仍只收到前三项。实现 `Reward.WithProgress` 时改为实现四参数方法，旧调用方只给三个参数时会收到空战绩表。下面是包装已有 `ChallengeRules.Reward reward` 的示例，供实现 `ChallengeRules.Compiler.prepare` 的代码使用。

```java
ChallengeRules.Reward.WithProgress observed = (player, launch, instance, progress) -> {
    getLogger().fine(instance + " " + player.getUniqueId() + " " + progress.get("playerKills"));
    return reward.give(player, launch, instance, progress);
};
```

四参数调用传入只读[通关战绩](challenges.md#通关战绩) `progress`。`RESULT` 前一次冻结全队进度，每位领奖人有自己的 `playerKills`。内置 `NeigeRewards` 将这些字段注入个人奖励上下文。异步重载时 `ReloadCompiler` 在主线程绑定奖励，结算时转交对应成员的战绩。`policy.revive-actions` 仍使用三参数调用。请返回真实完成的 Future，勿阻塞主线程，勿在 `RESULT` 监听器中再调用一次奖励。

## 加载和回收边界

- 创建时后台独占新目录和区域文件。1.20.1 在后台取得会话锁和生成 uid.dat。26.3 在后台准备维度与 data 目录。主线程构造独立世界、注册并触发原生事件，每刻最多启动一次世界构造。关闭配置替换时使用原生 Paper 和 Spigot 配置初始化。
- 1.20.1 从内存复制 NBT，按首次使用的世界预热适用的纯地形段。每个实例重新分配调色板、位存储、光照和高度图。复杂区块走 Paper 原生转换。26.3 对每次读取创建独立的内存字节流，让 Moonrise 解码。两者均保留 Paper 的状态发布和事件。
- 指定的实体走刻范围内每块持有等级 31 的插件票。1.20.1 在主线程传播，26.3 在平台允许时后台传播。交付需要主线程确认地图全部可用、走刻范围达到实体走刻等级并逐块复核插件票。关闭世界自动保存并不会保持区块加载。持票能避免自然卸载，原版消失、死亡和其他插件清理仍会生效。
- 销毁等待本插件后台任务和区块队列，保留 Paper 的最终关闭屏障。26.3 只在插件主动回收临时维度且卸载事件通过后丢弃 SavedData。不要用于持久世界。崩溃、强停或无法确认注销时不扫描删除遗留目录。
- 功能依赖特定 Paper 构建的私有字段。禁止热卸载插件或使用第三方工具保存、重新打开和修改实例票据。关闭队列优化时保留原生主线程队列。任何开关组合都要求各世界配置独立。
