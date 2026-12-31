# NeigeDungeon 1.1.0 manual

[简体中文](README.md) · **English** · [Online manual](https://neige7.github.io/NeigeDungeon/en/) · [Project home](../README.en.md) · [Sponsors](../README.en.md#sponsors)

Try `/nd s demo` to verify entry and return, then play `/nd s zenith`. For custom saves, start with terrain. For encounter design, follow Echo Chamber. Back up and merge by file.

| Topic | Guides |
| --- | --- |
| Getting started | [Installation](i18n/en/docusaurus-plugin-content-docs/current/getting-started.md) · [Supported builds](i18n/en/docusaurus-plugin-content-docs/current/compatibility-1201.md) · [Maps and examples](i18n/en/docusaurus-plugin-content-docs/current/recipes.md) · [Configuration](i18n/en/docusaurus-plugin-content-docs/current/config.md) · [Commands and permissions](i18n/en/docusaurus-plugin-content-docs/current/commands.md) |
| Maps and parties | [Terrain](i18n/en/docusaurus-plugin-content-docs/current/maps.md) · [Challenges](i18n/en/docusaurus-plugin-content-docs/current/challenges.md) · [Queues and recovery](i18n/en/docusaurus-plugin-content-docs/current/operations.md) · [Reserves and chunk lists](i18n/en/docusaurus-plugin-content-docs/current/scale.md) |
| Encounter design | [Echo Chamber](i18n/en/docusaurus-plugin-content-docs/current/encounters.md) · [Parameters and scripts](i18n/en/docusaurus-plugin-content-docs/current/flow.md) · [Combat and devices](i18n/en/docusaurus-plugin-content-docs/current/combat.md) · [Items and checkpoints](i18n/en/docusaurus-plugin-content-docs/current/assets.md) · [Recruitment and displays](i18n/en/docusaurus-plugin-content-docs/current/extensions.md) |
| Editor and API | [Import and editing](i18n/en/docusaurus-plugin-content-docs/current/studio.md) · [Providers and events](i18n/en/docusaurus-plugin-content-docs/current/authoring.md) · [Server API](i18n/en/docusaurus-plugin-content-docs/current/server-api.md) |
| Maintenance | [Upgrading](i18n/en/docusaurus-plugin-content-docs/current/upgrading.md) · [Troubleshooting](i18n/en/docusaurus-plugin-content-docs/current/troubleshooting.md) · [Source and build](i18n/en/docusaurus-plugin-content-docs/current/source-guide.md) |

[1.1.0 upgrade notes](i18n/en/migrations/1.1.0.md) · [Project Skill](../.agents/skills/neige-dungeon/SKILL.md)

## Local preview

Use Node.js 22 or later and run `npm ci` in this directory. Use `npm start` for Chinese, `npm start -- --locale en` for English and `npm run build` for both. English sources live in `i18n/en/docusaurus-plugin-content-docs/current/`. The site extracts examples from the plugin resources and `examples/` with their original comments and messages intact.

## GitHub Pages

Push `main` and the independent `gh-pages` branch to your repository. Under Settings → Pages choose Deploy from a branch, `gh-pages`, `/(root)`. Allow Actions to update the branch. Run the [Pages workflow](../.github/workflows/pages.yml) from `main` or push an update. The deployment uses the repository owner and name for the site URL.
