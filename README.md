# FracturedSMP

FracturedSMP is a modular Paper 1.21.11 plugin for survival SMP servers. It includes economy,
auction house, buy orders, sell GUI, warps, homes, kits, shards, scoreboard, player settings,
clans and clan wars, lobby tools, chat moderation, world borders, lag protections, role
nametags, staff tools, admin CLI, and a security layer. One jar, modules can be turned on or
off per server.

FracturedSMP is proprietary software. See [LICENSE](LICENSE).

## Requirements

- **Paper 1.21.11** (or a compatible 1.21.x Paper build)
- **Java 21**
- Optional: **LuckPerms** and **LightBans** (soft dependencies)

No Vault, no external economy plugin, and no database server are required for the default setup.

## Main features

### Economy and trading

- Integer-cent balances. Amount parsing supports `1000`, `1.5k`, `2M`, `$1,234.56`.
- `/balance`, `/pay`, `/baltop`, and audited `/eco give|take|set|balance`.
- Every balance change goes through a ledger with a correlation id.
- Auction house: list items, browse/search, buy with confirmation, expiry, mailbox delivery.
- Buy orders: escrowed orders, fill from inventory, cancel/expiry refunds.
- Sell GUI: `/sell` opens a sell menu. Priced items are sold when the GUI closes. Unsold items are returned.

### Player systems

- Password auth: `/register` and `/login`, hashed sessions (PBKDF2).
- Warps with cost, cooldown, and warmup.
- Homes with permission-based limits, home menu, and delete confirmation.
- `/home` with no name opens the homes menu. `/home <name>` teleports.
- Kits from `kits.yml` with cooldown, cost, permission, one-time flag, items, and enchantments.
- Shards as a second audited currency.
- Scoreboard, player settings, `/msg`, `/reply`, `/tpa`, `/tpaccept`, `/tpdeny`.
- `/menu` hub links shop, sell, auction, homes, warps, kits, clans and settings.
- Daily login streak, first-day quests, playtime rewards, `/top kills|playtime` leaderboards, first-join welcome and auction sold summary.
- Fracture theme in `theme.yml`: `<brand>`, `<accent>`, `<money>`, `<good>`, `<bad>`, `<muted>` tags recolour all text, scoreboard and GUI files.

### Clans and world control

- Clans, ranks, clan homes, clan chat, clan wars, and clan selection flow.
- Lobby world, join spawn, protections, and staff bypass.
- Role nametags and tab list prefixes/suffixes.
- World borders, global PvP toggle, maintenance mode, lag protections.

### Staff and security

- Roles: `leader`, `admin`, `clan_leader`, `member`.
- Staff tools: freeze, vanish, gamemode, teleport, fly/heal/feed, broadcast, TPS/MSPT, lag report, staff menu.
- Admin CLI: `/fs ...` (alias `/fractured`), works in console and in game.
- Security: transactions, audit log, rate limits, freeze checks, input checks, confirmation menus.

## Installation

1. Install **Java 21** and a **Paper 1.21.11** server.
2. Put `FracturedSMP-4.0.0.jar` into `plugins/`.
3. Start the server once. The plugin creates files in `plugins/FracturedSMP/`:
   `config.yml`, `messages.yml`, `theme.yml`, `roles.yml`, `kits.yml`, `auth.yml`, `lobby.yml`,
   `scoreboard.yml`, `clans.yml`, `dimensions.yml`, `sell.yml`, and the `GUI/` folder with one
   editable layout file per menu.
   The database is created at `fracturedsmp/fracturedsmp.db` (server folder, outside `plugins/`).
4. Edit the files, then run `/fs reload` in console or `/corereload` in game.
   Existing values, unknown keys and comments are preserved; new default keys are added
   automatically with a timestamped backup in `plugins/FracturedSMP/backups/` (GUI files are
   backed up in `backups/GUI/`). Do not delete `plugins/FracturedSMP/` when upgrading.
   See [docs/CONFIGURATION.md](docs/CONFIGURATION.md) for settings.
5. Give roles: add staff UUIDs under `uuids` in `roles.yml` (look up a UUID with `/uuid <player>`), or use `/role add <player> <role>` as the leader. `players` name entries still work.
   Only one leader is allowed. Players not listed as leader/admin are members.

For a clean first setup, stop the server before editing module switches, then start it again.

## Module switches

The only switch is `config.yml -> modules.<id>.enabled`.

| Module | Default | Purpose |
| --- | --- | --- |
| `auth` | on | Player registration/login and sessions |
| `economy` | on | Balances, pay, baltop, admin economy |
| `auctionhouse` | on | Player listings and purchases |
| `orders` | on | Escrowed player buy orders |
| `sell` | on | Sell GUI for priced items |
| `warps` | on | Public warps |
| `homes` | on | Player homes |
| `kits` | on | Cooldown/cost gated kits |
| `shards` | on | Secondary currency |
| `scoreboard` | on | Per-player sidebar |
| `settings` | on | Player toggles, messaging, TPA |
| `clans` | on | Clans, ranks, homes, wars |
| `lobby` | on | Lobby world, join spawn, protections |
| `menu` | on | `/menu` hub and locked lobby hotbar item |
| `retention` | on | Daily streak, first-day quests, playtime rewards, `/top` |
| `nametags` | on | Role prefix/suffix/colour on names and tab |
| `servercontrol` | on | Staff tools and maintenance |

## Commands

Permissions are declared in `plugin.yml` and `src/main/java/com/fracturedsmp/core/permission/PermissionNodes.java`.
Public player permissions default to `true`; staff permissions default to `false`.

### Core

| Command | Permission | Description |
| --- | --- | --- |
| `/corereload` (`/fsreload`) | `fractured.core.reload` | Reload configs and modules |
| `/role add\|remove\|list` | `fractured.role.manage` | Leader-only role management |
| `/uuid <player>` | `fractured.uuid.lookup` | Look up a player UUID (in game or console) |
| `/fs <status\|version\|reload\|modules\|module\|maintenance\|roles\|storage\|broadcast>` (`/fractured`) | `fractured.admin` | Admin CLI |
| `/lobby`, `/setlobby` | `fractured.lobby.use`, `fractured.lobby.admin` | Lobby teleport and spawn |
| `/rtp` | `fractured.clan.rtp` | Random teleport |
| `/border <overworld\|nether\|end> <expand\|decrease\|reset> [blocks]` | `fractured.border.admin` | World border control |
| `/pvp <on\|off\|status>` | `fractured.pvp.admin` | Global PvP toggle |
| `/leader totem [player]` | `fractured.leader.totem` | Give the clan leader totem |
| `/audit [page\|player <name> <page>]` | `fractured.audit.view` | View the audit log |
| `/mailbox` (`/collect`, `/claims`) | `fractured.mailbox.use` | Collect deliveries |
| `/menu` | `fractured.menu.use` | Open the player menu hub |
| `/top <kills\|playtime>` | `fractured.top.use` | Leaderboards |

### Economy and trading

| Command | Permission | Description |
| --- | --- | --- |
| `/register <password> <password>` | `fractured.auth.register` | Register an account |
| `/login <password>` | `fractured.auth.login` | Log in |
| `/balance [player]` (`/bal`, `/money`) | `fractured.economy.balance` | Show a balance |
| `/pay <player> <amount>` | `fractured.economy.pay` | Pay another player |
| `/baltop [page]` | `fractured.economy.baltop` | Richest players |
| `/eco give\|take\|set <player> <amount>`, `/eco balance <player>` | `fractured.economy.admin` | Admin balance changes |
| `/ah [sell <price>\|search [query]\|collect]` | `fractured.auction.use` | Auction house |
| `/orders [create <price> [amount]\|cancel <id>]` | `fractured.orders.use` | Buy orders |
| `/sell` | `fractured.sell.use` | Open sell GUI; priced items sell on close |
| `/shards [pay\|give\|take\|set ...]` | `fractured.shards.use` / `fractured.shards.admin` | Shard balance and transfers |

### Warps, homes, kits, clans

| Command | Permission | Description |
| --- | --- | --- |
| `/warp [name\|create <name> [cost]\|delete <name>\|list]` (`/warps`) | `fractured.warps.use` (+ create/delete perms) | Warps |
| `/sethome [name]` | `fractured.homes.set` | Set a home |
| `/home [name]` | `fractured.homes.use` | Teleport home, or open homes menu with no name |
| `/delhome [name]` | `fractured.homes.use` | Delete a home |
| `/homes` | `fractured.homes.use` | Homes menu |
| `/kit [name]` (`/kits`) | `fractured.kits.use` | Kits |
| `/settings` | `fractured.settings.use` | Player settings |
| `/msg`, `/reply`, `/tpa`, `/tpaccept`, `/tpdeny` | `fractured.settings.msg` / `fractured.teleport.request` | Messaging and teleports |
| `/clan ...` (`/clans`) | `fractured.clan.*` | Clans, ranks, homes, chat, capital, war; `/clan` alone opens the clan menu |
| `/clanwars` (`/clanwar`) | `fractured.clan.use` | Clan wars menu |

Home limits are granted by `homes.limit.3`, `homes.limit.5`, and `homes.limit.10`; the highest wins.

### Staff

| Command | Permission | Description |
| --- | --- | --- |
| `/staffmenu` (`/sm`) | `fractured.staff.menu` | Staff control panel |
| `/freeze <player> [reason]` | `fractured.staff.freeze` | Freeze/unfreeze |
| `/vanish [on\|off]` (`/v`) | `fractured.staff.vanish` | Vanish toggle |
| `/gm <mode> [player]` (`/gamemode`) | `fractured.staff.gamemode` (+ `.others`) | Gamemode |
| `/tp <target\|player> [target]`, `/tphere <player>` | `fractured.staff.teleport` | Staff teleport |
| `/fly [player]`, `/heal [player]`, `/feed [player]` | `fractured.staff.fly` / `.heal` / `.feed` | Staff utilities |
| `/broadcast [-s] <message>` (`/bc`, `/alert`) | `fractured.staff.broadcast` | Broadcast |
| `/tps`, `/mspt` | `fractured.staff.tps` / `fractured.staff.mspt` | Server metrics |
| `/lagreport` | `fractured.staff.lagreport` | Diagnostic report |
| `/serverstatus` (`/status`) | `fractured.staff.status` | Status menu |
| `/maintenance <on\|off\|status>` | `fractured.staff.maintenance` | Maintenance mode |

## Data and backups

- Default storage: SQLite at `fracturedsmp/fracturedsmp.db` in the server folder (outside `plugins/`).
- WAL is enabled. Back up the `.db`, `-wal`, and `-shm` files together, or stop the server before copying.
- Main game data is stored in the database. Config files are versioned with `config-version`; upgrades
  keep user values, unknown keys and comments, back up changed files in
  `plugins/FracturedSMP/backups/` (GUI files in `backups/GUI/`) as timestamped copies, and write
  atomically. Invalid YAML is never overwritten and the problem is logged with the exact error.
  Complete files are not rewritten on startup, so replacing the JAR does not reset `config.yml`,
  `scoreboard.yml` or other customized files.
- Legacy `lobbybeautify.yml` and legacy `lobbybeautify` config sections are backed up and removed
  automatically on startup.
- MySQL is available through `storage.type: mysql`; SQLite is the default for one server.

## Building from source

```bash
export JAVA_HOME=/path/to/jdk-21
./gradlew build          # compile, tests, checkstyle, shaded jar
./gradlew spotlessApply  # apply Google Java Format
```

Outputs:

- `build/libs/FracturedSMP-4.0.0.jar` - shaded jar
- `build/libs/FracturedSMP-4.0.0-plain.jar` - plain jar, not for deployment

## CI and releases

`.github/workflows/build.yml` builds and tests pushes and pull requests. Pushing a tag such as
`v4.0.0` (or publishing a GitHub Release) builds and attaches the shaded jar to the Release.

```bash
git tag v4.0.0
git push origin v4.0.0
```

## Docs

- [docs/CONFIGURATION.md](docs/CONFIGURATION.md) - config files and settings
- [docs/DECISIONS.md](docs/DECISIONS.md) - architecture decisions and limits
- [docs/PERFORMANCE.md](docs/PERFORMANCE.md) - performance notes
- [TEST.md](TEST.md) - manual test checklist

## Known limits

- The plugin targets Paper 1.21.11 specifically.
- No Vault bridge; the built-in economy is authoritative.
- In-game checks on a live Paper server are still needed after code changes.
- `/lagreport` is a diagnostic snapshot, not a profiler.
