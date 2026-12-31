# Providers, variables and events

An encounter is the unit of publication. [Edit](studio.md) one draft per underlying map. Active runs, the source files and the editing world stay separate. On publication, new runs see the revision. Queues for that encounter and stale proposals are invalidated. Restore policy, rewards and layout together. Keep revisions with their original terrain.

## NeigeMobs

This example uses NeigeMobs 1.3.1, NeigeItems 1.22.3 and a configured MySQLSaferModified plugin on the same Paper server.

Install the [guard](../../../../../examples/neigemobs/mobs/echo-guard.yml) in `plugins/NeigeMobs/mobs/` and verify its full ID. In `waves.guard` of the [echo encounter](../../../../../examples/echo/encounters/echo.yml), keep the positions and name. Replace the vanilla type and remove `health` to inherit the provider's settings.

```yaml
# 在 waves.guard 下指定提供者。
provider: neigemobs
# 使用已注册的完整定义 ID。
type: dungeon:echo_guard
```

Run `/nd reload` and `/nd start echo`. The sample guard inherits 36 health. An explicit `health` from 1 to 1024 sets both the maximum and current health on spawn. Each position must receive a new entity in the correct world. A rejected spawn or withdrawn provider ends affected runs with `CONTENT_ERROR`. Finish active challenges before changing the external definitions.

NeigeDungeon tracks the returned entity UUID and advances on an uncancelled Bukkit death event. It clears vanilla drops and XP for those targets. Additional summons, skill effects and provider rewards have their own lifecycle. Disable duplicate provider rewards when the dungeon handles payment. See [kill attribution](combat.md).

## Optional fields

The supported `schema-version` is 1. `spawn` overrides the encounter's entry block. `blocks` uses keys such as `'1_64_0'` for absolute coordinates. Limit changes to 256 supported simple blocks. `variables` maps declared aliases to providers and fixed keys. `displays` binds registered displays or [NeigeEngine projections](extensions.md). Validate every spawn, container half, delivery source and alternate map before opening to players.

## Provider registration

Get `service` as described in the [server API](server-api.md). Register on the main thread from your owning plugin.

```java
var providers = service.providers();
var guard = providers.mob(this, "guard", (type, at) -> {
    if (!type.equals("stone")) throw new IllegalArgumentException(type);
    return at.getWorld().spawn(at, Husk.class);
});
var key = providers.variable(this, "quest", (player, status, name) -> status.template());
var sign = providers.display(this, "guide", (instance, at, content) -> {
    var text = at.getWorld().spawn(at, TextDisplay.class);
    text.setText(content);
    return text::remove;
});
```

Names start with a lowercase letter and use up to 48 lowercase letters, digits, underscores or hyphens. Each category rejects duplicates. Close the returned handle to unregister. Disable also revokes it. Registering the same name cannot take over an existing run. Only dependent runs are affected.

If another plugin tracks the entities, call `providers.mob(this, "guard", provider, dependency)` with that plugin's `Plugin` instance as the last argument. Both plugins must be enabled at registration. Disabling either revokes the registration and removes this provider's wave mobs before the tracking service closes. Keep the three-argument registration when your plugin manages its own entities.

A mob provider returns a new valid non-player living entity in the instance world. A display returns cleanup for its own resources and scheduled tasks. Clean up partial work if initialization throws. A variable reader must be read-only. Mob and variable providers can implement `supports` for preflight validation.

## Spawn mobs with wave context

Import `pers.neige.dungeon.runtime.DungeonProviders`, `org.bukkit.Location` and `org.bukkit.entity.Husk` in the add-on above. Use the same `providers.mob` registration with a `DungeonProviders.WaveMob` implementation. This provider accepts the type `stone` and lets a pack opt into glowing guards.

```java
var waves = providers.mob(this, "stone-wave", new DungeonProviders.WaveMob() {
    @Override public boolean supports(String type) {
        return "stone".equals(type);
    }

    @Override public void validate(String type, String argument) {
        if (!argument.isEmpty() && !"glow".equals(argument)) {
            throw new IllegalArgumentException("Expected glow or no argument");
        }
    }

    @Override public Husk spawn(String type, Location at, DungeonProviders.WaveContext ctx) {
        int floor = ctx.numbers().getOrDefault("floor", 1);
        getLogger().fine(ctx.challenge().id() + " " + ctx.wave() + " round=" + ctx.round() + " floor=" + floor);
        var mob = at.getWorld().spawn(at, Husk.class);
        mob.setGlowing("glow".equals(ctx.argument()));
        return mob;
    }
});
```

Merge this fragment into `waves.guard` in [`encounters/echo.yml`](../../../../../examples/echo/encounters/echo.yml) on a test server. Replace the existing `type` and keep `name`, `positions` and `health`. Enable the add-on, run `/nd reload` and `/nd start echo`, then gather in the hall. All three guards should glow. Change `glow` to `glo` and reload. The error should point to `waves.guard.argument` and the previous definitions should stay active.

```yaml
# 本附属注册的波次怪物提供者。
provider: stone-wave
# 由该提供者识别的类型。
type: stone
# 本组生成发光守卫，省略时不发光。
argument: glow
```

The first spawn in each pack captures a `WaveContext` shared by that pack. `challenge().id()` identifies the instance, `wave()` names the wave and `round()` starts at 1 for each wave. `numbers()` is an immutable copy of the run counters at that time. Track dungeon floors separately with a counter such as `numbers.floor`, which the example defaults to 1. `argument()` is a fixed string and defaults to the empty string when omitted. Each mixed pack can have its own `argument` under `waves.<wave>.packs.<pack>`.

`validate(type, argument)` does nothing by default. Override it to check static arguments on the main thread and throw `IllegalArgumentException` for invalid ones. `supports(type)` still checks type availability separately. A three-argument lambda also implements `WaveMob`. Calling its two-argument `spawn` directly throws `IllegalStateException` because the context is missing. Existing two-argument `Mob` lambdas still work. Omit `argument` for vanilla mobs and legacy providers. An explicitly blank string fails configuration validation.

## Bind providers to an encounter

After registering the providers above, merge the following fields into an encounter on the standard map. The example variable reader returns the encounter ID. Replace its implementation with your own lookup for an actual quest chapter.

```yaml
# 声明只读变量，值为提供者名和固定查询键。
variables:
  # 在条件中以 chapter_name 读取。
  chapter_name: quest current_chapter
# 绑定上文注册的显示提供者。
displays:
  # 使用 nd-show: hint 显示入口文字。
  hint:
    # 名称与注册时一致。
    provider: guide
    # 使用地图上的实际方块坐标。
    at: [204, 69, 204]
    # 传给提供者的文本。
    content: Echo Chamber
```

Use `variables.get('chapter_name')` in a NeigeItems condition or query `var_chapter_name` through the API. For an installed PlaceholderAPI expansion use a binding such as `player_name: papi player_name` without percent signs. Confirm the value with a player present. Keep variable readers free of side effects and never turn a result into executable code.

Show the text with `nd-show: hint` and remove it with `nd-hide: hint`. Repeating a show creates at most one live display per ID and instance. Use the cleanup handle to stop tasks and remove entities. For engine overlays, include the instance ID and display ID in the key and restrict observers to the instance.

## Variables

Call `service.variable(playerId, key)` or use `%neigedungeon_<key>%` with a compatible PlaceholderAPI runtime. Unknown or unavailable Java values can be null. Asynchronous placeholder requests produce empty text. Interpret the first prefix only.

For several integers, read a [counter snapshot](server-api.md#counter-snapshots) by member UUID on the Paper main thread, including during the grace period. Use [`trigger: rejoin`](operations.md#actions-on-rejoin) for encounter actions on return.

| Keys | Meaning |
| --- | --- |
| `team_id`, `team_size`, `leader`, `leader_name`, `is_leader` | Party identity, size and leadership |
| `instance`, `template`, `phase`, `result`, `queue` | Request or instance ID, encounter, phase, result and queue position |
| `map`, `param_<id>`, `script_outcome` | Selected terrain, launch parameters and requested outcome |
| `down`, `revives`, `tick`, `checkpoint`, `revive_at` | Member and story state |
| `number_<id>`, `list_<id>`, `timer_<id>` | Integer, comma-joined values, elapsed story ticks |
| `area_<id>`, `entities_<id>`, `kills_<id>`, `cleared_<id>` | Occupancy, registered mobs and wave progress |
| `round_<id>`, `clears_<id>`, `roundkills_<id>`, `remaining_<id>` | Round, clears, current kills and remaining targets |
| `mob_<id>`, `personal_<id>`, `var_<alias>` | Definition totals, member kills and explicitly bound external values |

## Bukkit event order

Use `@EventHandler` and inspect `event.getKind()`. Snapshots carry UUIDs and member order. A team or player ID may be absent.

1. `DungeonCheckEvent.Kind.ADMISSION` checks the group and `ENTRY` checks each member after map delivery. Veto before charging. `LEAVE` covers voluntary exits only.
2. `DungeonEvent` reports `STARTED`, `DOWNED`, `REVIVED` and `REJOINED`. `DungeonTeamEvent` and `DungeonTriggerEvent` report [team and encounter changes](extensions.md).
3. `DungeonCheckEvent.Kind.COMPLETE` can veto or call `defer(12)`. The largest delay wins within 0–200 ticks. Presence, health and timeout still apply. If a story action or listener withdraws a required provider, an attempted completion becomes `CONTENT_ERROR` without rewards.
4. At `RESULT` the outcome is final and [completion progress](challenges.md#completion-progress) for reward actions is already frozen. The actions run afterward. `SETTLED` confirms completion or `UNCONFIRMED` calls for manual review. Never repeat rewards from a listener.
5. `RETURNED` means online members left. `CLOSED` means the world has closed and member locks are released. Offline players recover separately.
