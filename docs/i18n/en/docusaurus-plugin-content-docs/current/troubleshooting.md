# Troubleshooting

Record the exact Paper build, Java, dependency versions, encounter ID, map ID and `/nd status` result. Check `/nd list` and the first exception after the operation. A queue ID changes when a world is claimed.

| Symptom | Start here |
| --- | --- |
| Plugin disabled | Check the [build matrix](compatibility-1201.md), duplicate JARs, database and the first NeigeItems or NeigeEngine startup error |
| A map exists but players cannot start | `create` takes a map ID and `start` takes an encounter ID. Check `template`, `challenge`, size, permissions and external mob definitions |
| Missing terrain | Check region names, chunk coordinates and the two outer rings. Echo Chamber needs 144 FULL chunks across X/Z 10–21 |
| Reload rejected | Fix the first reported file and field. Check duplicate IDs and references in both action branches. Load dependencies first. Current rules remain in effect |
| Party screen unavailable | Check NeigeEngine client and server versions, forwarding, `neigedungeon-party` registration and permissions. Use `/nd team help` and `/nd start` meanwhile |
| Ticket rejected | Check `NeigeDungeon/item-conditions/`, `rule`, item origin and data. Use ordinary storage slots. All members must qualify |
| `ENTRY_FAILED` | Check spawn safety, mode changes, cancelled teleports and redirected destinations. Verify pending refunds after everyone leaves |
| `CONTENT_ERROR` | Inspect the first failed event, positions, mob IDs, wall clearance and action budget. Keep teammates clear of placement targets |
| `DISCONNECTED` or return pending | Check identity, seat expiry and origin world. Free inventory space and use `/nd recover` outside the run. Check teleport listeners if blocked again |
| `UNCONFIRMED` | Audit actual grants by player and instance UUID. Do not replay the action list blindly |
| World still present | Separate reserves from closing runs. Check players, unload vetoes, background jobs and chunk queues. Never delete by world name prefix |
| Shutdown left an instance directory | Preserve the run ID, directory and first relevant error. Check guide cleanup, player return and pending chunk tasks separately. Avoid forced unloads. See [shutdown cleanup](upgrading.md) |

For an issue report include minimal reproduction steps, expected behavior and a sanitized error and configuration excerpt.
