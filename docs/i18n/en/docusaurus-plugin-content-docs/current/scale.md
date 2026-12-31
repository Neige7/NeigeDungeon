# World reserves and chunk lists

## Choose a capacity

A reserve is a registered, ticking world that has passed delivery checks. It uses heap and tick time even while idle. Begin with `reserve: false`. Compare wait times and free heap at peak load before raising the target. A played world is never recycled into the pool.

The [corridor example](../../../../../examples/scale/dungeons/ruins.yml) provides one shared slot and one reserved for [relay](../../../../../examples/scale/encounters/relay.yml). Keep this map separate from the full-size encounters. Install the guard and terrain as described in [examples](recipes.md). Each player needs two sheets of unrenamed paper and at least six food points. Run `/nd start relay`, defeat the guard and reach (212, 66, 204) for six XP.

```yaml
# 共享份额。
reserve: 1
# 专用份额。
reserve-for:
  # 只供 relay 使用。
  relay: 1
# 绝对区块坐标。
ticket-chunks: [[12, 12], [13, 12], [14, 12], [15, 12], [15, 13], [15, 14], [15, 15]]
```

`reserve` is required. Use an integer from 0 to 16, or `false` for zero and `true` for one shared world. Entries in `reserve-for` take 1–16 slots each. The combined maximum is 16 per map. Each named encounter must exist and allow this map. Remove its reservation before switching to incompatible terrain. To stop preparing worlds, remove dedicated slots and set `reserve: false`.

On initial load, if `encounters/relay.yml` exists but fails parsing, compilation or a registered provider's argument check, only `reserve-for.relay` is skipped. The example still prepares one shared world. Other valid encounters keep their dedicated slots. Fix the file and run `/nd reload` to restore the slot. On subsequent reloads, these errors leave the previous configuration and pool in place.

A [missing provider warning](extensions.md#validate-each-call) leaves the reservation intact. A compiled encounter must still allow the map even if an add-on later rejects an argument. Per-map limits and the global chunk budget use the full configured counts.

Claims prefer a ready dedicated world, then a ready shared world, then a dedicated or shared world in preparation, in that order. If none exists, the plugin builds one on demand. Manual claims and ordinary editing use shared slots only. Import previews create separate worlds. Reserves do not bypass `policy.max-instances` or [dispatch limits](extensions.md). They start no timers or waves before a claim.

## Budget for active and idle worlds

Set `dispatch.reserve-chunk-limit` in `config.yml` for a global budget including neighbors. Zero leaves map targets in control. The full 8×8 rectangle with two surrounding rings needs 144 chunks. The corridor covers 55 chunks per world including neighbors, so two copies require 110. A smaller budget rejects the reload. Distant rooms cost more than adjacent rooms because fewer neighbors overlap.

The budget covers unclaimed worlds only. After two simultaneous claims, filling their slots can bring the total to four worlds. Leave room for template data, players' view distances and other tickets. Background work fills one slot at a time. The main thread constructs at most one world per tick and prioritizes ready player requests.

## Define a safe list

Use a nonempty list of unique integer chunk pairs within map bounds. Include spawn, every encounter position, whole regions, routes and room for mob pursuit. A nonzero `entity-ticking-inset` cannot be combined with the list. Alternative maps must agree on bounds and ticking coverage. Region files still need the entire [padded rectangle](maps.md).

Each listed chunk needs a ticket and entity ticking. Overlapping neighbors are counted once. Ring one guarantees block ticking, ring two loading. `Dungeon.chunks()` reports list length or rectangular target area. `memoryReads()` can include neighbors. The list does not constrain movement. Wall off inactive areas. Changes outside guaranteed coverage can vanish on unload.

## Observe and reload

- `/nd pool ruins` and `pool("ruins")` show targets, ready worlds, pending work, estimated chunks and failures. `hits`, `pendingClaims` and `coldClaims` count claims of ready, preparing and on-demand worlds. `waitNanos / delivered` covers claim to delivery only. It excludes queue time, teleport and rendering.
- `/nd list` includes unclaimed and retiring worlds. `/nd save-region` copies currently loaded in-bounds chunks from a claimed world without loading or saving anything. Trim the result by hand and verify all encounter positions.
- Successful `/nd reload` retains compatible unclaimed ready worlds within the new ownership limits. Terrain fingerprints include compressed payloads. Changed terrain, spawn, generation options or ticket coverage retires incompatible worlds. Unverified server settings prevent reuse. Already claimed worlds finish with their original data. A successful reload cancels pending requests and resets statistics. A failed reload preserves configuration, queue and pool.
- Publication has a 1,200-tick readiness limit after ticket processing. A failed background slot retries 200 ticks after cleanup. Blocked cleanup still consumes budget. Resolve unload conflicts and wait for chunk queues. Never remove a live directory or forge ownership markers.
