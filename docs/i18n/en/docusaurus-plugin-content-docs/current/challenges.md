# Solo and party challenges

The minimum playable file contains `template` and `challenge`. A map by itself only supports manual claims. To try a second route on the [Echo Chamber map](recipes.md), save this as `encounters/sprint.yml` and run `/nd reload`.

```yaml
# 共用回声石室地图。
template: ruins
# 由入口向东走八格。
challenge:
  # 最少人数。
  min-players: 1
  # 最多人数。
  max-players: 4
  # 全员入场后的时限。
  timeout-seconds: 60
  # 终点脚部方块 X。
  finish-x: 212
  # 终点脚部方块 Y。
  finish-y: 66
  # 终点脚部方块 Z。
  finish-z: 204
  # 每名合格成员的经验点数。
  reward-experience: 3
  # 额外的 NeigeItems 奖励。
  reward-actions:
    - 'delay: 3'
    - 'give-exp: 7'
```

Use `/nd start sprint` alone or as leader. Steve can run `/nd team create`, `/nd team invite Alex` and wait for Alex to run `/nd team accept Steve`. Check `/nd team info`. Either living member can reach the exit. The exit must be inside the map and distinct from spawn. Verify a walkable path yourself.

## Run lifecycle

| Phase | What happens |
| --- | --- |
| `QUEUED` | Capacity is unavailable. The ID is a request ID. No map or charge yet |
| `PREPARING` | Membership is locked. The instance ID replaces the queue ID. Wait for safe delivery |
| `ENTERING` | Paper teleports members in order on the main thread. Cancellation, redirection or lost eligibility aborts group entry and returns members already inside |
| `RUNNING` | All players arrived. Every 20 server ticks count as one second. Timeout wins a tie with the exit |
| `SETTLING` | `COMPLETE` is fixed. Wait for rewards without blocking the main thread |
| `RETURNING` | Restore players and retry interrupted returns. Use the primary spawn if the origin is unavailable |
| `CLOSING` | Wait for unregistration, queue shutdown and directory cleanup. Retried unloads never repeat settlement |

An encounter with `events` also requires `finish-condition` and no unfinished registered waves for a normal exit. [Scripted endings](flow.md) can decide the outcome separately. Failures include `TIMEOUT`, `LEFT`, `DISCONNECTED`, `DEATH`, `ENTRY_FAILED`, `CONTENT_ERROR`, `ABORTED` and `FAILED`. See [refund and recovery rules](operations.md).

## Rewards

Only eligible living members receive rewards. Each gets vanilla XP first, then an independent NeigeItems action context with the player as caster, `dungeonId` as a UUID string, `templateId` as encounter ID and `mapId` as map ID. The example gives ten XP in total. Set `reward-actions: []` for vanilla XP only.

Rewards and revival actions have no encounter event context. If NeigeItems compiles a `StringAction` that calls an encounter-only operation such as `nd-component: record accepted` or `neigedungeon.nd-component: record accepted`, validation reports the entry, for example `challenge.reward-actions[0].actions[0]` or `policy.revive-actions[0]`. Move the call to an [encounter event](extensions.md#validate-each-call). Messages, conditions and JavaScript may mention the action name.

Actions run with their configured privileges. NeigeDungeon never grants temporary operator status. Keep untrusted input out of scripts. If a reward fails, stops or waits longer than 600 ticks, use the instance ID to audit partial effects. No automatic replay or cross-restart reward ledger is provided.

### Completion progress

On a rewarded completion with `events` and `challenge.reward-actions`, NeigeDungeon freezes party progress once and adds each standing member's own `playerKills`. It then stops the encounter and sends `RESULT`. Even if a listener clears run data, all recipients still see the same counters and lists from that instant.

If `slay` requests an early ending, progress still includes [that batch and synchronous kills before the ending](combat.md#waves-and-credit). Recipients must be online and standing at payout. A revived member can qualify. `memberCount` counts the current roster and may exceed the number of recipients. Each member's NeigeItems reward context exposes the following read-only bindings.

| Scope | Available values |
| --- | --- |
| Run | `tick`, `memberCount`, integer counters in `numbers`, string lists in `lists` and mob zone counts in `entityCounts` |
| Wave name | Cumulative deaths in `kills`, current deaths in `roundKills`, `rounds`, completed rounds in `clears`, `remaining` targets and the set of currently `cleared` waves |
| Mob definition ID | `mobKills` counts valid deaths in the run. `playerKills` counts kills credited to this recipient. Unattributed deaths give no personal credit |

On a test server, append this list item to `challenge.reward-actions` in the [original Echo Chamber](../../../../../examples/echo/encounters/echo.yml). Keep its existing actions. If two players defeat two guards and one guard respectively, only the first receives the extra five XP. If you change the guards to a custom mob, replace `HUSK` with the new `type`.

```yaml
# 合并到已有 challenge，保留人数、时限、终点和经验配置。
challenge:
  # 将此列表项追加到现有通关动作中。
  reward-actions:
    # 按当前领奖成员判断。
    - type: condition
      # 守卫波有三次有效死亡，且本人击杀至少两只尸壳。
      condition: "kills.getOrDefault('guard', 0) >= 3 && playerKills.getOrDefault('HUSK', 0) >= 2"
      # 满足条件时追加五点经验。
      actions: ["give-exp: 5"]
      # 未满足条件时只提示，不补发额外经验。
      deny: ["tell: Guard objective not met"]
```

Use `getOrDefault` for missing keys. Capturing progress never reads external variables or invokes condition callbacks. It excludes `variables`, `checks`, `timers` and `areaCounts`. Challenges without `events` and `policy.revive-actions` keep their usual launch and instance parameters. `nd-end: no-reward` skips both XP and reward actions. New runs after an asynchronous reload receive the same progress bindings. Audit failures by instance and player UUID. Never repeat payment from `RESULT` or recovery handlers.
