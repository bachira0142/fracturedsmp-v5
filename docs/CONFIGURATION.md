# FracturedSMP Configuration Guide

All config files are in `plugins/FracturedSMP/`.

After you edit a file, run `/fs reload` in the console or `/corereload` in game.
`/fsreload` is an alias of `/corereload`. Invalid values are logged and shown after reload.

The database is at `fracturedsmp/fracturedsmp.db` in the server folder, outside `plugins/`.
Deleting and reinstalling the plugin does not delete the database.

| File | Purpose |
| --- | --- |
| `config.yml` | Core settings: storage, economy, security, homes, warps, auction, orders, settings, sounds, animations, retention, chat, combat, world borders, performance, module switches. |
| `clans.yml` | Clan rules, colours, selection UI, ranks, totem, war, clan chat, `/rtp`. |
| `dimensions.yml` | Clan per dimension: name, leader, colour, world. |
| `lobby.yml` | Lobby world, join teleport, protections and staff bypass. |
| `sell.yml` | Sell GUI item prices (per material, in dollars). |
| `theme.yml` | Fracture palette: `brand`, `accent`, `money`, `good`, `bad`, `muted` tags used by messages, scoreboard and GUI files. |
| `GUI/*.yml` | Editable menu layouts: `homes`, `auction`, `orders`, `kits`, `warps`, `settings`, `mailbox`, `sell`, `confirm`, `freeze`, `serverstatus`, `staff`, `clan`, `clanselection`, `clanteleport`, `clanwars`, `menu`, `shop`. |
| `roles.yml` | Roles, prefixes, colours and per-role permissions. |
| `messages.yml` | Every visible text line (MiniMessage format). |
| `scoreboard.yml` | Sidebar title and lines with placeholders. |
| `kits.yml` | Kit items, cooldown, cost and permission. |
| `auth.yml` | `/register` and `/login` settings. |

Every file carries a `config-version` schema marker. Legacy `chat.yml`, `combat.yml`,
`borders.yml` and `performance.yml` are merged into `config.yml` once and removed after a
verified save; obsolete `colours.yml`, `modules.yml` and `lobbybeautify.yml` are backed up and
removed automatically. Legacy `lobbybeautify` config sections are also backed up and stripped.
Old servers with legacy sections still inside `config.yml` get them moved once into the matching
split file on first start.

## Configuration safety, migrations and reloads

- Missing keys from the bundled defaults are added automatically. Existing values, unknown keys
  and comments are always preserved; newly added keys keep their bundled comments.
- Before replacing an existing file, a timestamped backup is written into
  `plugins/FracturedSMP/backups/` (GUI configs go into `backups/GUI/`) with the original file name
  and timestamp, so backups never clutter the active config folders. Backups are created for
  schema/default updates and legacy migrations, not for routine runtime saves.
- Writes go to a temporary file, are parsed back for validation, and only then atomically replace
  the target. A failed write leaves the original file untouched.
- Invalid YAML or invalid values are never silently replaced. The exact error is logged, the
  original file is left on disk, and the last valid in-memory settings are kept where possible.
  Files with a newer `config-version` than the plugin supports are left unchanged.
- `/fs reload` (or `/corereload`) re-reads and backfills all config files, `GUI/*.yml`,
  `messages.yml`, `roles.yml` and sound definitions. Reloading does not require deleting the
  plugin folder.
- Complete files that already match the bundled schema are never rewritten. Starting the server
  or replacing the JAR while the server is running only creates missing files or adds missing /
  outdated plugin keys, so `config.yml`, `scoreboard.yml` and other customized files keep their
  values and are not reset or spammed with backups.
- To diagnose a problem, check the console for the exact file name, key or YAML parser error.

Old servers with settings in `config.yml` get them copied once into the new files on first start.
If a new file is deleted, the plugin writes the default values again.

## Persistence

Important state is in the database, not in config files:

- Players, balances, shards, kills, deaths, playtime, settings
- Auth passwords, homes, warps, kits, clan homes, clans, clan ranks, clan wars
- Clan capitals: `clan_capitals` table (set with `/clan setcapital`)
- Lobby spawn: `lobby_spawn` table (set with `/setlobby`)
- Maintenance mode: `server_state` table
- Auction listings, orders, mailbox, transactions, audit log

Only the database folder `fracturedsmp/` is needed for a full restore. Back up the `.db`, `-wal`
and `-shm` files together while the server is stopped.

Old `clans.capitals` and `lobby.spawn` values in config files are moved to the database once.

## Lobby

File: `lobby.yml`

- `lobby.world-path`: folder path relative to the server folder. Must be inside the server folder
  and contain `level.dat`. The folder must be directly in the server folder to load as a world.
- `lobby.difficulty`: `PEACEFUL`, `EASY`, `NORMAL` or `HARD`.
- `lobby.teleport-on-join`: teleport players to the lobby spawn on first join. Set `lobby.teleport-on-rejoin` to do it on every join.
- Protections: `no-pvp`, `no-hunger`, `no-damage`, `no-block-break`, `no-block-place`,
  `no-item-drop`, `no-mob-spawning`, `no-interact`. Set a value to `false` to allow the action
  for everyone. `no-interact` blocks right-clicking doors, trapdoors, fence gates, buttons and
  levers in the lobby for all players without bypass (pressure plates stay usable for launchpads).
- `lobby.bypass.permission`: any player with this node bypasses all lobby protections.
  The default node is `fractured.lobby.bypass`. Set `""` to disable this bypass.
- `lobby.bypass.staff.enabled`: staff (`fractured.staff`) bypass lobby protections when `true`.
- `lobby.bypass.staff.<action>`: choose which actions staff may do in the lobby. Actions:
  `pvp`, `damage`, `hunger`, `block-break`, `block-place`, `item-drop`, `interact`. Each defaults
  to `true`.

Example: let staff break blocks but not fight in the lobby:

```yaml
lobby:
  bypass:
    staff:
      enabled: true
      pvp: false
      damage: false
      hunger: false
      block-break: true
      block-place: true
      item-drop: true
```

## Sell

File: `sell.yml`

- `prices.<MATERIAL>`: price per item in dollars.
- `/sell` opens a sell GUI. Items with a price sell when the GUI closes. Unsold items are returned.

## Clans and dimensions

File: `clans.yml`

- `clans.default-colour`: default clan colour. See the colour catalog below.
- `clans.max-clans`: 1 to 3 (one per dimension).
- `clans.eligible-usernames`: extra names that may use `/clan create`, in addition to the
  `clan_leader` role.
- `clans.selection.enabled`: show the clan selection UI after register or login.
- `clans.invite-expire-minutes`: how long `/clan recruit` invites last.
- `clans.rank-permissions.commander-can-promote`: Commanders may promote Civilians to Soldier.
- `clans.leader-totem.enabled`, `clans.leader-totem.max-uses`: Leader Totem rules.
- `clans.cross-dimension.allow-army-travel`: let clan armies leave their home dimension.
- `clans.rtp`: random teleport settings.
  - `enabled`: turn `/rtp` on or off.
  - `min-radius`, `max-radius`, `attempts`: random search range and tries.
  - `require-clan`: `true` needs a clan with a configured dimension. `false` lets any player use
    `/rtp` in their current world (lobby players use the overworld).
- `clans.war`: `enabled`, `kills-to-win` (`0` = time/surrender only), `duration-minutes`,
  `declare-expire-minutes`.
- `clans.chat`: enable or disable rank chat channels.

File: `dimensions.yml`

Each dimension has:

- `clan`: clan name. Empty disables the clan for this dimension.
- `leader`: player name. Empty uses the server Leader from `roles.yml` first entry.
- `color`: clan colour name from the catalog.
- `world`: optional world name. Empty uses the first loaded non-lobby world of that dimension.

The selection UI opens only when `clans.selection.enabled` is true and at least one dimension clan
exists. A leader may be set in `dimensions.yml` or left empty to use the server Leader.

Running `/clan` with no arguments opens the configurable clan menu (`GUI/clan.yml`), with buttons
for clan info, clan selection, list, homes, stats, capital, `/rtp` and wars.

After a player selects a clan, the selector item is removed and a confirmation menu asks:
teleport to the clan capital or stay in the lobby. Capitals are set with `/clan setcapital` by the
clan leader and saved in the database.

## Combat, chat, borders, performance

- `combat.yml`: `combat.global-pvp` (`/pvp on|off` changes this) and
  `combat.require-war-for-clan-combat`.
- `chat.yml`: `chat.max-length`, `chat.spam.*`, `chat.repeat.*`.
- `borders.yml`: `world-border.<overworld|nether|end>.default-size`. `/border reset` uses it.
- `performance.yml`: redstone, block update, entity limits, notifications and bypass permission.

## Colours

Valid names for `default-colour`, dimension `color` and `/clan colour`:

`black`, `dark_blue`, `dark_green`, `dark_aqua`, `dark_red`, `dark_purple`, `gold`, `gray`,
`dark_gray`, `blue`, `green`, `aqua`, `red`, `light_purple`, `yellow`, `white`,
`orange`, `amber`, `lime`, `mint`, `teal`, `cyan`, `sky`, `navy`, `indigo`, `violet`, `purple`,
`magenta`, `pink`, `rose`, `crimson`, `maroon`, `coral`, `brown`, `olive`, `lavender`.

`colours.yml` also lists the MiniMessage tag and hex code for every colour. You can use those tags
in `messages.yml` and `scoreboard.yml`.

## Scoreboard placeholders

`scoreboard.yml` accepts: `{player}`, `{balance}`, `{online}`, `{max_players}`, `{ping}`,
`{team}`, `{clan}`, `{clan_tag}`, `{rank}`, `{dimension}`, `{war}`, `{world}`, `{kills}`,
`{deaths}`, `{playtime}`. Up to 15 lines are shown. The sidebar updates at most once per second
and only redraws lines whose value changed.

## GUI configuration

Each `GUI/<name>.yml` file controls one menu and is hot-reloaded by `/fs reload`:

```yaml
config-version: 1
title: "&6Homes"              # MiniMessage or legacy '&' colours
size: 54                      # multiple of 9, 9-54
filler: GRAY_STAINED_GLASS_PANE
frame: BLACK_STAINED_GLASS_PANE
buttons:
  create:
    slot: 46
    material: LIME_WOOL
    name: "&aCreate Home"
    lore:
      - "&7Click to create a home at your location."
    enabled: true
navigation:
  previous:
    slot: 48
    material: ARROW
    enabled: true
  next:
    slot: 52
    enabled: true
  page:
    slot: 49
  back:
    slot: 50
  close:
    slot: 51
```

- `slot` accepts `0`-based inventory slots or negative slots relative to the menu size (for
  example `-1` is the last slot). Out-of-range values fall back safely.
- Invalid materials fall back to the theme material; unknown or disabled buttons are not shown.
- Titles, sizes, filler and frame materials, button slots/materials/names/lore/enabled states and
  page/back/close navigation all come from the file. Buttons a menu does not use are ignored.
- Every menu cancels item movement, shift-click, number-key, off-hand, drag and outside clicks so
  items cannot be duplicated or stolen from a menu.

## Sounds

Sound definitions live in `config.yml` under `sounds:` (there is no separate `sounds.yml` in
current versions; a legacy `sounds.yml` is migrated once). `sounds.enabled: false` turns off all
plugin sounds and `sounds.master-volume` scales every event. Each event (`click`, `page`, `open`,
`close`, `success`, `error`, `purchase`, `level_up`, `teleport`, `notification`, `broadcast`, and
`war_*`) accepts `key` (vanilla sound identifier), `volume` (0.0-2.0), `pitch` (0.5-2.0) and
`enabled`. Invalid identifiers log a warning and fall back to the event default, and invalid
volume/pitch values are clamped safely. Players can turn their own sounds off in `/settings`.

## Commands connect through Paper

Commands are registered with the Paper command API (`BasicCommand`), not with a `commands:` block
in `plugin.yml`. This makes console commands with spaces work, for example:

```text
fs reload
fs status
fs module disable lobby
clan war status
border overworld expand 500
```

Commands also tab-complete in the console and in game. The old `plugin.yml` commands section was
removed on purpose to prevent a duplicate no-argument node from blocking `/fs reload`.

Aliases kept: `fsreload` -> `corereload`, `bal`/`money` -> `balance`, `balancetop` -> `baltop`,
`auction`/`auctionhouse` -> `ah`, `order` -> `orders`, `warps` -> `warp`, `kits` -> `kit`,
`sm` -> `staffmenu`, `clans` -> `clan`, `clanwar` -> `clanwars`, `v` -> `vanish`,
`gamemode` -> `gm`, `bc`/`alert` -> `broadcast`, `status` -> `serverstatus`,
`tpyes` -> `tpaccept`, `tpno` -> `tpdeny`, `tell`/`whisper`/`w` -> `msg`, `r` -> `reply`,
`collect`/`claims` -> `mailbox`, `fractured` -> `fs`.

## Commands and permissions

| Command | Permission | Notes |
| --- | --- | --- |
| `/fs ...` (`/fractured`) | `fractured.admin` | Console and game. Subcommands: `help`, `version`, `status`, `reload`, `modules`, `module`, `maintenance`, `roles`, `storage`, `broadcast`. |
| `/corereload` (`/fsreload`) | `fractured.core.reload` | Reload configs, roles and modules. |
| `/role`, `/rolelist`, `/audit` | `fractured.role.manage`, `fractured.role.list`, `fractured.audit.view` | Role and audit tools. |
| `/lobby` / `/setlobby` | `fractured.lobby.use` / `fractured.lobby.admin` | Lobby teleport and spawn. |
| `/sell` | `fractured.sell.use` | Sell GUI. |
| `/rtp` | `fractured.clan.rtp` | Random teleport. |
| `/clan`, `/clanwars` | `fractured.clan.*` | Clans, ranks, homes, chat, war, capital; `/clan` alone opens the clan menu. |
| `/leader totem [player]` | `fractured.leader.totem` | Give the leader totem. |
| `/pvp <on\|off\|status>` | `fractured.pvp.admin` | Global PvP. |
| `/border ...` | `fractured.border.admin` | World borders. |
| `/login`, `/register` | public | Auth. |
| `/staffmenu`, `/freeze`, `/vanish`, `/gm`, `/tp`, `/tphere`, `/fly`, `/heal`, `/feed`, `/broadcast`, `/tps`, `/mspt`, `/lagreport`, `/serverstatus`, `/maintenance` | `fractured.staff.*` | Staff tools. |

`/npc` and the Citizens NPC module were removed. `/area` and the legacy Areas module are removed.

## Troubleshooting

- **Commands missing after reload**: check the console for `Could not register command` warnings.
  Restart once after replacing the jar. Make sure no other plugin declares the same command name.
- **Console says unknown command for `fs reload`**: run `fsreload` as a fallback, and check that the
  jar is the new build. `plugin.yml` must not contain a `commands:` block.
- **`/rtp` does not work**: check `clans.rtp.enabled` in `clans.yml`. Leave `require-clan: false`
  to allow players without a clan. Check that the dimension world is loaded and `dimensions.<dim>.world`
  is correct if you use custom world names.
- **Clan selection UI does not open**: check `clans.selection.enabled` and that at least one entry
  in `dimensions.yml` has a `clan` name. If `leader` is empty, `roles.yml` must have a leader.
- **Lobby not loaded**: check `lobby.world-path` and that the folder has `level.dat` and is directly
  inside the server folder.
- **Doors or trapdoors open in the lobby**: keep `lobby.no-interact: true` or remove
  `fractured.lobby.bypass` / `lobby.bypass.staff.interact`.
- **Staff cannot build in the lobby**: check `lobby.bypass.staff.enabled` and the specific action
  key, or give the player `fractured.lobby.bypass`.
- **Scoreboard does not change**: edit `scoreboard.yml`, then run `/fs reload`. Check `/settings`
  scoreboard toggle for the player.
- **Data lost after reinstall**: make sure `storage.sqlite.file` is
  `fracturedsmp/fracturedsmp.db` (outside `plugins/`). The old path in `plugins/FracturedSMP/` is
  copied automatically once; the old file is kept as a backup.

## Theme

`theme.yml` defines the Fracture palette once. Text files use `<brand>...</brand>`,
`<accent>`, `<money>`, `<good>`, `<bad>` and `<muted>` tags. Changing one value in
`theme.yml` and running `/fs reload` recolours messages, the scoreboard and GUI titles/lore.

## Animations and retention

- `animations.enabled`: master switch for the shared animation ticker.
- `animations.menu-open`: menu border fill on the first menu open per session.
- `animations.teleport-particles`: ring particles during teleport warmup and arrival burst.
- `animations.sell-count-up`: counts the sell total up over half a second.
- `animations.first-join`: first-join welcome sequence.
- `retention.streak.reward` / `retention.streak.max-days`: daily login streak reward.
- `retention.quests.reward`: reward for the first-day quests (sell, sethome, join clan).
- `retention.playtime-rewards`: minutes -> dollars, paid once per player.
- `retention.first-join.enabled`: title, particles, starter kit and checklist on first join.

### roles.yml (staff roles by UUID)

Give each staff member a role by UUID under `uuids`. A UUID entry always wins over a
`players` name entry for the same account. Look up a UUID with `/uuid <player>` in game
or from the console (permission `fractured.uuid.lookup`), then paste it into `roles.yml`.
In offline mode `/uuid` gives the offline UUID for a name that has not joined yet.
In online mode the player must join once first.

```yaml
roles:
  leader:
    display: "Leader"
    priority: 100
    prefix: "<gradient:#ffd700:#ff8c00>★ Leader</gradient>"
    suffix: ""
    color: gold
    players: []
    uuids:
      - 123e4567-e89b-12d3-a456-426614174000
    permissions:
      - "*"
  admin:
    display: "Admin"
    priority: 80
    prefix: "<red>✦ Admin</red>"
    suffix: ""
    color: red
    players: []
    uuids:
      - 123e4567-e89b-12d3-a456-426614174001
      - 123e4567-e89b-12d3-a456-426614174002
    permissions:
      - "fractured.admin"
      - "fractured.uuid.lookup"
  clan_leader:
    display: "Clan Leader"
    priority: 60
    prefix: "<aqua>⚔ Clan Leader</aqua>"
    suffix: ""
    color: aqua
    players: []
    uuids: []
    permissions:
      - "fractured.clan.use"
```

- UUIDs may have dashes or be 32 hex digits. Invalid entries are skipped with a console warning.
- Only one leader is allowed: the first entry under `roles.leader.uuids` (or `players`) wins.
- `/role add <player> <role>` writes the target UUID to `uuids` in `roles.yml`.
- `/role remove <player> <role>` removes the UUID and name from every list.
- `/fs roles` shows both the UUID lists and the name lists.
- After editing `roles.yml`, run `/fs reload` or `/corereload`.

