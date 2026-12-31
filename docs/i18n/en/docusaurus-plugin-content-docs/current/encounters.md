# Build an encounter

## Play Echo Chamber

Install the [map and YAML](recipes.md), select at least normal difficulty and allow creature spawns. Bring equipment and food. Each player needs two sheets of plain paper and at least six food points. Run `/nd start echo` solo or as leader. The [map](../../../../../examples/echo/dungeons/ruins.yml) is called `ruins`. The [playable encounter](../../../../../examples/echo/encounters/echo.yml) is called `echo`.

| Position | Action and result |
| --- | --- |
| Hall (204, 66, 204) | Gather everyone to close the gates and spawn three guards with 20 health each |
| East gate X=222 | Defeat the three registered guards. The gate opens and two devices appear |
| Lodestone (227, 66, 207) | Right-click with main hand, wait ten ticks for rearming, then click again |
| Chest (227, 66, 209) | Leave a free inventory slot. The first valid claimant gets two emeralds and the party gains a mark |
| Second room (235, 66, 207) | The 80-health boss appears 20 ticks later. Defeating it opens the seal at X=254 |
| Exit (259, 66, 207) | Any living member can finish after both charges, the mark and boss kill. Each living member gets 12 XP before return |

The chest pays immediately. The sample has no daily limit. Adjust rewards, access and cooldowns before opening it to the public.

## Configuration

Copy the encounter as `hard.yml` and adjust health or `policy.ticket.amount` for another difficulty. Both reference the same map but receive independent worlds, counters and member lists. File IDs are 1–48 lowercase letters, digits, underscores or hyphens, starting with a letter or digit.

| Key | Meaning |
| --- | --- |
| `template`, `challenge`, `policy` | Map ID, [required challenge](challenges.md) and optional [entry and recovery rules](operations.md) |
| `regions` | Two inclusive corners in either order, using absolute block coordinates at the player's feet |
| `doors` | A region of the same name, up to 256 blocks. Use an opaque, solid, gravity-free material to fill empty space or [open an existing wall](combat.md) |
| `waves` | Vanilla Monster `type`, display `name`, `health` from 1 to 1024 and 1–64 distinct `positions` inside ticking coverage. Leave space for the actual body |
| `numbers`, `lists` | Declared integer and string-list state, initialized separately for each instance |
| `interactions` | `type`, `at`, `actions` and optional `condition`. Use `switch` for a lodestone or `chest` with `loot` and a stack-sized `amount` |
| `events` | `trigger`, `actions`, optional `condition` and `once`. By default the first successful match consumes the event |
| `timelines` | Positive relative tick keys with actions and optional conditions. See [cycles](flow.md) |
| `finish-condition` | Required for scripted encounters. Normal exits also require a living member and no unresolved waves. Check the boss explicitly to prevent early completion |

## Order and actions

Use `trigger`. The opening `start` runs as the leader. `enter hall` and `exit hall` run as that player. `gather hall` fires when everyone first comes together. `kill guard` counts registered deaths. `clear guard` fires on the last valid death. Set `once: false` for repeated handling.

Timeout takes priority. After membership sampling, the next challenge update handles [`rejoin` for returning members](operations.md#actions-on-rejoin), deaths and clears, entity zones, player regions, block events and clicks, commands, deliveries, timelines and the exit. Use read-only `numbers`, `lists`, `kills` and `cleared` with `player`, `dungeonId`, `templateId` and `tick` in NeigeItems conditions. For example, `kills.get('guard') == 3`. Give script access only to trusted operators.

Use quoted immediate actions such as `"nd-open: bridge"`. Delay through timelines. Use `tell` for the executor, `nd-broadcast` for the party, `nd-wave` for the first wave, `nd-close` and `nd-open` for gates and `nd-arm` for devices. Use `nd-set: charges 2`, `nd-add: charges -1` or `nd-unset: charges` for integers. `nd-push: keys echo`, `nd-remove: keys echo` and `nd-clear: keys` append, remove the first matching value or empty a list.

A generated chest grants directly. A [map container](assets.md) has different rules. Ordinary building and explosions are restricted, but fluids, pistons and external plugins can still change a world. Wave mobs are tracked by world and UUID. They drop no vanilla loot or XP. Unexpected removal or failed spawning can end a run with `CONTENT_ERROR`.
