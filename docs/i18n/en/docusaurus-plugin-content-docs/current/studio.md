# Import and edit in game

## Practice on a draft

Install [studio](recipes.md) with its guard on the standard map. Players need ten food points. Run `/nd start studio`, kill the guard and walk to (212, 66, 204) for six XP. The optional `trial` delivery at spawn accepts one paper. Outside the challenge, use `/nd edit open studio`, then `/nd edit panel`. Try `/nd edit set deliveries.trial.item-condition.material DIAMOND`, wait for `/nd edit info` to return to `EDITING` and use `/nd edit undo`.

## Permissions

Editing requires a player with `neigedungeon.edit.view`. The parent `neigedungeon.edit` grants all children and defaults to operators. Admin access alone does not grant editing.

| Child | Scope |
| --- | --- |
| `view` | Open, inspect, validate and cancel |
| `layout` | Positions, regions, spawn, exit, blocks, wave points and devices |
| `script` | Objects, branches, actions, admission, rewards and history. Grant only to trusted administrators |
| `publish` | Publish a draft the editor is authorized to change |
| `terrain` | Scan, preview or export terrain. Writing also needs publish |

## Preview offline terrain

Back up the source outside the server. Copy an authorized offline overworld's same-version `region/` to `plugins/NeigeDungeon/imports/oldroom/region/`. Avoid symbolic links and live worlds. Optional old encounter files are inventoried, never executed. `/nd import scan oldroom` lists mapped, manual and rejected entries in pages of eight. Use `/nd import report 2` for the next page. Preview can still reject mapped coordinates outside the selection.

To practice with Echo Chamber, put the matching [standard terrain](recipes.md) at `plugins/NeigeDungeon/imports/oldroom/region/r.0.0.mca`. Use these optional DungeonPlus files directly under `oldroom/` to inventory an existing encounter.

| Source | Handling |
| --- | --- |
| `option.yml` | Two corners under `dungeon-area` become inclusive regions. Rewrite entry conditions, opening actions and rewards with NeigeItems |
| `monster.yml`, `obstacle.yml` | Rebuild waves, regions and barriers using the [combat guide](combat.md) |
| `interact/*.yml`, `interct/*.yml`, `task/*.yml` | Review devices and timelines, including the alternate folder spelling |
| `actionscript/*.yml`, `kethers/*.yml`, `hologram/*.yml` | Recreate actions and displays manually. Kether, JEXL, privileged commands and scripts are never imported |

Scanning reads one level of the listed folders, up to 256 region files and 128 YAML files. Each YAML file may be at most 256 KiB, with a combined limit of 2 MiB. The scan can inventory rules alone. Preview also requires complete, compatible terrain. Review tickets, access and rewards before publishing.

For the standard region, choose unused IDs and run the following commands, waiting for each operation to finish.

```text
/nd import preview oldroom gallery training 12 12 19 19 204 66 204 212 66 204
/nd edit info
/nd edit check
/nd edit publish
```

Arguments are source, new map, new encounter, inclusive minimum and maximum chunk pairs, spawn feet and exit feet. The footprint includes chunks 10–21 on both axes. [Map limits](maps.md) apply. Preview charges nothing and runs no events. The initial encounter has a 300-second limit and no reward. Use `/nd import cancel` while reading and `/nd edit cancel` after entry.

## Editing commands

The panel suggests commands in chat. Press Enter to submit. Ordinary placement and breaking do not modify the draft. Use the following after `/nd edit`.

| Examples | Effect |
| --- | --- |
| `select corners`, `region hall` | Left and right click two inclusive corners. Or use `pos1` and `pos2` |
| `select position`, `spawn`, `finish` | Use a clicked block or the player's feet for the next point |
| `select device key`, `select wave guard add` | Move a device or append a spawn point |
| `select block GOLD_BLOCK`, `select off` | Change a supported block or clear selection. Use your main hand within six blocks |
| `add wave guard dungeon:echo_guard Guard`, `wave guard 1` | Create a provider wave or move its first position |
| `add pack mixed.front dungeon:echo_guard Guard` | Add a named group to a mixed wave |
| `add door gate original`, `add interaction key right GOLD_BLOCK` | Create an existing wall or device |
| `add event secured slay guard`, `set events.secured.once true` | Create and adjust an event |
| `add group welcome all`, `add step clock.20` | Create a group or timeline node |
| `add number stage 0`, `add checkpoint center` | Define a counter or checkpoint |
| `add zone guards hall 1`, `add delivery gift hall PAPER 2` | Add an entity zone or delivery |
| `add display hint dungeon-guide Hello`, `delete displays.hint` | Add a display or remove an unreferenced object |

Create referenced objects first. Line numbers start at one. `action` edits the success branch and `else` the failure branch. Both accept `add`, line replacement, `move` and `remove`. An else branch requires a condition. For example, on a new draft with a declared `stage` and `guard` wave, use `condition finish numbers.get('stage') == 2`, `action events.begin add nd-wave: guard` and `action events.secured 1 nd-set: stage 2`. Keep a required list nonempty. `condition entry` and `policy.entry-condition` both run during admission.

### A playable draft

Start from a fresh preview with the [guard definition](recipes.md) installed. Stand at a safe guard spawn point, away from the entrance and exit. The following commands set the initial stage, require a credited kill and grant six XP on completion.

```text
/nd edit add wave guard dungeon:echo_guard Guard
/nd edit add number stage 0
/nd edit condition entry player.getFoodLevel() >= 10
/nd edit condition finish numbers.get('stage') == 2
/nd edit add group welcome all
/nd edit condition groups.welcome numbers.get('stage') > 0
/nd edit else groups.welcome add nd-set: stage 1
/nd edit action events.begin add nd-call: welcome
/nd edit action events.begin move 2 1
/nd edit action events.begin remove 2
/nd edit action events.begin add nd-wave: guard
/nd edit add event secured slay guard
/nd edit action events.secured 1 nd-set: stage 2
/nd edit action reward add give-exp: 6
/nd edit check
```

Review the result in `/nd edit panel`. Check the example against [studio.yml](../../../../../examples/echo/encounters/studio.yml). Validation checks references and positions. Run a real challenge to verify the guard fits, the exit stays locked before the kill and the reward arrives once.

## Publish or restore

Both `/nd edit check` and `/nd edit publish` require registered providers and validate each [component action](extensions.md#validate-each-call) and [mob argument](authoring.md#spawn-mobs-with-wave-context). Editor line numbers start at 1. A diagnostic using `actions[0]` means the first item. Validation does not execute actions or spawn mobs.

Terrain capture is followed by another check before writing. After the file is written, the main thread verifies the bindings again before installing the new rules. If the file was written but dependencies changed, the active rules stay in place. Keep the file and backup UUID. Check the map, provider registration and argument definitions, restore dependencies or correct the file, then run `/nd reload`. A backup UUID alone does not confirm publication.

- `check` validates the draft. `publish` saves the encounter including its policy and block overrides. `undo` retains up to 32 changes. Leaving discards an unpublished draft.
- `publish edition` writes a new terrain template for a fixed region map. The encounter switches to it and baked blocks leave the override list. The original stays intact. Dynamic `parameters.map` cannot be baked directly.
- `rollback <backup UUID>` loads a historical draft only. Discard pending changes before switching maps. Run `check` and `publish` again to commit it.

At most one modified chunk is captured per tick. Unchanged chunks and padding come from the original map. Block entities cannot be replaced. Keep other writers away from the editor world. Compression, read-back and file writes occur in the background. New files require hard links, replacements require an atomic move. A conflict preserves outside edits. After a crash check all three outputs before reopening.

Keep `revisions/<encounter>/<UUID>.yml` with the map definition and terrain it references. Restoring an older draft also restores its policy. Check admission and ticket costs before publishing. Removing `policy` makes admission free by default. Already claimed runs retain their rules and a rollback does not reverse rewards.
