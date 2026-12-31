# 安装与第一局

先在空白测试服走完一局，再换成自己的地图。NeigeDungeon 1.1.0 支持 [Paper 1.20.1 #117 和 26.3 #277](compatibility-1201.md)，仅在单服内分配世界。

## 安装顺序

1. 停服并备份。安装 [MySQLSaferModified 1.2.7](https://github.com/Neige7/NeigeEngine/releases) 并配置数据库，安装 [NeigeItems 完整插件](https://github.com/Neige7/NeigeItems-Kotlin/releases) 和匹配游戏版本的 [NeigeEngine 服务端插件](https://github.com/Neige7/NeigeEngine/releases)。先确认三个前置均启用。每项只需一份。
2. 从 [Releases](https://github.com/Neige7/NeigeDungeon/releases) 下载对应的 `ServerPlugin-Paper`，放进后端 `plugins/`。不要把示例 ZIP 当作插件。启动后等待“模板预热完成”，执行 `/nd st`。
3. 初次在空数据目录中启动时，插件生成 [demo 地图](../server-plugin/src/main/resources/dungeons/demo.yml)、[基础挑战](../server-plugin/src/main/resources/encounters/demo.yml)和[点灯试炼](../server-plugin/src/main/resources/encounters/zenith.yml)。若已存在自建目录，请先比对同名文件再补齐示例。

## 两条最短路线

| 玩法 | 操作 | 预期结果 |
| --- | --- | --- |
| `/nd s demo` | 面向东，沿 X 正方向走到 (8, 65, 0) | 每位存活成员获得 5 点经验，随后回到原位置 |
| `/nd s zenith` | 踏上 (2, 65, 0) 的海晶灯，穿过门，到达 (8, 65, 0) 的金块 | 首次点灯打开铁门并激活检查点。绕过灯台不能通关 |

坐标按脚部方块判断。点灯时可反复输入 `/nd trigger hint`。两局都无需门票或外部存档。两人游玩时，由第一位玩家执行 `/nd team create`、`/nd team invite Alex`，Alex 执行 `/nd team accept Steve`，把名字换成实际队长名，再由队长开本。

玩家可仅用[命令](commands.md)。需要[队伍菜单](operations.md)时为玩家安装对应的 **NeigeEngine** Mod。经过 Velocity 的连接还应按引擎说明转发。NeigeDungeon 只装在后端。

首次体验后，用 `/nd list` 检查已结束的实例是否回收。公开服上线前，调整奖励、门票、冷却和准入，或移出不需要的玩法文件。保留其他玩法仍在引用的地图。接着可[安装回声石室](recipes.md)或[换成自己的地图](maps.md)。

## bStats

两版插件通过 NeigeItems 内置的 bStats 上报基础统计，项目 ID 为 `36357`。每个后端只注册一次。重载不会重复注册，停用时停止，统计初始化失败不影响副本功能。

统计包括服务器随机标识、在线人数、在线模式、服务端与插件版本、Java 和系统信息、处理器核心数。插件不添加自定义图表，不发送玩家姓名、玩家 UUID、聊天、地图、配置或挑战记录。要关闭，请在后端 `plugins/bStats/config.yml` 中将 `enabled` 改为 `false` 并重启。该开关由多个插件共用。
