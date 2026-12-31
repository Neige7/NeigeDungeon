# 版本和安装包

| 游戏版本 | 服务端与 Java | 插件 | 可选地图 |
| --- | --- | --- | --- |
| 1.20.1 | Paper #117，Java 17 | `NeigeDungeon-MC1.20.1-ServerPlugin-Paper-v1.2.0.jar` | `NeigeDungeon-MC1.20.1-EchoChamber-v1.2.0.zip` |
| 26.3 | Paper #277（1f0289c），Java 25 | `NeigeDungeon-MC26.3-ServerPlugin-Paper-v1.2.0.jar` | `NeigeDungeon-MC26.3-EchoChamber-v1.2.0.zip` |

[下载发行包](https://github.com/Neige7/NeigeDungeon/releases)后按[安装顺序](getting-started.md)启用。两个构件分别调用 Paper 私有接口，启动时检查构建号。其他构建、Spigot 和 Folia 均不支持。不要通过更名或编辑插件描述跳过检查。

| 需求 | 需要什么 |
| --- | --- |
| 所有玩法及地图 API | 后端安装 NeigeItems 和 NeigeEngine。引擎需要已连通数据库的 MySQLSaferModified。停用任一硬依赖会关闭 NeigeDungeon |
| 组队菜单、世界投影 | 玩家安装同版 NeigeEngine Mod。1.20.1 使用 Forge，26.3 使用 NeoForge。原版客户端使用命令和文字实体 |
| 自定义怪物 | 安装同版 [NeigeMobs](https://github.com/Neige7/NeigeMobs/releases)，先注册波次引用的定义。普通怪物无需安装 |
| 外部占位符 | 按需安装兼容该版 Paper 的 PlaceholderAPI。仅使用内置变量时无需安装 |

两版共享玩法 YAML，地形必须分别在目标版本生成。`.mca` 保留方块与方块实体，不能用高版本存档覆盖低版本。切换版本前先[完整备份](upgrading.md)。
