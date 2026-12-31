# 源码与构建

准备 JDK 25、Python 3 和 Git。将 `JAVA_HOME` 指向 JDK 25，在仓库根目录执行。Windows 使用 `gradlew.bat buildBoth`。

```bash
python3 .github/scripts/prepare-platforms.py
bash gradlew buildBoth
```

脚本从 Paper、Mojang 和插件发行站下载编译依赖并核对 SHA-256。Paperclip 只执行补丁步骤，不启动游戏。默认编译库放在 `platforms/`。可用 `-Pplatform_root=路径` 指定具有相同结构的目录。NeigeItems API 1.22.3 与 Colonel Common 1.0.13 由 Gradle 解析。脚本准备 NeigeEngine 1.10.0、NeigeMobs 1.3.0 和 PlaceholderAPI 2.11.6。运行服务器仍需安装完整的前置插件。

两版的入场条件和关卡脚本都通过 NeigeItems 的公开挂钩取得引擎。NeigeItems 1.22.3 完整插件内置改版 Nashorn 15.11.10，无需单独安装或打包 Nashorn。

| 目录 | 内容 |
| --- | --- |
| `common/` | Java 17 区块边界、区域文件读取和单元测试 |
| `server-plugin/src/main/` | 两版共享的入口、命令、关卡、运行逻辑、对外接口和资源 |
| `server-1201/src/main/` | Paper 1.20.1 适配，目标 Java 17 |
| `server-plugin/src/modern/` | Paper 26.3 适配，目标 Java 25 |
| `examples/` | 玩法、联动配置和分版本地形 |

`build1201` 构建 1.20.1，`buildAll` 构建 26.3，`buildBoth` 包含两者。模块产物分别为 `server-1201/build/libs/NeigeDungeon-paper-1.20.1-1.2.0.jar` 和 `server-plugin/build/libs/NeigeDungeon-paper-26.3-1.2.0.jar`。两个 JAR 内含 Colonel Common 和 multiple-string-searcher。使用 [package.sh](../.github/scripts/package.sh) 生成发行文件，命名见[安装包对照](compatibility-1201.md)。

## 文档站

进入 `docs/`，使用 Node.js 22 或更新版本执行 `npm ci` 和 `npm run build`。`npm start` 预览中文，`npm start -- --locale en` 预览英文。构建过程从源码提取 YAML，站内有两种语言的独立搜索索引。
