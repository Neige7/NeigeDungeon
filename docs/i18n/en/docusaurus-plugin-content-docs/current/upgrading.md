# Installation, upgrades and rollback

See the [1.0.0 release note](../../migrations/1.0.0.md) and [version index](../../../../../server-plugin/src/main/resources/migrations/index.yml). The first public release requires no manual migration. Check the [supported build](compatibility-1201.md) and dependencies first.

## Rejoin actions and counters in 1.2.0

Upgrading from 1.1.0 requires [no manual migration](../../migrations/1.2.0.md). Enable [rejoin actions](operations.md#actions-on-rejoin) only where needed. Check initial entry, repeated returns and downed spectators with two players. Add-ons can read [counter snapshots](server-api.md#counter-snapshots) during the grace period. Restore encounters using `rejoin` and add-ons using the new API together when rolling back.

## Waves, actions and completion progress in 1.1.0

Upgrading from 1.0.3 requires [no manual migration](../../migrations/1.1.0.md). Existing mob, action and reward lambdas remain valid. Upgrade NeigeDungeon before enabling add-ons that require [`WaveMob`](authoring.md#spawn-mobs-with-wave-context) or [`Reward.WithProgress`](server-api.md#encounter-extensions-and-rewards). Omit `argument` for vanilla mobs and legacy providers.

- Check the log and [dedicated reserves](scale.md) at startup. A failed encounter loses its own `reserve-for` slots for that load. Shared slots and other valid reservations remain. A missing provider alone blocks affected runs.
- Check registrations with `/nd debug components` and run `/nd reload`. A rejected argument or changed registration detected before publication leaves the active rules in place. Check the [reported path](extensions.md#validate-each-call), fix the file and retry after registrations settle. If the editor reports only a file write, check backups and dependencies before reloading.
- If a [reward or revival action](challenges.md#rewards) reports `只可用于局内事件`, move the flagged call to an encounter event. Add-ons using a separate entity tracker can use [four-argument registration](authoring.md#provider-registration) and check cleanup when either plugin stops.
- Verify [completion progress](challenges.md#completion-progress) with two players, then check revival and a no-reward ending. Restore add-ons and configuration that use new arguments, APIs or progress fields together when rolling back. Audit rewards by instance ID to avoid duplicate payments.

## Shutdown cleanup in 1.0.3

Upgrading from 1.0.2 requires [no manual migration](../../migrations/1.0.3.md). On shutdown, the plugin closes projections and removes guide entities. It processes the instance's pending main-thread chunk tasks before unloading the world. If the queue cannot drain, it keeps the instance directory.

On an isolated server, install the [guide example](extensions.md) and run `/nd start guide`. Test shutdown while the player can see the guide. Check that the player returns, the display closes and the world unloads. If cleanup fails, preserve the run ID, instance directory and first relevant error. See [troubleshooting](troubleshooting.md).

## Dependency shutdown in 1.0.2

[No manual migration is required](../../migrations/1.0.2.md). NeigeDungeon tracks the instances that provide NeigeItems and NeigeEngine at startup. When either stops, NeigeDungeon shuts down, returns players and retires the dungeon worlds. A disable event from an older instance with the same name leaves current runs intact.

For a `provides` alias in `plugin.yml`, the log shows the provider's actual name. Verify that the provider supplies the required API and starts after its own dependencies. Check the startup order in the log, especially on Paper 1.20.1 #117. Restart the server after restoring the dependency.

## Encounter scripts in 1.0.1

[No manual migration is required](../../migrations/1.0.1.md). The full NeigeItems 1.22.3 plugin provides Nashorn 15.11.10. No separate installation is needed. After restarting, play an existing scripted encounter on a test server and check script effects, settlement and return.

## Replace a JAR

1. Pause new starts and let players finish or leave. Use `/nd list` to distinguish runs, queued requests and idle reserves. Finish returns and audit uncertain rewards by instance ID.
2. Stop Paper cleanly. Back up worlds, player data, `plugins/NeigeDungeon/`, related plugin configuration and databases. Retain original terrain, `revisions/` and matching JARs together.
3. Install one matching NeigeDungeon JAR. Extract examples separately and merge files deliberately. Check NeigeEngine's `gui/` directory independently if you customized layouts.
4. Restart and wait for templates. Check `/nd st`, `/nd pool <map>` and `/nd list`. Test entry, settlement, return, inventory and cleanup as a normal player. Check paid encounters before opening to everyone.

## Roll back

For a single encounter, load a historical draft in the [editor](studio.md), validate and publish again. For a plugin rollback or interrupted upgrade, stop the server and restore code, worlds, players, configuration and databases from the same backup. Never open terrain on another game version. Audit third-party rewards separately.

Use `/nd reload` for ordinary configuration changes. A failed reload keeps the current configuration. Successful reload preserves claimed runs and cancels queued requests. Avoid hot-unloading the plugin.
