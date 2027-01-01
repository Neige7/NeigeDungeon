# NeigeDungeon 1.2.0

**简体中文** · [English](README.en.md)

**NeigeDungeon 是免费开源的 Minecraft 副本插件，支持 Paper 1.20.1 和 26.3。** 每支队伍领取独立世界。一张地图可以配置多个难度，各局的怪物、机关、物品和进度相互独立。挑战结束后自动结算、返程和回收世界。

[下载插件和回声石室](https://github.com/Neige7/NeigeDungeon/releases) · [在线手册](https://neige7.github.io/NeigeDungeon/) · [中文手册](docs/README.md) · [项目 Skill](.agents/skills/neige-dungeon/SKILL.md) · [赞助致谢](#赞助致谢) · [GPLv3](LICENSE)

[![NeigeEngine 队伍界面，查看成员、玩法和门票](docs/images/party.png)](docs/operations.md)

## 从第一局开始

1.2.0 可通过 [`trigger: rejoin`](docs/operations.md#重连后执行个人动作) 在原局恢复推进时给返回的成员执行动作。附属用 [`DungeonService.numbers`](docs/server-api.md#局内整数快照) 读取楼层等计数。已有玩法[无需手动迁移](server-plugin/src/main/resources/migrations/1.2.0.md)。

1.1.0 为[波次怪物](docs/authoring.md)提供局号、轮次、整数快照和可选参数。[关卡动作](docs/extensions.md)可以逐处校验静态参数，[通关奖励](docs/challenges.md)可以读取本局和个人战绩。旧关卡和已有附属[无需手动迁移](server-plugin/src/main/resources/migrations/1.1.0.md)。

1.0.3 修复停用时的引导显示清理问题，在卸载世界前处理本副本的主线程区块任务。若队列无法排空，插件会保留实例目录。[无需手动迁移](server-plugin/src/main/resources/migrations/1.0.3.md)。关卡脚本继续使用 NeigeItems 1.22.3 完整插件提供的 Nashorn 15.11.10。

| Minecraft | 限定后端 | Java | 发行文件 |
| --- | --- | --- | --- |
| 1.20.1 | Paper #117 | 17 | `NeigeDungeon-MC1.20.1-ServerPlugin-Paper-v1.2.0.jar` |
| 26.3 | Paper #277（1f0289c） | 25 | `NeigeDungeon-MC26.3-ServerPlugin-Paper-v1.2.0.jar` |

1. 先配置 [MySQLSaferModified](https://github.com/Neige7/NeigeEngine/releases) 的数据库，安装 [NeigeItems 完整插件](https://github.com/Neige7/NeigeItems-Kotlin/releases)和同版 [NeigeEngine 服务端插件](https://github.com/Neige7/NeigeEngine/releases)。后两者都是必装前置。
2. 将上表对应的一个 JAR 放入后端 `plugins/`。启动并等待模板预热完成。插件依赖特定 Paper 构建，不支持 Folia。
3. 执行 `/nd start demo`，向东走八格，到 (8, 65, 0) 领取 5 点经验并返回。再试 `/nd s zenith`，先点亮海晶灯、穿过铁门，最后到达金块。两个玩法都不需要外部存档。
4. 双人游玩时由队长执行 `/nd team create` 和 `/nd team invite 玩家名`，队友执行 `/nd team accept 队长名`。队长开本。`/nd` 列出可用命令。

**玩家可以直接用原版客户端。** `/nd menu` 和世界投影使用 NeigeEngine 的客户端 Mod，通过 Velocity 连接时按引擎说明配置代理。NeigeDungeon 只需安装在 Paper 后端。自定义怪物按需使用 [NeigeMobs](https://github.com/Neige7/NeigeMobs/releases)，外部占位符按需安装 PlaceholderAPI。

## 回声石室

从同一发行版下载匹配的 `EchoChamber` ZIP，备份后合并到 `plugins/`。每人带两张普通纸和至少 6 点饥饿值，执行 `/nd start echo`。击败守卫，给磁石充能两次，打开宝箱，消灭执斧者，再从东门离开。试试 `/nd start watch difficulty=hard rounds=2`，在同一张 64 区块的地图上守住祭坛。

[地图和玩法安装表](docs/recipes.md)还提供双箱宝库、封印石墙和引路人等示例。两版地形分开提供。**公开服请先调整示例奖励、门票和冷却。**

| 主题 | 手册 |
| --- | --- |
| 开始使用 | [安装与第一局](docs/getting-started.md) · [版本和安装包](docs/compatibility-1201.md) · [配置实例与地图](docs/recipes.md) · [全局配置](docs/config.md) · [命令与权限](docs/commands.md) |
| 地图与组队 | [地图模板](docs/maps.md) · [组队挑战](docs/challenges.md) · [菜单、排队与返程](docs/operations.md) · [预备池和区块名单](docs/scale.md) |
| 关卡设计 | [回声石室](docs/encounters.md) · [参数与脚本](docs/flow.md) · [战斗与机关](docs/combat.md) · [门票、物品与检查点](docs/assets.md) · [公开组队、引导与扩展](docs/extensions.md) |
| 制作与接入 | [导入与游戏内编辑](docs/studio.md) · [怪物、变量与事件](docs/authoring.md) · [服务端 API](docs/server-api.md) |
| 维护 | [升级与回退](docs/upgrading.md) · [排查问题](docs/troubleshooting.md) · [源码与构建](docs/source-guide.md) |

## 配置与帮助

用支持 Skill 的 Agent 打开完整仓库并加载 [`$neige-dungeon`](.agents/skills/neige-dungeon/SKILL.md)。说明游戏版本、队伍人数和预期玩法。例如可以这样提问。

> $neige-dungeon 我用 Paper 1.20.1 #117。请基于点灯试炼做双人困难版，要求两人同时站上祭坛才能开门。给出文件位置、完整 YAML、重载方法和单人无法开门的验证步骤。

欢迎在 [Issues](https://github.com/Neige7/NeigeDungeon/issues) 附上版本、复现步骤和脱敏后的报错。作者 Neige，交流群 **1136761585**。

后端通过 NeigeItems 内置的 [bStats](docs/getting-started.md#bstats) 上报基础统计，项目 ID `36357`。如需关闭，在 `plugins/bStats/config.yml` 设置 `enabled: false` 并重启。该开关由多个插件共用。

## 赞助致谢

感谢以下朋友的慷慨捐赠！每笔捐赠同时支持 NeigeEngine、NeigeMobs、NeigeDungeon 和 [NeigeAttribute](https://github.com/Neige7/NeigeAttribute) 的开发与维护。

| 赞助者 | 赞助金额 |
| --- | ---: |
| ki | 2200 元 |
| 11 | 500 元 |
| fake | 426 元 |
| 今夕 | 100 元 |
| 扎啤奶蛙 | 100 元 |
| 云 | 100 元 |
| 午夜 | 100 元 |
| 枕头 | 100 元 |
| 绝世嘉豪 | 100 元 |

也感谢提供使用反馈、复现步骤和配置示例的朋友。如果 NeigeEngine、NeigeMobs、NeigeDungeon 或 NeigeAttribute 对你有帮助，欢迎[在爱发电支持 Neige](https://ifdian.net/a/Neige)。

## 构建与发布

使用 JDK 25 和 Python 3，执行 `python3 .github/scripts/prepare-platforms.py`，再用项目 Wrapper 执行 `bash gradlew buildBoth`。Windows 使用 `python` 和 `gradlew.bat buildBoth`。详见[源码与构建](docs/source-guide.md)。

- [Release](.github/workflows/release.yml) 在推送到 `main` 时编译、测试并发布两份插件和两份地图包。只改两份 README、`docs/` 或 `.agents/skills/` 时跳过发版。首次使用版本号标签，同版本其他提交使用 `1.2.0-build.<短提交号>` 预发布，已发布的同一提交不会覆盖原附件。
- [Pages](.github/workflows/pages.yml) 独立检查 Skill 和双语文档，构建后更新 `gh-pages`。首次使用请在 [Pages 设置](docs/README.md#github-pages)选择分支根目录。两个工作流均支持从 `main` 手动触发。

## 许可

采用 [GNU 通用公共许可证第 3 版](LICENSE)（`GPL-3.0-only`）。第三方组件保留各自的许可与版权声明。
