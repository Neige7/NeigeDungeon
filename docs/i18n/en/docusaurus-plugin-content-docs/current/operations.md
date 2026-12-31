# Parties, queues and recovery

## Party screen

Use `/nd menu` or `/nd team menu` with the matching NeigeEngine client mod. If the engine has neither an active `neigedungeon-party` definition nor a file of that name, NeigeDungeon installs its [layout](../../../../../server-plugin/src/main/resources/neigeengine/neigedungeon-party.yml) into `plugins/NeigeEngine/gui/`. After editing the layout, run `/neigeengine reload`. Open through `/nd menu` to bind the party and player session. Without a usable connection, `actions.menu-unavailable` suggests commands.

This example uses NeigeEngine 1.10.1, NeigeItems 1.22.3 and MySQLSaferModified on the backend.

![The party selection screen in NeigeEngine](../../../../images/party.png)

Each page lists four entries. Leaders review applications and members, then check the [proposal parameters](../../../../images/party-confirm.png) before confirming. Each button is consumed once. The backend checks the session, permissions, party and challenge again on the next tick. Reopen stale screens. See [recruitment](extensions.md) for the command equivalents. Use `/nd chat <text>` for party chat. Direct damage and projectiles between party members are blocked inside the instance.

## Run Echo Chamber with a friend

1. Install the [Echo Chamber pack](recipes.md). Each player brings two sheets of unrenamed paper and needs at least six food points. Choose a leader. The leader creates a party and invites the other player, who accepts through the menu or [commands](extensions.md).
2. Select `echo` as leader to start. A member who selects it sends a proposal. Approve the latest one with `/nd team confirm echo`. For [parameterized proposals](flow.md), copy the full confirmation ID from the message. Proposals expire after 60 seconds. Changing the roster or leader or reloading successfully invalidates the proposal.
3. If the encounter is full, check `/nd status` for your queue position. Any member can cancel the queue. After entry, follow the [room walkthrough](encounters.md). Each member can use `/nd revive` once. If everyone goes down, someone must revive within five seconds.
4. The sample holds a disconnected seat for 120 seconds. Leaving voluntarily ends the run for everyone. Only living members receive completion XP. See the [vault variant](assets.md) to let players leave independently.

Use `/nd list` and `/nd abort <UUID>` as an administrator. Copy the current ID each time. The queued request gets a different ID when the instance is assigned. A successful reload cancels waiting requests. Claimed instances keep their rules. A failed reload keeps the queue and configuration.

For a separate launcher, install [dungeon.yml](../../../../../examples/neigeengine/gui/dungeon.yml) under `plugins/NeigeEngine/gui/` and use `/neigeengine open dungeon` after reloading the engine. The backend still checks the [individual permissions](commands.md), roster and ticket cost.

## Per-encounter policy

Merge this section alongside `template` and `challenge`. Each encounter has its own queue, capacity and cooldown even when sharing a map. All members must pass the NeigeItems condition and any top-level `entry-condition`. Admission runs on application, dispatch and delivery. Keep it free of side effects.

```yaml
# 当前玩法的入场和恢复规则。
policy:
  # 同时开放的对局数。
  max-instances: 1
  # 需要挑战权限和六点饥饿值。
  entry-condition: "player.hasPermission('neigedungeon.start') && player.getFoodLevel() >= 6"
  # 成功开场后的冷却秒数。
  cooldown-seconds: 120
  # 个人可复活次数。
  revives: 1
  # 团灭后的救援秒数。
  wipe-seconds: 10
  # 断线后保留原席位的秒数。
  reconnect-seconds: 60
```

- `max-instances: 0` removes the cap. A positive value counts preparation through closure. Idle reserves are excluded. Waiting parties pay nothing. Members can cancel the queue with `/nd leave`.
- `cooldown-seconds` defaults to zero. Time starts on successful opening and passes while offline. Challenge, reconnect and wipe windows use 20 server ticks per second. Lag stretches them in real time.
- `ticket` is optional. Set `amount` between 1 and 64 and supply an [item condition or rule](assets.md). `name` is a label. Only normal storage stacks count. Armor, offhand and run-local items are excluded.
- `wipe-seconds` and `revives` default to zero. Use a positive rescue window for spectator death and before granting personal revives. `revive-actions` runs once after a successful revival. `revive-at` selects spawn, checkpoint or death. `reconnect-seconds: 0` makes a disconnect immediate.
- `continue-on-leave: true` lets remaining members play on and promotes the next leader when needed. See [items and restrictions](assets.md) for game modes and blocked actions.

## Charges, death and restart

Tickets are taken after delivery and group validation. Before the first teleport, the backend records return world UUID, position, facing, mode and pending refunds. Charges become final only when everyone arrives and opening actions succeed. Cancellation, redirection or an opening spawn failure returns the original items. Free space and run `/nd recover` if the inventory is full. Later failure, timeout, manual exit, shutdown or abort does not refund consumed tickets.

Death retains inventory and XP. Respawning into spectator mode does not spend a revive. The charge occurs after a safe teleport and mode restoration. Downed players cannot progress regions, devices or exits and receive no completion reward. Reconnecting members must match the original UUID and a valid seat. Disconnected seats pause encounter logic while the world, challenge limit and wipe timer continue.

On restart, expired seats or closed runs use pending return data. The primary spawn is the fallback. A blocked return leaves the record for a later attempt. Data is stored with the player in Paper's persistent data container. A crash can lose changes since the last player save. Combat does not resume after restart. Audit uncertain rewards by player and instance ID before taking action.

## Actions on rejoin

Set a positive `policy.reconnect-seconds`. A member who returns to the same instance during the grace period while still up queues `rejoin`. Initial entry never queues it. Java's `DungeonEvent.REJOINED` reports a successful return. The story handles pending returns when it can next advance, before wave clears and commands. Only returning members who are still online, alive, in the instance and outside spectator mode receive the action. Pending returns for the same member coalesce. Leaving or settlement clears them.

Merge this fragment into the existing `events` in `plugins/NeigeDungeon/encounters/<id>.yml`. The encounter must declare `numbers.floor` and `numbers.phase` and use phase 1 for combat. Define and load the `fatigue` source in NeigeAttribute's `neige-dungeon/` directory first. Check that `/nd debug components` lists `na-choose`.

```yaml
# 关卡事件，保留已有事件。
events:
  # 只向返回的成员补发本层疲劳。
  restore-fatigue:
    # 成功回到原实例后排队。
    trigger: rejoin
    # 允许同局多人和同一成员重复重连。
    once: false
    # 偶数层且仍在战斗。
    condition: "numbers.get('phase') == 1 && numbers.get('floor') % 2 == 0"
    # 使用独立的本层规则组，不代替玩家选择。
    actions: ["nd-component: na-choose floor rule fatigue"]
```

By default, `once: true` consumes the event on the first successful match across the whole run. This example reapplies fatigue during combat on even floors. Personal choices are not restored automatically. Run `/nd reload`, start a new instance and compare returns during combat and during selection.
