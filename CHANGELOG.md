## v4.0.0 - Fracture identity and retention

- Theme: new `theme.yml` defines the Fracture palette (`brand`, `accent`, `money`, `good`, `bad`, `muted`). Messages, scoreboard and GUI files use these tags, and all bundled GUI files use MiniMessage.
- Sound cues: quieter defaults (click, amethyst chime on open, silent close, two rising bell notes on success, bass on error, rising hat on teleport countdown, orb pickup on purchase). Confirm menus play a sound by action.
- Menu frame: back is always bottom left, close is always bottom centre. First open of a menu fills the border from the centre outward over 4 ticks.
- `/menu` hub with Shop, Sell, Auction, Homes, Warps, Kits, Clans and Settings, plus a locked hotbar item in the lobby.
- Auction: default sort is newest first, with a sort button for newest, price high to low and price low to high.
- Animations: shared ticker that runs only while something animates; teleport particles; sell total count-up; first-join title, firework particles, starter kit and checklist.
- Retention: daily login streak reward, first-day quests (sell, sethome, join clan), playtime rewards, `/top kills|playtime` leaderboards, auction sold summary on join. New `retention` module and tables `player_retention`, `player_quests`.
- Config cleanup: duplicate auth, kits, lobby, scoreboard and clan sections removed from `config.yml`; each setting now lives in one split file. Removed `docs/RELEASE_PLAN_v3.md`.
- Code: combat tagging moved to `CombatService`; totem cleanup reacts to pickup, click and drag events instead of scanning every inventory each second; sell GUI extends the shared menu base; nested clan types split into their own files; added sell filter tests.

## v3.9.12 - launch fixes

- Offline mode: refuse different-case copies of existing or staff names, and a second connection to an online name from another IP. roles.yml names are now case-sensitive.
- Keep /login and /register out of the server log.
- Sell: items are sold only with the Sell button; modified items are never sold; open menus are closed safely on shutdown.
- Auth: block entity, armor stand, inventory and mount interaction before login; lockout per account and IP; IP sessions off and minimum length 6 by default.
- Combat tag applies to all PvP and blocks player teleports.
- Mutes are stored in the database and apply to /msg, /reply and clan chat; /unmute works offline.
- Lobby teleport happens on first join only. Fixed the doubled currency symbol on the scoreboard.
- Anti-alt: new accounts per IP are limited, and /pay and kits require playtime (economy.anti-alt).
- A second connection with an online name is refused from any address.
- Removed report.md, the unused AnimationService, and duplicate admin-command config keys.

## v3.1.0

- Removed the Areas module completely (replaced by the configurable Lobby module).
- Fixed console multi-token commands by registering Paper Brigadier bridges after all modules register their command specs.
- Fixed staff/non-staff command permission checks by letting the central role permission system own command gates.
- Added configurable lobby world path (validated against server files), /setlobby, /lobby, join teleport, lobby rules and Peaceful difficulty.
- Added auth command privacy: /login and /register details are intercepted and a masked line is logged instead.
- Added clan dimensions (max three clans: Overworld, Nether, End), configured leaders/names (case-insensitive), Clan Leader role and eligible usernames, /clan setcapital, capital teleport on join, Civilian/Soldier/Commander/Leader promotion rules, no-leave rule, clan selection UI.
- Added clan combat rules: global PvP toggle (/pvp), rank rules, leader protection, 1000-use enchanted leader totem (/leader totem), admin war toggle (/clanwars on|off), unlimited-kill wars, cross-dimension army toggle, /clan chat rank channels and /clan chat view, /rtp, /border.
- Added chat limits, anti-spam, anti-repeat/similarity checks and /mute /unmute.
- Added configurable lag protections for redstone clocks, rapid block updates and excessive entities with notifications, throttling and bypass permission.
- Added config validation with clear reload feedback; added unit tests for combat rules, totem state, chat guard, defaults and permissions.

# Changelog

## v3.9.9

### Lobby beautify removed
- Removed the `lobbybeautify` module completely: module code, commands and `/lb` alias,
  resources, config sections, messages, permissions, tests, docs and cross-module hooks.
- Existing `plugins/FracturedSMP/lobbybeautify.yml` files and legacy `lobbybeautify` /
  `modules.lobbybeautify` config entries are backed up and cleaned up automatically on startup.

### Backups folder
- Timestamped config backups now go to `plugins/FracturedSMP/backups/`, with GUI config backups
  in `backups/GUI/`, so backup files no longer clutter active config folders.

### Player UX, menus and sounds
- Homes menu validates and sanitizes home names before saving and gives error feedback/sounds for
  invalid names, limits, failed deletes and missing worlds.
- Mailbox claims report success and all failure outcomes with messages and sounds, refreshing the
  menu when appropriate.
- Clan selection supports more than three clans with grid pagination, uses the configured
  `clanselection` layout/title, and gives feedback when a player is already in a clan.
- Kits give consistent success/error feedback and sounds across the menu and `/kit`.
- Settings menu shows a loading item and sends feedback when player data is not ready yet.
- Auction and orders menus keep border slots when optional buttons are disabled and show a proper
  empty state.
- Menu clicks only play the shared click sound on non-empty slots instead of every border click.

## v3.9.8

### Configuration safety and migrations
- Added per-file `config-version` schema markers with ordered schema migration, missing-key
  backfill, unknown-key/comment preservation and strict YAML validation for `config.yml`,
  `messages.yml`, `roles.yml`, all split files and every `GUI/*.yml` file.
- Added timestamped backups (`*.bak-yyyyMMdd-HHmmss`) before config updates and legacy migrations,
  plus temp-file validation and atomic replacement. Invalid YAML is left untouched and reported.
- Fixed legacy migration churn: active split files (`kits.yml`, `auth.yml`, `lobby.yml`,
  `scoreboard.yml`, `clans.yml`, `dimensions.yml`, `lobbybeautify.yml`, `sell.yml`) are no longer
  merged into `config.yml` and recreated each start. Only obsolete single-section files migrate.
- Added `sell.yml` to managed split configs and made `/fs reload` safely reload config, GUI,
  messages, roles and sounds.

### GUI framework and menus
- Editable `GUI/*.yml` layouts now drive title, size, filler/frame, button slots, materials,
  names, lore and enabled states across homes, auction, orders, kits, warps, settings, mailbox,
  sell, confirm, freeze, server status, staff, clan selection, clan teleport and clan wars.
- Added configurable shared frame/navigation/pagination helpers, dark/cyan theme defaults,
  `GUI/clanteleport.yml`, `GUI/settings.yml`, `GUI/staff.yml`, `GUI/serverstatus.yml` and
  `GUI/clanselection.yml` button definitions.
- Fixed item safety and UX in `/sell`: configured Sell/Close buttons, frame/button click
  protection, blocked unsafe transfers and drags, cursor guard, safe return of unsold items and
  mailbox overflow, and restoration of sold items if an async payout fails.
- Fixed GUI clicks/sounds/error guards in auction and order menus; removed duplicate click sounds.
- Staff and server status menus now support configured buttons, live refresh, and safe shutdown.

### Sounds
- Central sound manager now validates identifiers with safe per-event fallbacks, clamps
  volume/pitch, supports per-event `enabled`, global `enabled`, `master-volume`, and per-player
  `/settings` sound preference. Documented all sound settings under `config.yml -> sounds`.

### Reported v3.9.7 fixes
- `/clan` with no arguments now opens a configurable clan menu (`GUI/clan.yml`) with info,
  selection, list, home, stats, capital, `/rtp` and clan wars buttons.
- The clan selector hotbar item now reliably opens the clan selection UI. After selecting a clan
  the selector is removed from the hotbar and inventory, members no longer receive it, and
  `/lb selector` refuses players who already have a clan.
- `/lb npc` and `/lb hologram` tab-complete `create`, `remove` and `list`; `/lb toggle`
  tab-completes features (including the `return` alias) and `on`/`off`.
- `/lb toggle return` works as an alias for `void-return`, supports explicit `on|off` and
  one-argument flipping, persists to `lobbybeautify.yml`, and applies immediately.
- `/lb status` now prints formatted, coloured enabled/disabled entries from `messages.yml`.
- Lobby `no-interact` protection now blocks doors, trapdoors, fence gates, buttons and levers for
  all players without bypass (pressure plates stay usable for launchpads).
- Replacing the JAR or restarting no longer rewrites complete config files; only missing files,
  missing defaults and schema/legacy migrations trigger a backed-up atomic update.

## v3.8.0

- Added `GUI/` folder in plugin data with editable `.yml` files for menus.
- Added `/sell` command with a double-chest GUI. Items with prices are sold when the GUI closes.
- Added `sell.yml` for item prices.
- Removed the `/npc` system.
- Wired homes, auction, and orders menus to read key layout values from GUI config files.
- Kept `/ah`, `/orders`, and `/tpa`.

## v3.7.0

- Removed `/tpdimension` command completely.
- Fixed NPC spawn to use the command runner location and facing direction.
- Improved `/orders` and `/ah` search flow: closes the GUI, asks in chat, then reopens.
- Changed search buttons to book-and-quill and mine buttons to book.
- Added configurable GUI button materials (`homes.gui.*`, `orders.gui.*`, `auction.gui.*`).
- Improved `/homes` GUI click feedback and sounds.
- Kept `/ah`, `/orders`, and `/tpa` systems intact.
- Build and tests verified on JDK 21.

## v3.6.0

- Fixed clan announcement chat output using sendRaw as a message key.
- Added config split files for kits, auth, lobby, scoreboard, clans, and dimensions.
- Added home creation from the homes GUI.
- Added search and my-listings controls to orders and auction GUIs.
- Added `/tpdimension` for admins and leaders.
- Improved NPC spawning with chunk loading.
- Build and tests verified on JDK 21.

## v3.5.0

- Hardened auth sessions: throttled session refresh, lighter periodic reminders, no chat spam.
- Fixed NPC spawning robustness: world-load retry, null-safe spawn, chunk-load adoption.
- Added tab completion for `/orders` and `/ah` subcommands.
- Fixed missing message keys and clan announcement titles/sounds.
- Fixed lobby teleport and border overflow handling.
- Build and tests verified on JDK 21.

## v3.4.0

- Redesigned clan selection and clan teleport confirmation menus.
- Improved NPC spawning, adoption, chunk loading and interaction handling.
- Fixed leader totem resurrection handling and feedback.
- UI, message and sound polish across shared menus.

## v3.3.0

- Consolidated all feature config into `config.yml` and removed split config files.
- Fixed clan colour rendering on scoreboard.
- Limited clan creation to the three configured clans/leaders.
- Added `/clanglobal delete <clan>` for staff cleanup.
- Added persistent NPC system with bound actions (`/ah`, `/orders`, clan RTP, commands, console commands).

## v3.2.0

- **Commands**:
  - Removed the `commands:` block from `plugin.yml`; commands now register through Paper's
    `BasicCommand` API. This fixes console commands with spaces, e.g. `fs reload`, and removes
    the duplicate no-argument node that blocked console arguments.
  - Removed `/npc` and the Citizens NPC module. Removed legacy `/area` messages and permissions.
  - Fixed command aliases in code; `/fsreload` remains an alias of `/corereload`.
- **Config files**:
  - Split large feature settings into `clans.yml`, `dimensions.yml`, `lobby.yml`, `chat.yml`,
    `combat.yml`, `borders.yml` and `performance.yml`. Old values are copied from `config.yml`
    once when the new file is created.
  - Added `colours.yml` with 36 named colours and hex codes, expanded clan colour choices.
  - Added `docs/CONFIGURATION.md` with every file, key, command, permission and troubleshooting note.
- **Persistence**:
  - Clan capitals are stored in the new `clan_capitals` table instead of `config.yml`.
  - Lobby spawn is stored in the new `lobby_spawn` table instead of `config.yml`.
  - Old config values for capitals and lobby spawn are moved to the database once.
- **Lobby**:
  - Added staff bypass configuration: `lobby.bypass.permission` and per-action
    `lobby.bypass.staff.*` toggles for PvP, damage, hunger, block break/place and item drop.
- **Clans and /rtp**:
  - `/rtp` now falls back to the player's current dimension when no clan dimension is assigned;
    `clans.rtp.enabled` and `clans.rtp.require-clan` are configurable.
  - Dimension clan leaders may be left empty to use the server Leader from `roles.yml`, so the
    clan selection UI opens out of the box.
  - After selecting a clan, a confirmation menu asks whether to teleport to the clan capital or
    stay in the lobby.
- **Sounds**:
  - Menu click, confirm, teleport and staff alert sounds now respect the player sound setting.
  - Added global `sounds.yml -> enabled` switch.
- **Scoreboard**:
  - Updated `scoreboard.yml` and added placeholders `{clan}`, `{clan_tag}`, `{rank}`,
    `{dimension}`, `{war}`, `{world}` and `{max_players}`.
- **Upgrade safety**:
  - Config files are created only when missing. Existing values, unknown user keys and comments are kept.
  - New default keys are added to old config and message files without replacing existing values.
  - Feature-file migration copies old `config.yml` values onto bundled defaults, keeping new defaults.
  - Config writes use a validated temporary file and replace the target only after success; on failure the original file stays unchanged and a warning is logged.
  - Old SQLite files in `plugins/FracturedSMP/` are copied to the server folder instead of moved; the original files stay as a backup and existing destination files are never overwritten.
  - Schema setup stays additive and keeps existing rows.
- **Fix checks**:
  - `/fs reload` and module reload keep all command registrations.
  - `TEST.md` rewritten as a short focused checklist.


## v3.0.4

- **Bug fixes**:
  - Fixed deadlock between ClanModule and StorageProvider by using ConcurrentHashMap for clans and playerClans
  - Fixed RaceCondition in ClanModule async load/save with snapshot fields on main thread
  - Fixed RateLimiter preventing staff rate-limit bypass (pay, tpa, chat, auction, msg, reply)
  - Fixed Arena name resolution: Areas now accept full token names (e.g. `/area create lobby 1 lobby`)
  - Fixed Enumeral dead config keys (`warps.page-size`, `warps.max-name-length`, `orders.page-size`, `allow-nested-names`, `servercontrol.maintenance.kick-message`, `servercontrol.tps-warning`, `servercontrol.mspt-warning`)
  - Fixed MySQL schema migration to respect stored version and ignore duplicate-column errors
  - Fixed MailboxService claim-and-deliver deadlock with per-item claiming guard and transaction validation
  - Fixed Homes tab-completion cache dedupe with ConcurrentHashMap.newKeySet and rememberHome/forgetHome
  - Fixed HomeService.delete using storage.transaction instead of storage.query
  - Fixed SecurityMonitor reportHighValue null-beneficiary NPE and PlayerQuitEvent cleanup
  - Fixed ConfigManager not exposing MySQL SSL and publicKeyRetrieval settings
  - Fixed SchemaInitializer logging to console instead of Logger (compiler warning)
  - Fixed RoleService RoleConfig thread safety (volatile immutable snapshots, synchronized reload)

- **Security**:
  - Staff rate-limit bypass now honored by SettingsModule (/msg, /reply, /tpa), EconomyModule (/pay), ShardsModule (/shards pay), AuctionHouseModule (/ah sell, cancel), and CommandService base
  - Public chat now rate-limited in its own bucket (security.rate-limit.chat); /msg and /reply use exclusive msg bucket
  - SecurityMonitor alerts still run on main thread; EventBus.publish ensures dispatcher runs on main thread

- **Database**:
  - MySQL TLS configurable via storage.mysql.ssl (default false) and storage.mysql.allow-public-key-retrieval (default true)
  - MySQL URL builder uses sslMode=REQUIRED and forced public-key-retrieval=false when TLS enabled
  - SchemaInitializer version-gated migrations; reads version from schema_meta table and only runs once

- **Testing**:
  - Added SchemaInitializerTest for idempotent migration and version-gated re-initialization
  - Added AreaServiceTest for multiword area names and case-insensitive set operations
  - Added WarpServiceTest for create/list/find/delete case insensitivity
  - Added HomeServiceTest for limit/limit-update and delete_slot behavior
  - Added AuthServiceTest for register/load/verify/duplicate key handling
  - Added TextTest for area name validation and sanitizer
  - Added RateLimiterTest for limit enforcement and window recovery

- **Documentation**:
  - Updated README.md: added Authentication feature, auth commands, auth module switch, removed Server Shop, version refs to 3.0.4, clarified MySQL routing support
  - Updated test.md to v3.0.4 expectations (areas multiword naming, clan permissions, mail room outage, auth async, rate limits, war outcome persistence)
  - Updated CHANGELOG.md with full 3.0.4 release notes

## v3.0.3

- Fixed command dispatch so commands with arguments execute instead of printing usage.
- Cleared module error state when a module is disabled.
- Applied code formatting.

## v3.0.2

- Shard amounts are now parsed as whole numbers; `/shards pay|give|take|set` no longer multiply by 100.
- Unauthenticated players can no longer break/place blocks, attack, drop items, or use inventory.
- MySQL reserved column `key` is quoted; maintenance state loads and saves on MySQL.
- MySQL provider creates the database before opening the connection pool.
- Auction/order status transitions are now status-first with affected-row checks to prevent double refunds.
- Expired auction listings are rejected at buy time.
- Auth sessions no longer expire every 5 minutes while online; lockout persists across quit/rejoin.
- Warp refunds now fire on quit and shutdown.
- Security monitor only alerts on credits, not spending.
- NPC commands null-check entities and use a click cooldown; NPCs are no longer destroyed on disable.
- Mailbox validates stored items before deleting the row.
- SQLite now supports true in-memory mode.
- MySQL schema migration now includes kills/deaths columns.
- Teleport warmup now uses module-specific config keys.
- Economy notifications run on the main thread.
- Updated `report.md` with remediation status.

## v3.0.1

- Role system: `roles.yml` only lists the single leader and admins. Every other player is a member automatically and needs no entry. `/role add <player> leader` fails when another leader already exists; `/role remove` deletes the name instead of writing it under member.
- Clan wars: removed `/clan war accept`. War declarations are now accepted in the new `/clanwars` GUI, which lists active wars and pending declarations with both clan leaders, scores and time left.
- Clan wars now play sounds: declaration, war start, victory, defeat and draw. The surrendering clan hears the defeat sound; the other clan hears victory.
- `TEST.md` updated for v3.0.1.

## v3.0.0

- New role system: only three roles (`leader`, `admin`, `member`), controlled by player names in `roles.yml`, synced to the database on startup, join and reload. `/role add|remove` also writes `roles.yml`.
- New nametag module: role icon, colour, prefix and suffix above players' heads and in the tab list.
- New area module: select areas with the enchanted **Area Shard** (custom item with the Boundary Vision custom enchantment); lobby areas block damage, fall damage, hunger, PvP/hits, block place/break and item drops; world areas use normal Minecraft rules; areas persist in the database.
- Clan wars: `/clan war declare|accept|status|surrender`, kill scoring, first-to-N wins, time limit, persistence in `clan_wars`.
- New `/fs` admin CLI (alias `/fractured`) for console and in game: status, version, reload, modules/module enable/disable, maintenance, areas, roles, storage, broadcast, with tab completion.
- New staff commands with completion and permissions: `/tp`, `/tphere`, `/fly`, `/heal`, `/feed`; improved `/gm <mode> [player]` completion.
- Tab completion added across economy, warps, homes, settings, messages, teleport requests, staff commands, roles, clan wars and areas.
- Staff and operator commands are hidden from player command lists and tab completion (permission-based).
- Clearer console output: startup banner, `[OK]`/`[WARN]`/`[ERROR]` tags, module failure summary, stack traces only with `debug: true`.
- SQLite database now defaults to `fracturedsmp/fracturedsmp.db` in the server folder (outside `plugins/`); old databases are moved automatically once.
- Performance: areas use in-memory bounds checks, nametags are event-driven, no per-tick scans added.
- Rewrote `TEST.md` with troubleshooting; removed `ClanTest.md`.

All notable changes to FracturedSMP are documented here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2.0.3] - 2026-12-17

### Fixed

- Multi-word subcommands (`/team bank balance`, `/team home sethome`) now dispatch and tab-complete.
- Permissions: OP/owner bypass, role fallbacks, public player nodes, `rolelist`/`unfreeze` declarations.
- Teams: case-preserving names, one-argument invites with accept/deny, leader transfer, bank ledger
  flow with 80% withdraw cap, and homes/warps/bank kept on leave.
- Playtime now persists across restarts.
- `/tps`, `/mspt` and `/modules` work for normal players and `/corereload` is registered.
- Staff menu missing item keys and refresh lifecycle.
- `/eco balance <player>` and public `/rolelist`.

### Changed

- `/ah` opens all active listings, most expensive first; `/ah search` matches every word in an
  item name. Category browsing removed. Any held item can be listed.
- Chat rendering is configurable (`settings.chat-format`, team/role/message colors, per-player
  `custom-chat` overrides).
- All runtime SQL is portable between SQLite and MySQL (no `ON CONFLICT`, `COLLATE NOCASE` or
  `INSERT OR REPLACE`), and the MySQL schema initializes cleanly.

## [1.0.0] - 2026-12-13

### Added

- Modular Paper 1.21.11 plugin with per-server module switches in `config.yml`.
- Economy module: cent-accurate balances, `/balance`, `/pay`, `/baltop`, audited `/eco`.
- Auction house: listings, category browsing, search, confirmation purchases, listing fees,
  expiry sweeps and mailbox delivery.
- Configurable server shop with buy/sell prices, finite stock, price history and atomic stock
  updates.
- Escrowed buy orders with create, fill, cancel and expiry refunds.
- Public warps with cost, cooldown, warmup, create/delete and a browser menu.
- Player homes with permission-based limits, teleport warmup and delete confirmation.
- Kits loaded from `kits.yml` with cooldown, cost, permission, one-time flag, items and
  enchantments.
- Shards currency with safe transfers and audited admin give/take/set.
- Per-player scoreboard capped at one update per second with changed-line-only updates.
- Player settings menu, private messages, reply, TPA requests, chat formatting and chat filtering.
- Owner/Admin/Mod/Helper roles stored in the database, additive permission resolution,
  `roles.yml` permission sets and optional LuckPerms union.
- Staff control panel: freeze, vanish, gamemode cycling, broadcast, TPS/MSPT, lag report and
  maintenance mode.
- Disabled `realshop` module skeleton with no payment or item-granting code.
- Security layer: ledger with correlation ids, transaction audit rows, per-player rate limits,
  audit log, high-value/spike/suspicious-item alerts, freeze command gating, input sanitization
  and confirmation GUIs.
- Durable mailbox for auction, order, shop and kit deliveries.
- SQLite storage with WAL, idempotent schema creation, serialized worker access and a hard-failure
  MySQL stub.
- Default `config.yml`, `messages.yml`, `sounds.yml`, `roles.yml`, `modules.yml`, `kits.yml` and
  `shop.yml`.
- Unit tests for economy math, money parsing, role/permission resolution, home limits and auction
  expiry.
- Gradle build with Spotless, Checkstyle, JUnit 5 and a shaded production jar.
- GitHub Actions build workflow with release-jar attachment on `v*` tags.
- README, Keep a Changelog, proprietary LICENSE and `docs/DECISIONS.md` / `docs/PERFORMANCE.md`.

### Security

- Prices and balances are resolved server-side; client input is never trusted.
- Balance mutations are constrained by `CHECK` constraints and serialized inside storage
  transactions.
- Staff commands are hidden from tab completion and checked against the central permission
  registry.
- `.env.example` documents secret names without committing values.

### Known limitations

- MySQL storage is a hard-failure stub; SQLite is the supported backend.
- The real-money shop is a disabled skeleton and cannot process payments.
- `/lagreport` is a point-in-time diagnostic report, not a profiler; Paper no longer ships
  Timings, so deep profiling uses spark.
- The plugin targets Paper 1.21.11.
