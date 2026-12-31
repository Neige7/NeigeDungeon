# Installation and your first run

Start on a test server. NeigeDungeon 1.0.3 creates private worlds on one [supported Paper build](compatibility-1201.md).

## Install in order

1. Stop Paper and back up the server. Install [MySQLSaferModified 1.2.7](https://github.com/Neige7/NeigeEngine/releases) and configure the database. Install the [full NeigeItems plugin](https://github.com/Neige7/NeigeItems-Kotlin/releases) and the matching [NeigeEngine server plugin](https://github.com/Neige7/NeigeEngine/releases). Confirm all three start successfully. Keep one copy of each.
2. Place the matching `ServerPlugin-Paper` JAR from [Releases](https://github.com/Neige7/NeigeDungeon/releases) in the backend's `plugins/` directory. The ZIP contains optional examples. Start Paper, wait for `模板预热完成` (templates ready) and run `/nd st`.
3. A fresh data folder receives the [demo map](../../../../../server-plugin/src/main/resources/dungeons/demo.yml), [basic challenge](../../../../../server-plugin/src/main/resources/encounters/demo.yml) and [Beacon Trial](../../../../../server-plugin/src/main/resources/encounters/zenith.yml). If you already have custom directories, compare names and copy only missing examples.

## Two short routes

| Command | What to do | Expected result |
| --- | --- | --- |
| `/nd s demo` | Walk east along positive X to (8, 65, 0) | Each living member receives five XP points and returns to their original position |
| `/nd s zenith` | Step on the sea lantern at (2, 65, 0), pass the gate and reach the gold block at (8, 65, 0) | The lantern opens the iron gate and activates a checkpoint. Skipping the lantern prevents completion |

Coordinates refer to the block at your feet. In Beacon Trial use `/nd trigger hint` whenever you need a hint. Both runs work without a ticket or an external save. For two players, Steve runs `/nd team create` and `/nd team invite Alex`. Alex runs `/nd team accept Steve`. Steve then starts the challenge.

Vanilla players can use [commands](commands.md). The [party screen](operations.md) needs the matching **NeigeEngine** client mod. Follow the engine's forwarding instructions for Velocity. Install NeigeDungeon only on the backend.

Check `/nd list` after returning. Before opening the server to players, adjust entry rules, rewards, cooldowns and tickets or remove unwanted encounter files. Keep maps referenced by other encounters. Next, [install Echo Chamber](recipes.md) or [import your own terrain](maps.md).

## bStats

Both builds use bStats from NeigeItems, project ID `36357`. It registers once per backend, survives reloads without duplicate registrations and stops on disable. Metrics failure does not prevent runs.

Basic metrics include a random server ID, online count, online mode, server and plugin versions, Java, operating system and core count. NeigeDungeon adds no custom charts and sends no player names, player UUIDs, chat, maps, configuration or challenge records. To opt out, set `enabled` to `false` in `plugins/bStats/config.yml` and restart. Several plugins share this switch.
