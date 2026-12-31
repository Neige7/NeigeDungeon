# Server API

Compile against the matching Paper plugin with `compileOnly` and declare `depend: [NeigeDungeon]` in your plugin descriptor. Import `pers.neige.dungeon.NeigeDungeonPlugin` and `pers.neige.dungeon.Dungeon`. Read-only snapshots are under `api`, Bukkit events under `api.event` and the service and provider registry under `runtime`.

## Claim a manual world

Call on the Paper main thread after `templates()` contains the map ID. The following belongs inside a JavaPlugin method with a player argument.

```java
var api = JavaPlugin.getPlugin(NeigeDungeonPlugin.class).dungeons();
var playerId = player.getUniqueId();
api.create("demo").whenComplete((dungeon, error) -> {
    if (error != null) {
        getLogger().log(Level.WARNING, "Could not claim dungeon", error);
        return;
    }
    var online = Bukkit.getPlayer(playerId);
    if (online == null || !api.enter(online, dungeon.id())) {
        api.destroy(dungeon.id());
        return;
    }
    // Retain dungeon.id() for this party and release it after everyone leaves.
});
```

Creation, delivery, entry, exit and closure use the main thread for publication. Never block it on `get()` or `join()`. The caller of a manual claim owns member transport, gameplay and cleanup. Call `leave` for each participant before `destroy`. Handle failures and release world and entity references after closing. An occupied world cannot be destroyed.

## Observe managed runs

- `templates()` and `Dungeon.template()` identify maps. `challenge(playerId)` returns a snapshot or null. Its `template()` is the encounter ID. The queued request UUID changes to the instance UUID on dispatch.
- `active()` lists claimed, enterable instances. `states()` also includes preparation, cleanup and unclaimed reserves. Managed runs cannot be taken over through `enter` or `destroy`. `leave` observes the encounter's exit policy.
- `pool(mapId)` returns a `DungeonService.PoolStatus`. `loadedChunks(world)` lists loaded coordinates inside map bounds. See [pool counters](scale.md), [events and provider contracts](authoring.md).
- `edit(playerId)` reports the editor snapshot. `importReport(playerId)` exposes the most recent inventory or preview for that editor's connection.

## Counter snapshots

Since 1.2.0, call `DungeonService.numbers(UUID player)` on the Paper main thread with a member's UUID. It returns a read-only `Map<String, Integer>` copied from the current encounter's `numbers` at call time. A disconnected member with a reserved seat still has access. Before entry, without a scripted encounter or after the run ends, the map is empty.

```java
var numbers = api.numbers(playerId);
Integer floor = numbers.get("floor");
if (floor != null) getLogger().info("Current floor " + floor);
```

This keeps zero as a valid floor. A missing key or one removed by `nd-unset` returns `null`. Query again after a change. Earlier snapshots stay unchanged.

## Encounter extensions and rewards

`api.providers()` retains the existing `mob` and `action` signatures. Use [`mob(owner, name, provider, dependency)`](authoring.md#provider-registration) to identify a separate entity tracking plugin. Implement [`DungeonProviders.WaveMob`](authoring.md#spawn-mobs-with-wave-context) to receive wave and counter data or override [`Action.validate`](extensions.md#validate-each-call) to check arguments. `EncounterPlan.componentCalls()` lists each call's provider key, mob type, argument and configuration path in a read-only list. Actions have a null `type()`. An omitted argument becomes an empty string. `requirements()` still deduplicates provider keys.

`ChallengeRules.Compiler.prepare(actions, path)` distinguishes `challenge.reward-actions` from `policy.revive-actions` for [action diagnostics](challenges.md#rewards). The default implementation delegates to the existing `prepare(actions)`.

`pers.neige.dungeon.runtime.challenge.ChallengeRules.Reward` retains `give(player, launch, instance)`. Calls to its four-argument overload forward the first three arguments to legacy implementations. Implement `Reward.WithProgress` for the four-argument callback. A three-argument caller passes it an empty progress map. Code implementing `ChallengeRules.Compiler.prepare` can wrap an existing `ChallengeRules.Reward reward` as follows.

```java
ChallengeRules.Reward.WithProgress observed = (player, launch, instance, progress) -> {
    getLogger().fine(instance + " " + player.getUniqueId() + " " + progress.get("playerKills"));
    return reward.give(player, launch, instance, progress);
};
```

The fourth argument holds [read-only completion progress](challenges.md#completion-progress). The party shares one snapshot taken before `RESULT`, with a separate `playerKills` map for each recipient. The built-in `NeigeRewards` adds these fields to the recipient's action context. On asynchronous reload, `ReloadCompiler` binds the reward on the main thread and forwards each member's progress at payout. `policy.revive-actions` still uses the three-argument call. Return the actual completion future, keep the main thread free and never run the reward again from a `RESULT` listener.

## Lifecycle boundaries

A worker prepares a new directory and region files. The legacy build prepares the session lock and world ID. The modern build prepares dimension data. The main thread constructs and registers worlds and fires Paper events. Terrain state is isolated. Paper 1.20.1 copies in-memory NBT and recreates mutable palettes, storage, lighting and heightmaps. Paper 26.3 hands independent streams to Moonrise.

The entity-ticking area uses level-31 plugin tickets. Delivery verifies the target terrain, required ticking states and each ticket. Players still teleport synchronously, with cancellation and destination checks. Disabling saving does not keep chunks loaded.

Closure waits for background work and chunk queues. Paper's final barrier stays in place. Only temporary dimensions managed by the plugin are eligible for discarding saved data on 26.3 after unload approval. A cancelled unload or unresolved directory ownership needs inspection. Never delete active directories or use another world manager to reopen a temporary instance.
