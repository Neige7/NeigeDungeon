# Combat, devices and deliveries

## Sealed wall walkthrough

Install [siege and its two mob definitions](recipes.md). Use survival mode and bring a pickaxe and combat gear. Start `/nd start siege` with one or two players.

1. Defeat two rounds of three guards. Open the nearby chest. With an emerald in your main hand, right-click the chiseled stone bricks at (204, 65, 204), then left-click the stone bricks to the east.
2. Break the polished blackstone bricks at (205, 66, 205), open the second chest and place cobblestone at (206, 66, 204). Keep all bodies clear of the target. Paper can reject a placement even when another player's feet are in the next block. Both task blocks are restored and the east wall opens.
3. Drop at least two plain emeralds in one stack near (209, 66, 204). Kill the captain. Kill the two remaining guards or lead both into the seal. Stand clear of the wall and wait for restoration. Use `/nd trigger seal` to finish for eight XP per living member.

These ordinary materials can come from personal inventories and chest loot can leave the run. For stricter control use the [vault's local sources](assets.md).

## Player and entity triggers

Sample eligible members by feet position. `reach altar` crosses upward through `threshold`, `below altar` crosses downward, `stay altar` checks every qualifying story tick and `walk altar` requires a new block inside the area. Turning and the initial sample do not count as walking. Use `once: false` for repeats. The first three have no player. Use `areaCounts.get('altar')` or a group with `target: region altar`.

`command seal` accepts an exact `/nd trigger seal` once per member per tick. `player-death` refers to the deceased when the story can still advance. Enable a rescue window for death mechanics.

[`rejoin`](operations.md#actions-on-rejoin) runs for the eligible member returning to a reserved seat, before wave clears and commands. Initial entry never fires it. Use `once: false` for repeated returns.

`entity-zones` count live registered mobs by `region` and optional `wave` and `type`. On reaching `minimum`, the condition is checked. After firing, the count must fall below the threshold to rearm. `remove` clears only matched entities. `entityCounts` reflects the sample before removal. Unregistered summons and matching names do not count.

## Devices and deliveries

Arm with `nd-arm: id` and stop with `nd-disarm: id`. Each position has one interaction. Main-hand actions require an eligible member within six blocks. Disarming cancels pending clicks without restoring blocks or refunding items.

| Type | Rules |
| --- | --- |
| `left`, `right` | Require the existing `material` at `at`. Optionally match the held item and `amount`. Only `consume: true` charges it. Slot or item changes invalidate old clicks |
| `break` | Allow the designated material in the selected cell only. Suppress drops and XP. Verify the uncancelled result and empty position |
| `place` | Match the held stack and resulting material separately. Only a single main-hand placement into air is allowed. Vanilla handles consumption |

For break and place, conditions run before the event is allowed. There is no `else-actions` branch. The next story update verifies the result. Use `nd-restore: id` followed by `nd-arm: id` to repeat. Placed items are not refunded.

Each delivery automatically accepts one successful transaction per run. Declare `region`, `item-condition` or `rule`, `amount` (1–64) and `actions`. Optional `condition` and `else-actions` control the branch. A member must drop one sufficient stack. The backend tracks its entity UUID for up to 40 story ticks, blocking merge, pickup and hopper transfer during tracking. On landing it checks owner, location and the unchanged stack. Only the required quantity is consumed. Unmatched items become collectible again. Avoid overlapping targets. Unrecovered items on the ground disappear with the world.

## Waves and credit

Use one mob definition or named `packs` per wave. Each pack supplies its own positions and optional provider. Omit `health` to inherit [NeigeMobs settings](authoring.md). A given definition ID must have one source per encounter.

Only a [`WaveMob` provider](authoring.md#spawn-mobs-with-wave-context) can take a nonblank `argument`. Set it at `waves.guard.argument` or inside each mixed pack. If a vanilla pack specifies it, remove the field at the reported path, for example `waves.scout.packs.front.argument`. `nd-next` advances the wave's round. Use a separate run counter for dungeon floors.

| Action or trigger | Meaning |
| --- | --- |
| `nd-wave: guard` | First round only |
| `nd-next: guard` | Start when no registered targets or deaths are outstanding. Reset round counters only |
| `death guard` | A valid registered death. Executor can be absent |
| `slay guard` | The last damage came from a member or that member's projectile |
| `kill guard` | All valid deaths, falling back to the leader as executor. Unsuitable for personal credit |
| `clear guard` | Every registered target died |
| `drained guard` | No targets left after at least one scripted removal. Does not count as a clear |

Delayed or cancelled deaths do not count until committed. Use `victimId`, `attackerId`, `deathCause`, `mobId` and `waveId`. The snapshots `rounds`, `clears`, `roundKills`, `kills`, `remaining`, `cleared`, `mobKills` and `playerKills` distinguish round, cumulative and personal totals. For example, `playerKills.getOrDefault('dungeon:echo_guard', 0) >= 3`.

Suppose round one has two guards and the first `slay guard` requests `nd-end: success`. The second guard counts if it died in the same batch or the action killed it synchronously before `nd-end`. At settlement `kills.get('guard')` is 2, `remaining.get('guard')` is 0 and `clears.get('guard')` is 1. Each killer gets their own credit. Once an ending is requested, the encounter accepts no new deaths and stops dispatching story triggers such as `slay` and `clear`.

For individual [completion rewards](challenges.md#completion-progress), use each recipient's `playerKills`. Everyone shares the same `mobKills`, wave counts and lists frozen before `RESULT`. Counting the executor of `kill` would give the leader credit for unattributed deaths.

## Restoring walls

A material door closes over air and opens back to its saved state. Set `doors.<region>` to `original` to open a prebuilt wall first. The plugin snapshots each block's data and restores it on close only when the space is empty and clear of living entities. Repeated opens preserve the snapshot. Limit each door to 256 supported simple blocks. Containers, liquids and gravity blocks are excluded. A conflict stops safe progress instead of replacing the obstruction.
