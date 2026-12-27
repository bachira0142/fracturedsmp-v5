# FracturedSMP Configuration Guide

All config files are in `plugins/FracturedSMP/`.

After you edit a file, run `/fs reload` in the console or `/corereload` in game.
`/fsreload` is an alias of `/corereload`. Invalid values are logged and shown after reload.

The database is at `fracturedsmp/fracturedsmp.db` in the server folder, outside `plugins/`.
Deleting and reinstalling the plugin does not delete the database.

| File | Purpose |
| --- | --- |
| `config.yml` | Core settings: storage, economy, security, homes, warps, kits, auction, orders, settings, modules. |
| `clans.yml` | Clan rules, colours, selection UI, ranks, totem, war, clan chat, `/rtp`. |
| `dimensions.yml` | Clan per dimension: name, leader, colour, world. |
| `lobby.yml` | Lobby world, join teleport, protections and staff bypass. |
| `chat.yml` | Global chat length, spam, repeat and mute defaults. |
| `combat.yml` | Global PvP and clan war combat rule. |
| `borders.yml` | Default border size per dimension. |
| `performance.yml` | Redstone, block and entity limits. |
| `roles.yml` | Roles, prefixes, colours and per-role permissions. |
| `messages.yml` | Every visible text line (MiniMessage format). |
| `sounds.yml` | Sound key, volume and pitch for each event. `enabled: false` turns off all. |
| `scoreboard.yml` | Sidebar title and lines with placeholders. |
| `colours.yml` | Colour catalog: name, MiniMessage tag and hex code. |
| `kits.yml` | Kit items, cooldown, cost and permission. |
| `auth.yml` | `/register` and `/login` settings. |
| `modules.yml` | Read-only module manifest. The real switch is `config.yml -> modules.<id>.enabled`. |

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
- `lobby.teleport-on-join`: teleport joining players to the lobby spawn.
- Protections: `no-pvp`, `no-hunger`, `no-damage`, `no-block-break`, `no-block-place`,
  `no-item-drop`, `no-mob-spawning`. Set a value to `false` to allow the action for everyone.
- `lobby.bypass.permission`: any player with this node bypasses all lobby protections.
  The default node is `fractured.lobby.bypass`. Set `""` to disable this bypass.
- `lobby.bypass.staff.enabled`: staff (`fractured.staff`) bypass lobby protections when `true`.
- `lobby.bypass.staff.<action>`: choose which actions staff may do in the lobby. Actions:
  `pvp`, `damage`, `hunger`, `block-break`, `block-place`, `item-drop`. Each defaults to `true`.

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

After a player selects a clan, a confirmation menu asks: teleport to the clan capital or stay in
the lobby. Capitals are set with `/clan setcapital` by the clan leader and saved in the database.

## Combat, chat, borders, performance

- `combat.yml`: `combat.global-pvp` (`/pvp on|off` changes this) and
  `combat.require-war-for-clan-combat`.
- `chat.yml`: `chat.max-length`, `chat.spam.*`, `chat.repeat.*`, `chat.mute.*`.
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

## Sounds

`sounds.yml` maps each event (`click`, `page`, `open`, `close`, `success`, `error`, `purchase`,
`level_up`, `teleport`, `notification`, `broadcast`, and `war_*`) to a vanilla sound key, volume
and pitch. Players can turn their own sounds off in `/settings`. The server-wide `enabled: true`
key turns off all plugin sounds when set to `false`.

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
| `/rtp` | `fractured.clan.rtp` | Random teleport. |
| `/clan`, `/clanwars` | `fractured.clan.*` | Clans, ranks, homes, chat, war, capital. |
| `/leader totem [player]` | `fractured.leader.totem` | Give the leader totem. |
| `/pvp <on\|off\|status>` | `fractured.pvp.admin` | Global PvP. |
| `/border ...` | `fractured.border.admin` | World borders. |
| `/mute`, `/unmute` | `fractured.chat.mute` | Chat moderation. |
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
- **Staff cannot build in the lobby**: check `lobby.bypass.staff.enabled` and the specific action
  key, or give the player `fractured.lobby.bypass`.
- **Scoreboard does not change**: edit `scoreboard.yml`, then run `/fs reload`. Check `/settings`
  scoreboard toggle for the player.
- **Data lost after reinstall**: make sure `storage.sqlite.file` is
  `fracturedsmp/fracturedsmp.db` (outside `plugins/`). The old path in `plugins/FracturedSMP/` is
  copied automatically once; the old file is kept as a backup.
