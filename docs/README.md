# NeigeDungeon 1.0.2 使用手册

**简体中文** · [English](README.en.md) · [在线阅读](https://neige7.github.io/NeigeDungeon/) · [项目首页](../README.md) · [赞助致谢](../README.md#赞助致谢)

新服先运行 `/nd s demo` 验证进出，再试 `/nd s zenith`。使用自定义存档先看地图模板，设计玩法从回声石室开始。修改前备份同名配置，按文件合并。

| 主题 | 手册 |
| --- | --- |
| 开始使用 | [安装与第一局](getting-started.md) · [版本和安装包](compatibility-1201.md) · [配置实例与地图](recipes.md) · [全局配置](config.md) · [命令与权限](commands.md) |
| 地图与组队 | [地图模板](maps.md) · [组队挑战](challenges.md) · [菜单、排队与返程](operations.md) · [预备池和区块名单](scale.md) |
| 关卡设计 | [回声石室](encounters.md) · [参数与脚本](flow.md) · [战斗与机关](combat.md) · [门票、物品与检查点](assets.md) · [公开组队、引导与扩展](extensions.md) |
| 制作与接入 | [导入与游戏内编辑](studio.md) · [怪物、变量与事件](authoring.md) · [服务端 API](server-api.md) |
| 维护 | [升级与回退](upgrading.md) · [排查问题](troubleshooting.md) · [源码与构建](source-guide.md) |

[1.0.2 升级说明](../server-plugin/src/main/resources/migrations/1.0.2.md) · [项目 Skill](../.agents/skills/neige-dungeon/SKILL.md)

## 本地阅读

使用 Node.js 22 或更新版本，在本目录执行 `npm ci`。`npm start` 预览中文，`npm start -- --locale en` 预览英文。`npm run build` 同时构建两种语言。英文正文位于 `i18n/en/docusaurus-plugin-content-docs/current/`。站点中的示例原文从项目资源及 `examples/` 提取，保留原始注释和消息。

## GitHub Pages

将 `main` 和独立的 `gh-pages` 分支推送到自己的仓库。在 Settings → Pages 选择 Deploy from a branch、`gh-pages`、`/(root)`。确认仓库允许 Actions 更新该分支。从 `main` 手动运行 [Pages 工作流](../.github/workflows/pages.yml)或推送更新。站点地址按仓库所有者和仓库名生成。
