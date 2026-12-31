# Recruitment, dispatch and displays

## Party directory

A party starts private. Create one with `/nd team create` and publish with `/nd team public 2`. The limit includes the leader, ranges from 1 to 9999 and cannot be smaller than the roster. Encounter size limits still apply. `/nd team private` removes the listing and clears applications.

| Under `/nd team` | Effect |
| --- | --- |
| `list [prefix]`, `info <leader>` | Display up to 12 visible parties with space, sorted by leader, or inspect one |
| `apply <leader>`, `approve <player>`, `reject <player>` | Request and review admission. Knowing the leader's name also allows private applications |
| `invite <player>`, `accept <leader>`, `decline <leader>` | Invite or respond |
| `transfer <member>`, `kick <member>` | Change leadership or remove a member while idle |
| `leave`, `disband` | Leave a party or disband as leader |

Each player retains their latest invitation and application for 60 seconds. Neither reserves a slot. Final acceptance rechecks visibility, online identity and available seats. Queueing locks membership and revokes outstanding requests. Leaders can left-click to approve or transfer and right-click to reject or remove in the [party screen](operations.md).

## Dispatch limits

To start at most two challenges in 40 server ticks, merge these fields into `config.yml`.

```yaml
# 全局调度。
dispatch:
  # 每批开始的挑战数。
  batch-size: 2
  # 一批的持续刻数。
  interval-ticks: 40
```

Set both fields to zero for no quota, or use 1–64 and 1–72000 respectively. The first claim starts a batch. Unused capacity expires. A cancelled queued request consumes nothing, but a claim counts even when admission is later vetoed. Manual maps and reserves are outside this quota. The queue dispatches at most one available request per tick, FIFO within each encounter. Full encounters do not block others. Reloading unchanged limits preserves the current batch.

## Guide and projections

Install the [guide example](recipes.md). Run `/nd start guide` and walk northwest to the villager at (201, 66, 202). Right-click to summon a guard. Once it dies, the title changes from 1/2 to 2/2. Right-click the second line to collect eight XP per eligible participant. The first line and stale targets cannot complete the quest.

A built-in `displays.<id>` uses `provider: neigeengine`, a `gui` definition, integer `at` coordinates and `content`. Set `npc: true` for a temporary non-trading villager. Put one to three lines in a double-quoted string separated by `\n`, up to 80 characters per line. A declared `{number_stage}` can be refreshed. Each engine projection gets its own `line`. Vanilla viewers see text entities.

Use `nd-show: keeper`, `nd-refresh: keeper` and `nd-hide: keeper`. Refresh replaces the click targets. Closing the run removes remaining displays. `trigger: npc keeper` responds to a main-hand click on the NPC and `trigger: touch keeper 2` responds to the second line.

The backend checks membership, life state, visibility, line of sight, range up to five blocks and `neigedungeon.trigger` both at click time and when consuming the input. Normal client reach limits apply. At most one input per player and display is retained for the current update. Recheck progress in the condition. An `else-actions` response consumes a one-shot event even if the condition failed.

Observers are checked every ten running ticks. A missing layout or unavailable engine session falls back to vanilla text. Refresh replaces click targets, so stale clicks cannot collect rewards.

## Register an interaction

Get the [service](server-api.md) from your JavaPlugin. Register on the Paper main thread and keep the three handles for cleanup. Import `pers.neige.dungeon.runtime.DungeonProviders`, `pers.neige.dungeon.api.ChallengeStatus` and `java.util.UUID`.

```java
var registry = service.providers();
var action = registry.action(this, "record", "Log a device result", new DungeonProviders.Action() {
    @Override public void validate(String argument) {
        if (!"accepted".equals(argument) && !"rejected".equals(argument)) {
            throw new IllegalArgumentException("Expected accepted or rejected");
        }
    }
    @Override public void execute(ChallengeStatus state, UUID actor, String argument) {
        getLogger().info(state.id() + " " + argument);
    }
});
var condition = registry.condition(this, "member", "Require a party member", (state, actor) ->
        actor != null && state.members().contains(actor));
var interaction = registry.interaction(this, "floor", "Check the entry floor", (state, actor, device) ->
        device.equals("slab") && state.members().contains(actor));
```

Use a fresh encounter on the standard map. Add the following device and call `nd-arm: slab` in its opening actions. Right-click the floor with the main hand. The log should contain the instance ID and `accepted` once.

```yaml
# 玩法内的交互表。
interactions:
  # 出生点地板。
  slab:
    # 由已注册的附属组件验证交互。
    type: component
    # 对应上文的交互名。
    provider: floor
    # 使用原图的方块坐标。
    at: [204, 65, 204]
    # 原有地板材质。
    material: CHISELED_STONE_BRICKS
    # 在 NeigeItems 条件中调用注册的 member。
    condition: "nd-test: member"
    # 将固定参数传入注册的动作。
    actions: ["nd-component: record accepted"]
    # 条件未通过时单独记录。
    else-actions: ["nd-component: record rejected"]
```

Use a single line of help up to 256 characters. An action or condition may receive a null player UUID. A rejected interaction leaves the device armed. Keep checks read-only and make changes in the action. Close each registration when the feature is disabled.

## Validate each call

`nd-component: record accepted` passes `accepted` to `record`. Omitting the argument passes the empty string. `Action.validate` is a default no-op, so existing three-argument lambdas remain valid. An override can reject a static argument with `IllegalArgumentException`. The main thread can call it repeatedly. Keep it free of side effects and check changing conditions again in `execute`.

On a test server, change `rejected` to `rejectd` in the example. Even if every player passes the condition, `/nd reload` should point to `interactions.slab.else-actions[0]` and `action:record`. Diagnostics use zero-based indices. Restore the spelling and reload. Every `nd-component` call and [wave argument](authoring.md#spawn-mobs-with-wave-context) gets its own check, including repeated uses of the same provider.

- Missing providers produce a warning on load and prevent affected runs from starting. Inspect their names and owners with `/nd debug components`. A missing provider cannot mask an invalid argument for another registered provider.
- If a registered provider rejects an argument, the initial load skips the encounter and its [dedicated reserves](scale.md). A later reload rejects the entire change and keeps the active rules and pool.
- After checking all encounters, NeigeDungeon compares every required provider with its registration at validation time. Publication fails if another encounter's validator withdrew a provider, replaced it under the same name or registered a previously missing provider. If you see `校验期间提供者已变化`, let the add-ons finish registering and reload again.
- Admission, queue dispatch and the final check after world delivery all verify registrations, static arguments, mob types and variable keys. Even an encounter that only uses a variable can fail entry if its key becomes unavailable while the party waits. The [editor](studio.md#publish-or-restore) checks providers during validation and publication.

## Events and diagnostics

Register against `service.providers()` on the main thread. Each owner controls its registration and lifetime. [Provider and event details](authoring.md) apply to components too. `DungeonTeamEvent` reports roster and recruitment changes. `DungeonTriggerEvent` distinguishes `MATCHED`, `OTHERWISE`, `ARMED`, `DISARMED`, `SHOWN`, `REFRESHED` and `HIDDEN`. Both are read-only.

Admins can use `/nd debug components` for registered owners, help and quota, `/nd debug variable Alex number_stage` to read a variable and `/nd debug group Alex welcome` to preview candidate executors. A preview does not run the condition or grant anything.
