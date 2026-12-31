---
name: neige-dungeon
description: Configure and troubleshoot NeigeDungeon on Paper 1.20.1 or 26.3. Use for 副本地图、关卡、组队、门票、战斗、结算、编辑发布 and NeigeDungeon API integrations.
---

# NeigeDungeon 1.2.0

根据用户语言回答。Use the matching [中文手册](../../../docs/README.md) or [English manual](../../../docs/README.en.md). Start with the installed Paper build and the desired player journey. If a map or encounter already exists, use its actual IDs, coordinates and rules.

- Paper 1.20.1 #117 / Java 17 or Paper 26.3 #277 / Java 25. Require NeigeItems and NeigeEngine on Paper. For menus check the engine mod. Vanilla users can use commands.
- 1.2.0 用 [`trigger: rejoin`](references/encounters.md) 补发个人动作，每次处理请写 `once: false`。Use [counter snapshots](references/publication.md) on the Paper main thread. Existing encounters require no manual migration.
- 1.1.0 核对 `WaveMob` 和实体登记插件，逐处检查 `nd-component`，只在局内事件调用局内操作。See [wave and reward examples](references/encounters.md) and [provider lifetime checks](references/publication.md). Existing add-ons may still use two-argument `Mob` and three-argument `Reward`.
- 1.0.3 停用时关闭引导投影、移除实体，并在卸载前处理本副本的主线程区块任务。Check player return and guide cleanup on an isolated server. If the queue cannot drain, preserve the instance directory and the first relevant error. See [shutdown checks](references/publication.md).
- 1.0.2 按启动时解析的插件实例处理必需依赖停用，包含 `provides` 别名。Check the provider's actual name and startup order. See [dependency shutdown](../../../docs/i18n/en/docusaurus-plugin-content-docs/current/upgrading.md) before testing on an isolated server.
- 1.0.1 的关卡脚本沿用 NeigeItems 公开接口。[升级](../../../docs/upgrading.md)后用 NeigeItems 1.22.3 完整插件核对入场条件、脚本效果和结算，无需另装 Nashorn。
- 地图 ID 对应 `dungeons/`。玩法 ID 对应 `encounters/`。`template` connects them. Keep `challenge`, `policy` and events together. `/nd start` takes an encounter. `/nd create` takes a map.
- Prefer a working example with the smallest necessary change. Give exact destination paths, any dependent definitions, reload order, a positive check and one rejection or recovery check. Distinguish a complete file from a merge fragment. Preserve unrelated settings.
- 优先使用已有动作、条件、物品规则和命名组。Use NeigeItems conditions for admission and NeigeItems Actions for behavior. Treat user-controlled text as data. Prefer built-in counters and timelines over polling scripts. Never grant temporary operator rights.

## 按任务查阅 / Choose a reference

| 任务 / Task | Reference |
| --- | --- |
| 安装、地图、示例、预备池 / Installation, map bounds and reserves | [Maps](references/maps.md) |
| 配置、组队、门票、回收 / Configuration, parties, items and recovery | [Operations](references/operations.md) |
| 关卡、战斗、脚本与引导 / Encounters, combat, actions and guides | [Encounters](references/encounters.md) |
| 制作、发布、接入与排障 / Editing, publishing, integration and diagnosis | [Publication](references/publication.md) |

静态检查可在仓库根目录运行 `python -B .agents/skills/neige-dungeon/scripts/check_sources.py`. It checks the manual, source references and example coverage. It does not run Paper or prove gameplay. Report what was actually verified.
