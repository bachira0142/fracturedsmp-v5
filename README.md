# FracturedSMP

A modular Paper 1.21.11 plugin suite for survival SMP servers: economy, auction house, buy orders,
warps, homes, kits, shards, scoreboard, player settings, clans and clan wars, lobby and clan
dimensions, chat moderation, world borders, lag protections, role nametags, staff roles, staff tools,
an admin CLI and a security layer. One jar, modules toggled per server.

FracturedSMP is proprietary software. See [LICENSE](LICENSE).

## Requirements

- **Paper 1.21.11** (or a compatible 1.21.x Paper build)
- **Java 21**
- Optional: **LuckPerms** (soft dependency; role permissions are additive with LuckPerms)

No Vault, no external economy plugin, no database server required for the default setup.

## Features

### Economy

- Integer-cent balances; parsing supports `1000`, `1.5k`, `2M`, `$1,234.56`
- `/balance`, `/pay`, `/baltop`, audited `/eco give|take|set|balance`
- Every balance change goes through a ledger with a correlation id
- Configurable payment limits, optional payment fee, starting balance

### Auction House

- List held items with a price and optional listing fee
- Browse by category, search by name, buy with a confirmation menu
- Atomic checkout: buyer debit, seller credit, listing update and delivery row commit together
- Expiry sweep returns unsold items to the seller's mailbox
- Per-player listing limit, duration and price bounds are configurable

### Player Authentication

- Password-based authentication with /register and /login
- Hashed sessions (PBKDF2) persist across quit/rejoin
- Startup grace period; authenticating in-game loads default settings

### Buy Orders

- Escrowed buy orders: the buyer's money is reserved up front
- Other players fill orders from their inventory and are paid atomically
- Cancel and expiry refund remaining escrow
- Per-player order limit and duration are configurable

### Warps, Homes, Kits, Shards

- Public warps with cost, cooldown and warmup; create/delete restricted to staff
- Per-player homes with permission-based limits and a delete confirmation
- `kits.yml` kits with cooldown, cost, permission, one-time flag, items and enchantments
- Shards as a second audited currency, with safe player-to-player transfers and admin tools

### Scoreboard and Settings

- Per-player sidebar capped at one refresh per second, changed lines only
- Toggle scoreboard, sounds, private messages, teleport requests, auction notifications and chat
- `/msg`, `/reply`, `/tpa`, `/tpaccept`, `/tpdeny` built in

### Staff, Roles and Server Control

- Roles: `leader`, `admin`, `clan_leader` and `member`, stored in the database
- `/role` is leader-only; role permission sets live in `roles.yml`
- Optional LuckPerms union; staff commands are hidden from tab completion without permission
- `/staffmenu`, freeze, vanish, gamemode cycling, broadcast, TPS/MSPT, `/lagreport`, maintenance mode
- Confirmation GUIs for irreversible actions

### Security

- Atomic transactions with correlation ids and a full ledger
- Per-player command, pay, auction and chat rate limits
- Audit log (`/audit`), high-value and balance-spike alerts, suspicious-item checks
- Frozen players cannot use commands or move (configurable allow-list)
- Input sanitization; user text is escaped before MiniMessage rendering
- `.env.example` documents external secret names; no secrets are committed

## Installation

1. Install **Java 21** and a **Paper 1.21.11** server.
2. Put `FracturedSMP-3.2.0.jar` into `plugins/`.
3. Start the server once. The plugin creates its files in `plugins/FracturedSMP/`:
   `config.yml`, `clans.yml`, `dimensions.yml`, `lobby.yml`, `chat.yml`, `combat.yml`,
   `borders.yml`, `performance.yml`, `messages.yml`, `sounds.yml`, `roles.yml`, `modules.yml`,
   `kits.yml`, `scoreboard.yml`, `colours.yml`, `auth.yml`.
   The database is created at `fracturedsmp/fracturedsmp.db` (server folder, outside `plugins/`).
4. Edit the files, then run `/fs reload` in the console or `/corereload` in game.
   See [docs/CONFIGURATION.md](docs/CONFIGURATION.md) for every setting and colour.
5. Give roles: add player names under `roles.leader.players` or `roles.admin.players` in
   `roles.yml`, or use `/role add <player> <role>` as the leader. Only one leader is allowed.
   Every player who is not listed as leader or admin is a member automatically.

For a clean first setup, stop the server while editing module switches, then start it again. The
plugin can also enable/disable modules on `/corereload`.

## Module switches

The authoritative switch is `config.yml -> modules.<id>.enabled`. `modules.yml` is a readable
manifest that documents the shipped modules; it is not a second switch.

| Module | Default | Purpose |
| --- | --- | --- |
| `auth` | on | Player authentication with hashed sessions |
| `economy` | on | Balances, pay, baltop, admin economy |
| `auctionhouse` | on | Player listings and purchases |
| `orders` | on | Escrowed player buy orders |
| `warps` | on | Public warps |
| `homes` | on | Player homes |
| `kits` | on | Cooldown/cost gated kits |
| `shards` | on | Secondary currency |
| `scoreboard` | on | Per-player sidebar |
| `settings` | on | Player toggles, messaging, TPA |
| `lobby` | on | Lobby world, join spawn, protections and staff bypass |
| `nametags` | on | Role prefix, icon, colour and suffix on heads and tab |
| `clans` | on | Clans, ranks, homes and clan wars |
| `servercontrol` | on | Staff tools and maintenance |

## Commands

Permissions are declared in `plugin.yml` and `src/main/java/com/fracturedsmp/core/permission/PermissionNodes.java`.
Public player permissions default to `true`; staff permissions default to `false`.

### Core

| Command | Permission | Description |
| --- | --- | --- |
| `/corereload` (`/fsreload`) | `fractured.core.reload` | Reload configs and modules |
| `/role add\|remove\|list` | `fractured.role.manage` | Leader-only role management (writes `roles.yml`) |
| `/fs <status\|version\|reload\|modules\|module\|maintenance\|roles\|storage\|broadcast>` (`/fractured`) | `fractured.admin` | Admin CLI, works from console and in game. `fs reload` works from console. |
| `/lobby`, `/setlobby` | `fractured.lobby.use`, `fractured.lobby.admin` | Lobby teleport and spawn |
| `/rtp` | `fractured.clan.rtp` | Random teleport in your clan dimension or current world |
| `/border <overworld\|nether\|end> <expand\|decrease\|reset> [blocks]` | `fractured.border.admin` | World border control |
| `/pvp <on\|off\|status>` | `fractured.pvp.admin` | Global PvP toggle |
| `/leader totem [player]` | `fractured.leader.totem` | Give the clan leader totem |
| `/mute <player> [minutes] [reason]`, `/unmute <player>` | `fractured.chat.mute` | Chat moderation |
| `/clan ... war declare\|status\|surrender` | `fractured.clan.use` | Clan wars |
| `/clanwars` (`/clanwar`) | `fractured.clan.use` | Clan wars menu; leaders accept war declarations here |
| `/audit [page\|player <name> <page>]` | `fractured.audit.view` | View the audit log |
| `/mailbox` (`/collect`, `/claims`) | `fractured.mailbox.use` | Collect deliveries |

### Economy and trading

| Command | Permission | Description |
| --- | --- | --- |
| `/register <password> <password>` | `fractured.auth.register` | Register an account |
| `/login <password>` | `fractured.auth.login` | Log in with your password |
| `/balance [player]` (`/bal`, `/money`) | `fractured.economy.balance` | Show a balance |
| `/pay <player> <amount>` | `fractured.economy.pay` | Pay another player |
| `/baltop [page]` | `fractured.economy.baltop` | Richest players |
| `/eco give\|take\|set <player> <amount>`, `/eco balance <player>` | `fractured.economy.admin` | Admin balance changes |
| `/ah [sell <price>\|search [query]\|collect]` | `fractured.auction.use` | Auction house, most expensive first |
| `/orders [create <price> [amount]\|cancel <id>]` | `fractured.orders.use` | Buy orders |
| `/shards [pay\|give\|take\|set ...]` | `fractured.shards.use` / `fractured.shards.admin` | Shard balance and transfers |

### Warps, homes and kits

| Command | Permission | Description |
| --- | --- | --- |
| `/warp [name\|create <name> [cost]\|delete <name>\|list]` (`/warps`) | `fractured.warps.use`; create/delete need `fractured.warps.create` / `fractured.warps.delete` | Warps |
| `/sethome [name]` | `fractured.homes.set` | Set a home |
| `/home [name]` | `fractured.homes.use` | Teleport home |
| `/delhome [name]` | `fractured.homes.use` | Delete a home |
| `/homes` | `fractured.homes.use` | Homes menu |
| `/kit [name]` (`/kits`) | `fractured.kits.use` plus per-kit permission | Kits |
| `/settings` | `fractured.settings.use` | Player settings |
| `/msg`, `/reply`, `/tpa`, `/tpaccept`, `/tpdeny` | `fractured.settings.msg` / `fractured.teleport.request` | Messaging and teleports |

Home limits are granted by `homes.limit.3`, `homes.limit.5` and `homes.limit.10`; the highest wins.

### Staff

| Command | Permission | Description |
| --- | --- | --- |
| `/staffmenu` (`/sm`) | `fractured.staff.menu` | Staff control panel |
| `/freeze <player> [reason]` | `fractured.staff.freeze` | Freeze/unfreeze |
| `/vanish [on\|off]` (`/v`) | `fractured.staff.vanish` | Vanish toggle |
| `/gm <mode> [player]` (`/gamemode`) | `fractured.staff.gamemode` (+ `.others`) | Gamemode with tab completion |
| `/tp <target\|player> [target]`, `/tphere <player>` | `fractured.staff.teleport` | Staff teleport |
| `/fly [player]`, `/heal [player]`, `/feed [player]` | `fractured.staff.fly` / `.heal` / `.feed` | Staff utilities |
| `/broadcast [-s] <message>` (`/bc`, `/alert`) | `fractured.staff.broadcast` | Broadcast |
| `/tps`, `/mspt` | `fractured.staff.tps` / `fractured.staff.mspt` | Server metrics |
| `/lagreport` | `fractured.staff.lagreport` | Write a diagnostic report |
| `/serverstatus` (`/status`) | `fractured.staff.status` | Status menu |
| `/maintenance <on\|off\|status>` | `fractured.staff.maintenance` | Maintenance mode |

Staff commands are filtered from tab completion unless the sender has the node. Players with
`fractured.staff` and the relevant node see them.

## Roles

There are four roles: `leader`, `admin`, `clan_leader` and `member`. Type any player name under a role's
`players:` list in `roles.yml` to give that role. `roles.yml` is applied on startup, on
`/corereload` and when a player joins. Every unlisted player is a member. Role prefix, suffix and
colour in `roles.yml` are used for nametags and the tab list. `/role add <player> <role>` also
writes to `roles.yml`. Public player permissions are always granted; LuckPerms permissions are
unioned in when the plugin is installed.

## Data and backups

- Default storage: SQLite at `fracturedsmp/fracturedsmp.db` in the server folder (outside
  `plugins/`), so replacing the plugin on updates cannot delete it. Old databases in
  `plugins/FracturedSMP/` are moved automatically once.
- WAL is enabled; back up the database together with any `-wal`/`-shm` files, or stop the server
  before copying
- All balances, homes, warps, listings, orders, stock, kit usage, transactions, audit rows,
  clans, clan homes, clan capitals, clan wars and the lobby spawn live in this database
- MySQL is available through `storage.type: mysql`; SQLite is the default and recommended for one server

## Building from source

```bash
export JAVA_HOME=/path/to/jdk-21
./gradlew build          # compile, unit tests, checkstyle, shaded jar
./gradlew releaseJar     # copy the shaded jar to build/release/
./gradlew spotlessApply  # apply Google Java Format
```

Outputs:

- `build/libs/FracturedSMP-3.2.0.jar` — shaded, production jar (SQLite driver included)
- `build/libs/FracturedSMP-3.2.0-plain.jar` — plain jar, not for deployment

The build requires the Paper API snapshot and pulls the SQLite JDBC driver from Maven Central.

## CI and releases

`.github/workflows/build.yml` builds and tests every push and pull request. Pushing a tag such as
`v3.2.0` (or publishing a GitHub Release) runs the same build and attaches
the shaded `FracturedSMP-3.2.0.jar` to the Release.

```bash
git tag v3.2.0
git push origin v3.2.0
```

## Performance and security notes

- Runtime database work runs on the storage worker, never on the main thread
- Player data is loaded during `AsyncPlayerPreLoginEvent` and cached
- Scoreboard refreshes at most once per second and only updates changed lines
- The ledger and every multi-row operation use storage transactions with correlation ids
- Shop, auction and order prices are always resolved server-side; client input is never trusted

See [docs/PERFORMANCE.md](docs/PERFORMANCE.md) for the design and measurement guide, and
[docs/DECISIONS.md](docs/DECISIONS.md) for the architecture decisions and known limits.

## Project layout

```text
src/main/java/com/fracturedsmp/
  core/        config, storage services, roles, commands, UI, security, mailbox, teleport
  economy/     balance service and money math
  modules/     auction, orders, warps, homes, kits, shards, scoreboard,
               settings, clans, lobby, nametags, servercontrol
  storage/     StorageProvider, SQLite, ledger, schema
  util/        text, money, time, items, scheduler, rate limiting, timings
src/main/resources/   default configs and plugin.yml
src/test/java/        pure unit tests
docs/                 configuration guide, decisions and performance notes
```

## Known limits in 3.2.0

- Clan wars need a leader in both clans to declare and accept in `/clanwars`.
- `/lagreport` is a diagnostic snapshot, not a profiler; use spark for deep stack traces
- The plugin targets Paper 1.21.11 specifically
- No Vault bridge; the built-in economy is authoritative

## License

Copyright (c) 2026 Vsad Laboratories. All rights reserved. FracturedSMP is proprietary software;
see [LICENSE](LICENSE). Third-party dependencies remain under their own licenses.
