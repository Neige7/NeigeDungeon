# NeigeDungeon 1.2.0

[简体中文](README.md) · **English**

**NeigeDungeon is a free, open-source Minecraft dungeon plugin for Paper 1.20.1 and 26.3.** Each party receives a private world. Reuse one map for multiple difficulties while keeping mobs, devices, items and progress separate. The plugin handles settlement, return and world cleanup.

[Download the plugin and Echo Chamber](https://github.com/Neige7/NeigeDungeon/releases) · [Online manual](https://neige7.github.io/NeigeDungeon/en/) · [English manual](docs/README.en.md) · [Project Skill](.agents/skills/neige-dungeon/SKILL.md) · [Sponsors](#sponsors) · [GPLv3](LICENSE)

[![NeigeEngine party screen showing players, encounters and tickets](docs/images/party.png)](docs/i18n/en/docusaurus-plugin-content-docs/current/operations.md)

## First run

Version 1.2.0 adds [`trigger: rejoin`](docs/i18n/en/docusaurus-plugin-content-docs/current/operations.md#actions-on-rejoin) for returning members when the story resumes. Add-ons can read counters such as the current floor with [`DungeonService.numbers`](docs/i18n/en/docusaurus-plugin-content-docs/current/server-api.md#counter-snapshots). Existing encounters require [no manual migration](docs/i18n/en/migrations/1.2.0.md).

Version 1.1.0 gives [wave providers](docs/i18n/en/docusaurus-plugin-content-docs/current/authoring.md) the run ID, round, counters and an optional argument. [Custom actions](docs/i18n/en/docusaurus-plugin-content-docs/current/extensions.md) can validate each call. [Completion rewards](docs/i18n/en/docusaurus-plugin-content-docs/current/challenges.md) can use run totals and individual credit. Existing encounters and add-ons require [no manual migration](docs/i18n/en/migrations/1.1.0.md).

Version 1.0.3 fixes guide cleanup on shutdown and processes each instance's pending main-thread chunk tasks before unloading its world. If the queue cannot drain, the plugin keeps the instance directory. [No manual migration is required](docs/i18n/en/migrations/1.0.3.md). Encounter scripts still use Nashorn 15.11.10 from the full NeigeItems 1.22.3 plugin.

| Minecraft | Required backend | Java | Release file |
| --- | --- | --- | --- |
| 1.20.1 | Paper #117 | 17 | `NeigeDungeon-MC1.20.1-ServerPlugin-Paper-v1.2.0.jar` |
| 26.3 | Paper #277 (1f0289c) | 25 | `NeigeDungeon-MC26.3-ServerPlugin-Paper-v1.2.0.jar` |

1. Configure the [MySQLSaferModified](https://github.com/Neige7/NeigeEngine/releases) database. Install the [full NeigeItems plugin](https://github.com/Neige7/NeigeItems-Kotlin/releases) and matching [NeigeEngine server plugin](https://github.com/Neige7/NeigeEngine/releases). Both are required.
2. Place one matching JAR in the backend's `plugins/` directory. Start Paper and wait for template loading. The plugin depends on the exact builds above. Folia is unsupported.
3. Run `/nd start demo`, walk eight blocks east to (8, 65, 0) and return with five XP points. Next try `/nd s zenith`. Light the sea lantern, pass through the iron gate and step onto the gold block. Both work without an external map.
4. For two players, the leader runs `/nd team create` and `/nd team invite <player>`. The other player runs `/nd team accept <leader>`. The leader starts the challenge. Type `/nd` for available commands.

**Vanilla clients can play using commands.** Install the NeigeEngine client mod for `/nd menu` and world projections. Follow the engine's proxy instructions for Velocity. NeigeDungeon runs only on Paper. Add [NeigeMobs](https://github.com/Neige7/NeigeMobs/releases) for custom mobs and PlaceholderAPI for external placeholders as needed.

## Echo Chamber

Download the matching `EchoChamber` ZIP from the same release. Back up before merging into `plugins/`. Each player needs two sheets of plain paper and at least six food points. Run `/nd start echo`, clear the guards, charge the lodestone twice, open the chest, defeat the axe wielder and leave through the east gate. Try `/nd start watch difficulty=hard rounds=2` to defend the altar on the same 64-chunk map.

The [example catalog](docs/i18n/en/docusaurus-plugin-content-docs/current/recipes.md) includes the double chest vault, sealed wall and quest guide. Use terrain for the exact Minecraft version. **Review sample rewards, ticket prices and cooldowns before opening your server.**

| Topic | Guides |
| --- | --- |
| Getting started | [Installation](docs/i18n/en/docusaurus-plugin-content-docs/current/getting-started.md) · [Supported builds](docs/i18n/en/docusaurus-plugin-content-docs/current/compatibility-1201.md) · [Maps and examples](docs/i18n/en/docusaurus-plugin-content-docs/current/recipes.md) · [Configuration](docs/i18n/en/docusaurus-plugin-content-docs/current/config.md) · [Commands and permissions](docs/i18n/en/docusaurus-plugin-content-docs/current/commands.md) |
| Maps and parties | [Terrain](docs/i18n/en/docusaurus-plugin-content-docs/current/maps.md) · [Challenges](docs/i18n/en/docusaurus-plugin-content-docs/current/challenges.md) · [Queues and recovery](docs/i18n/en/docusaurus-plugin-content-docs/current/operations.md) · [Reserves and chunk lists](docs/i18n/en/docusaurus-plugin-content-docs/current/scale.md) |
| Encounter design | [Echo Chamber](docs/i18n/en/docusaurus-plugin-content-docs/current/encounters.md) · [Parameters and scripts](docs/i18n/en/docusaurus-plugin-content-docs/current/flow.md) · [Combat and devices](docs/i18n/en/docusaurus-plugin-content-docs/current/combat.md) · [Items and checkpoints](docs/i18n/en/docusaurus-plugin-content-docs/current/assets.md) · [Recruitment and displays](docs/i18n/en/docusaurus-plugin-content-docs/current/extensions.md) |
| Editor and API | [Import and editing](docs/i18n/en/docusaurus-plugin-content-docs/current/studio.md) · [Providers and events](docs/i18n/en/docusaurus-plugin-content-docs/current/authoring.md) · [Server API](docs/i18n/en/docusaurus-plugin-content-docs/current/server-api.md) |
| Maintenance | [Upgrading](docs/i18n/en/docusaurus-plugin-content-docs/current/upgrading.md) · [Troubleshooting](docs/i18n/en/docusaurus-plugin-content-docs/current/troubleshooting.md) · [Source and build](docs/i18n/en/docusaurus-plugin-content-docs/current/source-guide.md) |

## Configuration and help

Open the full repository in an agent that supports Skills and load [`$neige-dungeon`](.agents/skills/neige-dungeon/SKILL.md). Specify the game version, party size and desired behavior.

> $neige-dungeon On Paper 1.20.1 #117, create a two-player Beacon Trial variant. Require both players on the altar to open the gate. Include file paths, YAML, reload instructions and a check that one player cannot open it.

Report [issues](https://github.com/Neige7/NeigeDungeon/issues) with versions, reproduction steps and sanitized errors. Author Neige · QQ group **1136761585**.

The backend uses [bStats](docs/i18n/en/docusaurus-plugin-content-docs/current/getting-started.md#bstats) from NeigeItems, project ID `36357`. To opt out, set `enabled: false` in `plugins/bStats/config.yml` and restart. Several plugins share this switch.

## Sponsors

Thank you to our sponsors! Each donation helps us develop and maintain NeigeEngine, NeigeMobs, NeigeDungeon and [NeigeAttribute](https://github.com/Neige7/NeigeAttribute).

| Sponsor | Contribution |
| --- | ---: |
| ki | CNY 2200 |
| 11 | CNY 500 |
| fake | CNY 426 |
| 今夕 | CNY 100 |
| 扎啤奶蛙 | CNY 100 |
| 云 | CNY 100 |
| 午夜 | CNY 100 |
| 枕头 | CNY 100 |
| 绝世嘉豪 | CNY 100 |

Thanks also to everyone who shares feedback, reproduction steps and configuration examples. If you find NeigeEngine, NeigeMobs, NeigeDungeon or NeigeAttribute useful, you can [support Neige on Afdian](https://ifdian.net/a/Neige).

## Build and release

Use JDK 25 and Python 3. Run `python3 .github/scripts/prepare-platforms.py`, then `bash gradlew buildBoth` with the included wrapper. On Windows use `python` and `gradlew.bat buildBoth`. See the [source guide](docs/i18n/en/docusaurus-plugin-content-docs/current/source-guide.md).

- [Release](.github/workflows/release.yml) tests and publishes two plugins and two map packs on pushes to `main`. Changes limited to the root READMEs, `docs/` or `.agents/skills/` skip release. The first tag uses the version. Further commits with the same version use `1.2.0-build.<short SHA>` prereleases. Rerunning a published commit leaves its assets intact.
- [Pages](.github/workflows/pages.yml) verifies the Skill and builds both languages independently. Select the root of `gh-pages` in [Pages settings](docs/README.en.md#github-pages). Both workflows can also be run manually from `main`.

## License

[GNU General Public License version 3](LICENSE) (`GPL-3.0-only`). Third-party components retain their own licenses and copyright notices.
