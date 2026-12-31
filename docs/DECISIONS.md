# Architecture Decisions

This document records the architectural decisions made for FracturedSMP v2.0.0.

## Storage Backend

### Decision: SQLite default, MySQL fully implemented in v2.0.0

SQLite remains the default and supported backend. It uses a single serialized connection on a dedicated worker thread, which removes SQLITE_BUSY contention and keeps writes ordered.

MySQL storage (`storage.type: mysql`) is now fully implemented via `MySqlStorageProvider`, backed by a HikariCP connection pool (8 max connections, 2 minimum). All JDBC work runs on a fixed 4-thread executor; callers receive `CompletableFuture` results and never block the server thread.

Schema is shared between backends where possible, with backend-specific upsert syntax (`ON CONFLICT` for SQLite, `ON DUPLICATE KEY UPDATE` for MySQL) handled at the module layer.

## Module Architecture

### Decision: Single Gradle project, runtime-toggleable modules

The plugin remains a single Gradle project producing one shaded jar. Modules are toggleable at runtime via `config.yml` → `modules.<id>.enabled`, not via Gradle subprojects. This keeps the jar lightweight and avoids cross-module Gradle coupling.

Modules register commands tagged with their `moduleId`; the central dispatcher gates commands when their module is disabled.

### Decision: Teams module added

The `teams` module (id: `teams`) provides team creation, listing, inviting, and leaving. Teams are persisted to the `teams` table. Team chat prefixes appear on the scoreboard and in chat name highlighting.

## Citizens NPC Integration (Removed in v3.2.0)

The `/npc` command and Citizens module were removed on request. The plugin no longer depends on
Citizens. Do not re-add `/npc` or `fractured.npc.*` permissions.

## Boss Bars and Holograms

### Decision: Built-in services, no external dependency

`BossBarService` manages per-player boss bars (Paper `BossBar` API). `HologramService` uses invisible, marker armor stands for floating text. Both are in `com.fracturedsmp.core.effect` and require no external plugins.

## Chat Name Highlighting

### Decision: Role-tier MiniMessage colors in chat

Player names in chat are colored by their highest-priority role:
- OWNER → dark_red
- ADMIN → red
- MOD → gold
- HELPER → green
- default → white

This replaces the legacy section-sign color codes previously returned by `ConfigManager.formatRoleColor()` for chat display.

## Glow Effects

### Decision: ItemBuilder.glow() + GuiItems.glowItem() + GuiTheme.navigationGlow()

`ItemBuilder.glow()` was already present (UNBREAKING enchant + HIDE_ENCHANTS flag). `GuiItems.glowItem()` and `GuiTheme.navigationGlow()` expose it for shop navigation and page controls, making navigation buttons glow with an enchanted glint.

## Optional-Plugin Shims

### Decision: optionalPlugins config section + ConfigManager shim

`config.yml` has an `optionalPlugins.enabled` list (default: citizens, dynmap, essentialsx). `ConfigManager.optionalPluginEnabled(String)` and `ConfigManager.optionalPlugins()` provide runtime checks. Startup logs which optional plugins are present.

## Performance Monitoring and MSPT Guardrails

### Decision: TimingRegistry + lagreport

`TimingRegistry` records command execution nanoseconds. `/lagreport` dumps TPS, MSPT, memory, chunks, storage health, module statuses, pending scheduler tasks by plugin, and timing snapshots. No in-game alert broadcast is implemented yet; the threshold-based alert is deferred post-v2.0.0.

## Public API JAR

### Decision: Deferred post-v2.0.0

Extracting `com.fracturedsmp.api` into a separate artifact proved too entangled due to cross-module dependencies. Deferred to a future release. Key interfaces (`StorageProvider`, `LedgerService`, `RoleService`, `EconomyService`, `ModuleInfo`) remain documented here for in-house use.

## Dropped from v2.0.0 Scope

- AFK area
- Shards-related features beyond the existing shards module
- Hoverboards (replaced by boss bars + holograms)
- Full animations/particle system (minimal teleport countdowns only)
- Real-time staff panel beyond basic GUI (enhanced StaffMenu with live TPS/MSPT)

## v2.0.3: SQL Portability

### Decision: no SQLite-only SQL in runtime code

Every runtime statement works on both SQLite and MySQL: portable upserts are update-then-insert
or existence-check-then-insert, and case-insensitive lookups use `LOWER(column) = LOWER(?)`
instead of `COLLATE NOCASE`. The MySQL schema keeps its own DDL; MySQL has no
`CREATE INDEX IF NOT EXISTS`, so duplicate index names (error 1061) are ignored.

## v2.0.3: Auction House

### Decision: one global browser, no category screen

`/ah` opens all active listings ordered by price descending. `/ah search` matches each word of
the query against the item name, so partial names work. Any held item can be listed. The
`category` column remains in the schema for compatibility but is no longer filtered or shown.

## v2.0.3: Team Invites

### Decision: invite by player only, accept/deny with buttons

`/team invite <player>` resolves the inviter's team automatically and stores a pending invite
with an expiry. Invitees accept or deny from chat buttons or `/team accept|deny [team]`. A
leader leaving transfers leadership to the first remaining member, and the team row keeps its
bank, homes and warps.

## v2.0.3: Playtime

### Decision: persist accumulated playtime per session

Playtime is tracked in memory per online player and flushed to `players.playtime_seconds` on
a 60-second timer and at shutdown, so it survives restarts.

## v3.9.7: Current state notes

- Config is split into `config.yml` plus `kits.yml`, `auth.yml`, `lobby.yml`, `scoreboard.yml`, `clans.yml`, `dimensions.yml`, and `sell.yml`.
- `modules.yml`, `colours.yml` and `lobbybeautify.yml` are obsolete and removed automatically with backups; legacy `lobbybeautify` config sections are also stripped with a backup.
- The sell module has no confirmation system. Priced items are sold when the sell GUI closes.
- `/home` with no name opens the homes menu.
- Version is 3.9.9 and targets Paper 1.21.11.

## v3.9.7: Safe YAML persistence

### Decision: schema-versioned YAML with merge-only defaults, backups and atomic writes

Each config and GUI YAML file carries `config-version`. On load the plugin validates YAML strictly
before applying or saving it, runs ordered schema migrations, merges only missing default keys,
and keeps all user values, unknown keys and comments. Existing files are backed up into
`backups/` (GUI files in `backups/GUI/`) with their original name and timestamp before
migrations/updates; writes go to a validated temporary file and are atomically moved into place.
Invalid or newer-version files are left untouched and reported.

### Decision: split-file ownership

Active feature files (`kits.yml`, `auth.yml`, `lobby.yml`, `scoreboard.yml`, `clans.yml`,
`dimensions.yml`, `sell.yml`) own their sections and are never migrated back into `config.yml`.
Only obsolete single-section files are merged into `config.yml`, and legacy sections still inside
`config.yml` are moved once into their split file.

### Decision: configurable GUI layouts over hardcoded items

Menus read title, size, frame/filler and buttons from `GUI/*.yml` through `GuiLayout`/`GuiTheme`
with safe fallbacks. Buttons support slot (including relative negative slots), material, name,
lore and enabled flags; navigation and pagination share the same helpers. Invalid values fall
back safely and never crash menu opening.

### Decision: one central sound profile

All plugin sounds go through `SoundProfile` (configured at `config.yml -> sounds`). Identifiers
are validated with per-event fallback keys, volume/pitch are clamped, and per-event/global/
per-player switches are honoured. Event code should call `FeedbackService`/`SoundProfile` rather
than playing ad-hoc sounds.
