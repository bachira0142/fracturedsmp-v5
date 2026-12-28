# FracturedSMP Code Audit Report

- **Date:** 2026-12-25
- **Scope:** `src/main/java`, `src/main/resources`, `src/test/java`, build files, and top-level docs.
- **Method:** Static review of the codebase plus targeted searches for SQL, concurrency, config keys, permissions, and item/economy flows. Build and tests were attempted but could not run (see "Verification limits").
- **Rule followed:** No production code was changed. This report only documents findings.

---

## Verification limits

- The environment has only Java 25 (`/home/vsad/Assets/Development/jdk-25.0.5.1+2`). The project targets Java 21 (Paper 1.21.11).
- `./gradlew test --offline --console=plain` failed with `BUILD FAILED` and:
  `java.lang.IllegalArgumentException: 25.0.5.1` at `org.jetbrains.kotlin.com.intellij.util.lang.JavaVersion.parse`.
- Because of this, nothing in this report was confirmed by running the plugin or the test suite. All findings come from reading the code and config.
- A JDK 21 install is needed to compile and run the tests.

---

## Summary of findings

| # | Severity | Area | Issue |
|---|----------|------|-------|
| 1 | Critical | Shards | Shard inputs are parsed with money helpers, so values are multiplied by 100 |
| 2 | Critical | Auth | Unauthenticated, frozen players can still break/place blocks, attack, drop items, and use inventory |
| 3 | Critical | Server control | MySQL queries use reserved column `key` without backticks; maintenance load/save fails on MySQL |
| 4 | Critical | MySQL | First run against a missing database fails: connection is opened before `CREATE DATABASE` |
| 5 | Critical | Orders/Auction | Refunds/credits are written before status update, with no affected-row check -> double refunds/lost updates under concurrency on MySQL |
| 6 | High | Auth | PBKDF2 hash and verify run on the main server thread |
| 7 | High | Auth | Login sessions expire while online every 5 minutes; lockout is cleared on quit |
| 8 | High | Warps/Teleport | Warp refund is skipped when a player quits during chunk load; shutdown cancels are not refunded |
| 9 | High | Auction | Expired listing can still be bought if the expiry sweep has not run |
| 10 | High | Orders/Auction | Items are removed before async creation/validation; synchronous failures can lose items; restore to offline player loses items |
| 11 | High | Clan/Settings | Mutable clan and role data are read on async threads while main thread mutates them |
| 12 | High | Security monitor | All money movement is treated as a gain; spending triggers high-value/spike alerts |
| 13 | High | NPC | NPC commands are memory-only and NPCs are destroyed on disable; null entity NPE risk |
| 14 | Medium | Permissions | Granular clan permissions in `plugin.yml`/`PermissionNodes` are never enforced |
| 15 | Medium | Kits | Cooldown/usage check-then-act race on MySQL can allow double claims |
| 16 | Medium | Areas/Roles/Clans | Main thread blocks with `.join()` on DB operations at startup and `/corereload` |
| 17 | Medium | Persistence | Async saves are fire-and-forget; in-memory state changes before DB write with no rollback |
| 18 | Medium | Player data | Shutdown flush misses pending playtime; playtime flush failures lose pending delta |
| 19 | Medium | Auth | Register/login race on missing record; load failure on join leaves unauthenticated player with no prompt |
| 20 | Medium | Freeze | Frozen players can still break blocks, attack, and interact |
| 21 | Medium | Mailbox | Claim deletes row before inventory delivery; delivery failure loses item |
| 22 | Medium | SQLite/tests | `:memory:` path is converted to a real file by `SQLiteStorageProvider`; tracked `:memory`/`:memory:`/`memory:` files in git |
| 23 | Medium | Tests | Tests are superficial; several pass `null` plugin; named integration tests do not start the plugin |
| 24 | Medium | Security | MySQL uses `useSSL=false&allowPublicKeyRetrieval=true` |
| 25 | Medium | Config | Freeze allowlist has `mail` but mailbox command is `mailbox`; unused/changed config keys |
| 26 | Low | Schema | Migrations run every startup and log warnings for already-applied columns; MySQL misses kills/deaths migration |
| 27 | Low | Homes | Duplicate tab-complete names after home update; menu sends "teleporting" on success |
| 28 | Low | Warps | Warp name cache not updated after create; menu click sends "teleporting" before teleport succeeds |
| 29 | Low | Scoreboard | All lines are re-rendered every second for every player; pending tasks can run after disable |
| 30 | Low | Teleport | Warp warmup config ignored; `TeleportWarmup` always reads homes config |
| 31 | Low | Economy | `Bukkit.getPlayer` called from storage callback thread |
| 32 | Low | Queries | `LOWER(name)` lookup defeats index; auction browse sort/search has no supporting index |
| 33 | Low | Repo | Unused classes/services and committed session/scratch files |
| 34 | Low | Clans | Invites map can grow without expiry; pending war/invite edge cases |
| 35 | Low | Areas | Area cache is mutated before async persistence; failures leave UI and DB out of sync |

---

## Critical findings

### 1. Shard inputs are multiplied by 100

**Location:** `src/main/java/com/fracturedsmp/modules/shards/ShardsModule.java:82`, `:151-152`

**Evidence:**
- `ShardsModule` parses counts with `Money.requirePositiveCents(...)` and `Money.requireNonNegativeCents(...)`.
- Those helpers convert a decimal money string to cents (multiply by 100).
- Example: `/shards pay Steve 10` becomes `1000` shards. `/shards give Steve 10` gives `1000`.

**Impact:** Every player-facing shard command gives or takes 100x the requested amount. Economy is corrupted; this affects `pay`, `give`, `take`, and `set`.

**Fix:** Add integer parsing for shard counts (for example a `parseShardAmount` helper that only accepts whole numbers and limits the maximum), or use `BigDecimal` with scale 0. Add tests with inputs like `1`, `10`, `0`, negative, and `1.5`.

**Severity:** Critical.

### 2. Unauthenticated players can still grief and attack

**Location:** `src/main/java/com/fracturedsmp/modules/auth/AuthModule.java:172-225`

**Evidence:**
- `AuthModule` cancels movement, commands, chat, interact, self-damage, and item pickup while a player is not authenticated.
- It has no listener for `BlockBreakEvent`, `BlockPlaceEvent`, `EntityDamageByEntityEvent` (player as attacker), `PlayerDropItemEvent`, inventory clicks, or item use/consume.
- An unauthenticated player is frozen in place but can still reach blocks and entities next to them and can rearrange/drop inventory items.

**Impact:** A new or unauthenticated player can break and place blocks around the spawn/auth area, attack nearby players or entities, and move items before logging in. This defeats the auth gate as a protection and can cause griefing or item loss.

**Fix:** While unauthenticated, cancel all world and inventory actions: block break/place, outgoing and incoming damage, projectiles, item drop, inventory click/drag, item consume, and entity interaction. Also teleport unauthenticated players to a safe spawn and keep them in Adventure mode or an isolated auth area until login succeeds.

**Severity:** Critical.

### 3. MySQL reserved column `key` is unquoted in `ServerControlModule`

**Location:** `src/main/java/com/fracturedsmp/modules/servercontrol/ServerControlModule.java:214`, `:692`, `:699`

**Evidence:**
- `SELECT value FROM server_state WHERE key = 'maintenance'`
- `UPDATE server_state SET value = ? WHERE key = 'maintenance'`
- `INSERT INTO server_state (key, value) VALUES ('maintenance', ?)`
- `key` is a reserved word in MySQL. The schema creation and `SchemaInitializer.writeVersion` quote it with backticks, but these three queries do not.

**Impact:** On MySQL, maintenance state cannot be loaded or saved. Startup throws SQL errors; toggle commands fail. SQLite accepts `key` unquoted, so SQLite tests do not reveal this.

**Fix:** Quote the identifier as `` `key` `` in every query (or rename the column to `state_key` in a migration).

**Severity:** Critical.

### 4. MySQL provider connects before creating the database

**Location:** `src/main/java/com/fracturedsmp/storage/MySqlStorageProvider.java:33-62`

**Evidence:**
- The JDBC URL includes the target database name.
- `getConnection()` is called before `CREATE DATABASE IF NOT EXISTS`.
- HikariCP is created in the constructor and fails fast when the database is missing.

**Impact:** A first run on a fresh MySQL server fails. The code that creates the database is never reached.

**Fix:** Connect to the MySQL server without a database name first, run `CREATE DATABASE IF NOT EXISTS`, then create the pool against the database. Add an integration check with a missing database.

**Severity:** Critical.

### 5. Auction/order refunds can be duplicated or lost under concurrent writes

**Location:** `src/main/java/com/fracturedsmp/modules/orders/OrdersService.java:221-231`, `:294-318`, `:341-360`; `src/main/java/com/fracturedsmp/modules/auction/AuctionService.java:280-290`, `:353-385`

**Evidence:**
- `OrdersService.cancel` credits escrow, then runs `UPDATE ... WHERE id = ? AND status = 'ACTIVE'`; it does not check that one row changed before returning success.
- `OrdersService.expireDue` credits escrow and inserts a mailbox/refund entry, then updates status without checking the row count.
- `AuctionService.expireDue` and `buy` update rows with status conditions, but some paths do not assert affected rows; expiry and buy can run in separate SQLite/MySQL workers.
- MySQL has multiple worker threads and a connection pool, so two operations can interleave. SQLite serializes through one worker, but separate plugin instances or manual DB changes are not protected.

**Impact:** A seller can receive the refund twice (for example cancel and expiry race), or a buyer/seller can lose money if a status update affects zero rows while money was already moved. MySQL behavior is not covered by the SQLite tests.

**Fix:** Inside the transaction, update the status first and verify `executeUpdate() == 1`; only then credit the ledger/escrow. For reads used in mutations, add `SELECT ... FOR UPDATE` on MySQL or a compare-and-set status transition. Add concurrency tests against MySQL.

**Severity:** Critical.

---

## High-severity findings

### 6. Password hashing blocks the main thread

**Location:** `src/main/java/com/fracturedsmp/modules/auth/AuthService.java:60`, `:98`; `src/main/java/com/fracturedsmp/modules/auth/AuthModule.java` login/register handlers

**Evidence:**
- `AuthService.register` calls the PBKDF2 hash method synchronously before the async storage call.
- `AuthService.verify` performs PBKDF2 verification synchronously.
- `AuthModule` calls both from command handlers, which run on the main server thread.
- PBKDF2 with the default iteration count is deliberately expensive (tens to hundreds of milliseconds per attempt).

**Impact:** Login/register freezes the server tick. A few players authenticating at the same time can cause visible lag. Malicious repeated attempts can act as a cheap DoS (rate limiting helps but does not remove the first-attempt cost).

**Fix:** Run hash and verify on a bounded async executor (not the storage worker if possible), then continue on the main thread. Keep rate limiting and add a per-tick concurrency cap.

**Severity:** High.

### 7. Auth sessions expire online every 5 minutes; lockout resets on quit

**Location:** `src/main/java/com/fracturedsmp/modules/auth/AuthModule.java:167-168` and session checks/ticker; `src/main/resources/auth.yml:4-5`

**Evidence:**
- `isAuthenticated` rejects a session after `session-timeout-minutes` (default 5) even while the player stays online.
- A scheduled reminder runs every 5 seconds and prompts re-login after expiry.
- `onQuit` removes the player's attempt/lockout entries.

**Impact:** Players must log in again every 5 minutes while playing. Worse, a brute-force attacker can quit and rejoin to clear the failed-attempt lockout.

**Fix:** Distinguish idle timeout from absolute session lifetime. For online players, refresh activity time on actions or expire only on reconnect/IP change. Persist attempts and lockout in memory keyed by UUID/IP for a fixed window and do not clear on quit.

**Severity:** High.

### 8. Warp refunds are skipped on quit or shutdown

**Location:** `src/main/java/com/fracturedsmp/core/teleport/TeleportService.java:113-135`, `:197-200`, `:286`; `src/main/java/com/fracturedsmp/modules/warps/WarpsModule.java:311`, `:355`

**Evidence:**
- After `getChunkAtAsync`, the callback checks `if (!player.isOnline() || !plugin.isEnabled()) return;` before `validateAndStart`, so `onCancel` is never called.
- `WarpsModule` refund logic excludes `CancelReason.SHUTDOWN`.
- `TeleportService.cancelAll()` cancels with `SHUTDOWN` on disable.

**Impact:** A player who pays for a warp and disconnects during chunk load does not get a refund. Players online when the server stops do not get refunded, even though the paid warp never completes.

**Fix:** Ensure every started paid warp has a terminal path that calls `onCancel` or `onSuccess` exactly once. Call `onCancel(QUIT)` when the player is offline during chunk load. Refund on `SHUTDOWN` unless a teleport actually completed.

**Severity:** High.

### 9. Expired auction listing can still be bought before the sweep runs

**Location:** `src/main/java/com/fracturedsmp/modules/auction/AuctionService.java:336` (buy lookup), `:353-385` (expiry sweep)

**Evidence:**
- The buy lookup selects `WHERE id = ? AND status = 'ACTIVE'` and does not compare `expires_at` to the current time.
- Expired listings become unbuyable only when the periodic sweep runs (every 60s by default, minimum 30s).

**Impact:** A player can buy an expired listing in the gap between expiry and sweep. The item/economy state may then conflict with the expiry path, and duplicate auction/expiry races can occur.

**Fix:** In the buy transaction, reject if `expires_at <= now` and expire the row atomically. Do the same for order fill: check `expires_at > now` before filling.

**Severity:** High.

### 10. Item loss windows in auction and order creation/restore

**Location:** `src/main/java/com/fracturedsmp/modules/auction/AuctionHouseModule.java:92-106`, `:167`; `src/main/java/com/fracturedsmp/modules/orders/OrdersModule.java:95-103`, `:203`; `src/main/java/com/fracturedsmp/modules/auction/AuctionService.java:160`; `src/main/java/com/fracturedsmp/modules/orders/OrdersService.java:128`

**Evidence:**
- The main-hand item is cleared before the async service call.
- `ItemSerializer.serialize(item)` and policy checks run synchronously inside the service method before the async storage transaction; if they throw, the item is never restored.
- Failure callbacks restore to `player.getInventory()` even if the player has since disconnected. Offline `Player` inventory changes are not saved.
- `restore`/`returnItem` do not check `isOnline()` before adding to inventory.

**Impact:** Items can be lost on a serialization exception, a plugin error, or a player quit during the async operation. This is a dupe/loss class bug in the core economy.

**Fix:** Serialize and validate the item on the main thread before removing it. If serialization fails, stop before touching the inventory. In failure callbacks, check `isOnline()`; if offline or the inventory is full, enqueue to mailbox in the same durable path. Consider a durable "pending listing" record before removing the item.

**Severity:** High.

### 11. Async reads of mutable clan/role/config state

**Location:** `src/main/java/com/fracturedsmp/modules/clans/ClanModule.java:1294-1343`; `src/main/java/com/fracturedsmp/modules/settings/SettingsModule.java:316-410`; `src/main/java/com/fracturedsmp/core/role/RoleConfig.java`; `src/main/java/com/fracturedsmp/core/role/RoleService.java`

**Evidence:**
- `ClanModule` uses plain `HashMap`s for `playerClans`, `clans`, and `invites`. `SettingsModule.onChat` is async (`AsyncChatEvent`) and calls `getPlayerClan`, reading these maps from a non-main thread while the main thread can add/remove clans.
- `saveClan` serializes `members`/`ranks` on the storage thread while the main thread can mutate the same lists/maps.
- `RoleConfig` reload/assign mutates `definitions`, `configuredPlayers`, and `YamlConfiguration` on the main thread while `RoleService.load` reads them from an async thread.

**Impact:** Data races can cause `ConcurrentModificationException`, wrong clan/role display in chat, lost saves, or corrupted role assignments.

**Fix:** Use immutable snapshots for async reads and saves (copy lists/maps before scheduling). Keep mutable maps main-thread-only or use concurrent structures with atomic updates. Synchronize or snapshot role config reloads. Move chat rendering config lookups to a precomputed immutable view.

**Severity:** High.

### 12. Security monitor treats all money movement as a gain

**Location:** `src/main/java/com/fracturedsmp/core/security/SecurityMonitor.java:61-115`; `src/main/java/com/fracturedsmp/economy/EconomyService.java:232-238`, `:394`

**Evidence:**
- `LedgerService.Change` stores a positive amount for both debits and credits.
- `onTransaction` skips only `amount <= 0`, then computes `beneficiary = target != null ? target : actor` and adds the positive amount to `recentGains`.
- Debits (payments, auction fees, order escrow) publish with `target = null`, so the actor is treated as the beneficiary.

**Impact:** High-value and balance-spike alerts fire for players who spend money. Real fraud signals are mixed with normal spending, and alert cooldowns can hide actual issues.

**Fix:** Include the direction/change type (`DEBIT`, `CREDIT`, `SET`) and currency delta in the event. Track gains only for credits/sets that increase balance; track high-value debits separately if desired.

**Severity:** High.

### 13. NPC module loses commands on restart and can NPE

**Location:** `src/main/java/com/fracturedsmp/modules/npc/CitizensNPCModule.java`

**Evidence:**
- Commands are stored in an in-memory `npcCommands` map only.
- `onDisable` destroys created NPCs.
- `remove` and `info` call `npc.getEntity()` without a null check; Citizens NPC entities are null when not spawned.
- Right-click dispatch can run on repeated clicks with no cooldown.

**Impact:** Created NPCs and their commands do not survive a restart/reload. Removing or inspecting an unspawned NPC throws a `NullPointerException`. Click spam can execute console commands repeatedly, which is dangerous if the configured command grants items or money.

**Fix:** Persist NPC id/name/command in storage or a config file and register a persistent Citizens trait. Null-check `getEntity()`. Add a per-player cooldown for NPC command dispatch or require a permission.

**Severity:** High.

---

## Medium-severity findings

### 14. Granular clan permissions are declared but not enforced

**Location:** `src/main/java/com/fracturedsmp/core/permission/PermissionNodes.java` (`CLAN_CREATE`, `CLAN_DELETE`, `CLAN_RECRUIT`, `CLAN_RANK`, etc.); `src/main/java/com/fracturedsmp/modules/clans/ClanModule.java:380`, `:465`; `src/main/resources/plugin.yml`

**Evidence:**
- Only two subcommand registrations call `.permission(PermissionNodes.CLAN_USE)`.
- No subcommand checks `CLAN_DELETE`, `CLAN_RECRUIT`, `CLAN_RANK`, `CLAN_SETHOME`, `CLAN_WAR`, etc.
- `plugin.yml` declares these with defaults of `false`, and roles reference some of them.

**Impact:** Permission nodes in `plugin.yml` and the role config are misleading. Anyone with `fractured.clan.use` can reach all subcommands; only the in-code leader/member checks restrict actions. A member may be allowed to create, declare war, or manage invites even when the declared permission is false.

**Fix:** Add permission checks to each subcommand or remove the unused nodes from `plugin.yml`/role config. Add a permission test for each clan subcommand.

**Severity:** Medium.

### 15. Kit cooldown check-then-act race on MySQL

**Location:** `src/main/java/com/fracturedsmp/modules/kits/KitService.java:69-140`

**Evidence:**
- Cooldown is read with `usage(connection, ...)` and then updated/inserted.
- On MySQL, multiple connections can claim the same kit concurrently; the read and write are not protected by row locking or a unique atomic condition.

**Impact:** Two simultaneous `/kit` clicks can both pass the cooldown check and claim items twice.

**Fix:** Lock the `kit_usage` row (`SELECT ... FOR UPDATE`) or use a single conditional upsert (`INSERT ... ON DUPLICATE KEY UPDATE` with a `last_used` check) and verify affected rows.

**Severity:** Medium.

### 16. Main-thread DB blocking with `.join()`

**Location:**
- `src/main/java/com/fracturedsmp/modules/areas/AreaService.java:61`
- `src/main/java/com/fracturedsmp/modules/clans/ClanModule.java:244`
- `src/main/java/com/fracturedsmp/core/role/RoleService.java:269`, `:295`
- `/corereload` paths in `CoreCommands` and `AdminCli`

**Evidence:**
- `AreaService.load` runs on enable and calls `.join()` on storage.
- `ClanModule.load` runs on enable and calls `.join()`.
- `RoleService.syncFromConfig` calls `.join()` and loops `findByName(...).join()` per config name; called at startup and from reload commands.
- The project README claims runtime DB work is off the main thread.

**Impact:** Startup and reload freeze the server while waiting for DB queries, especially on MySQL/network storage. With many configured role names, reload can freeze for seconds.

**Fix:** Load asynchronously during enable using the async scheduler/storage callbacks and enable dependent features after completion, or do the initial load before accepting players. For reload, gather all names in one query instead of `.join()` per name.

**Severity:** Medium.

### 17. Fire-and-forget saves and memory-before-DB mutations

**Location:** `AreaService.java:104-186`; `ClanModule.java` save/delete paths; `ServerControlModule.java:683-706`

**Evidence:**
- `AreaService` updates in-memory maps first and calls `storage.execute(...)` without handling failure.
- `ClanModule` save calls ignore failed futures.
- `ServerControlModule.setMaintenance` sets the static field before the DB update succeeds.
- On failure, the UI and cache show a state that is not persisted.

**Impact:** After a DB error or crash, state is lost or inconsistent between memory and database. Maintenance can appear enabled/disabled in memory while the DB holds the opposite state, causing inconsistent behavior after restart.

**Fix:** Check and log all async save results; roll back memory on failure or write DB first then update memory. Send an error to the actor when persistence fails.

**Severity:** Medium.

### 18. Player playtime may be lost on shutdown or failed flush

**Location:** `src/main/java/com/fracturedsmp/core/player/PlayerService.java:324-395`; `FracturedSMPPlugin.java:195-207`

**Evidence:**
- `flushPlaytimeAll` is scheduled every minute.
- `onDisable` calls `playerService.flushAll()`, which flushes dirty settings only.
- `flushPlaytime` drains pending playtime before the write; if the write fails, the drained delta is not restored (unless `rollbackPlaytime` is used correctly).
- `handleQuit` removes dirty settings after scheduling; if the write fails, the dirty flag is gone.

**Impact:** Up to one minute of playtime per online player can be lost on shutdown. Write failures during play can lose playtime or settings permanently.

**Fix:** Flush playtime in `onDisable` too, before storage closes. Restore drained values on failure. Keep the dirty flag until the future succeeds (or re-mark on failure). Flush player data before closing the storage executor.

**Severity:** Medium.

### 19. Auth join/load failure and register race

**Location:** `src/main/java/com/fracturedsmp/modules/auth/AuthModule.java` onJoin/load callback and register handler

**Evidence:**
- If loading the auth record fails on join, the callback returns without kicking, prompting, or retrying.
- Record existence is checked on the main thread before async registration; a concurrent or failed load can let `/register` hit a unique constraint without a clear message.

**Impact:** A player can stay frozen and unauthenticated with no prompt after a DB error. Registration error messages may be confusing.

**Fix:** On load failure, kick with a clear message or retry with a short timeout. Handle unique-constraint conflicts as "account already exists". Track a per-player loading state so commands wait until load completes.

**Severity:** Medium.

### 20. Freeze only blocks movement and commands

**Location:** `src/main/java/com/fracturedsmp/core/security/FreezeService.java`; `AuthModule` listeners

**Evidence:**
- Freeze listeners cancel movement and command usage.
- Auth blocks chat, interact, damage, pickup, and movement before login.
- The general freeze service does not block block breaking/placing, attacking, dropping, inventory clicks, or item use.

**Impact:** A frozen player can still alter the world or attack players/entities. Staff may assume "frozen" means fully contained.

**Fix:** Add listeners for block break/place, attack, interact, item drop, inventory click, and entity damage (with an explicit allowlist if needed). Or document clearly that freeze only blocks movement and commands.

**Severity:** Medium.

### 21. Mailbox claim deletes before inventory delivery

**Location:** `src/main/java/com/fracturedsmp/core/mailbox/MailboxService.java:160-190`

**Evidence:**
- Claim transaction deletes the mailbox row, then the item is delivered on the main thread.
- If deserialization fails or inventory delivery fails after deletion, the item is gone.
- `deliverOrMail` is unused; failure in the delivery path returns to mailbox only in some branches.

**Impact:** An item can be deleted without being received (data loss), especially with corrupt or changed item metadata.

**Fix:** Mark the row as claimed/pending with a claim id, deliver on the main thread, then finalize deletion; if delivery fails, revert the claim so the player can retry. Serialize/deserialize validation before committing the claim.

**Severity:** Medium.

### 22. `:memory:` path bug and stray tracked database files

**Location:** `src/main/java/com/fracturedsmp/storage/SQLiteStorageProvider.java:36-38`; tests using `Path.of(":memory:")`; `git ls-files` shows tracked `:memory`, `:memory:`, `memory:`

**Evidence:**
- `SQLiteStorageProvider` always uses `databaseFile.toAbsolutePath()`, so `Path.of(":memory:")` becomes `/project/:memory:`, a real file, not an in-memory database.
- Tests passing `:memory:` to the provider create real files in the project root.
- The repository tracks `:memory`, `:memory:`, and `memory:`.

**Impact:** Tests pollute the working tree and may share state across runs; tracked database files can contain local/test data and confuse builds. The provider cannot actually use SQLite in-memory mode.

**Fix:** Treat `:memory:` (and `file:` URLs) specially before `toAbsolutePath`. Use a temp directory in tests. Remove the tracked files from git and add them to `.gitignore`.

**Severity:** Medium.

### 23. Tests are shallow and do not exercise the runtime

**Location:** `src/test/java/com/fracturedsmp/tests/*`; `AuctionIntegrationTest`, `KitsIntegrationTest`, `HomesIntegrationTest`, `StorageIntegrationTest`

**Evidence:**
- Several "integration" tests pass `null` for the plugin and only test enums/ordinals or pure helper functions.
- `StorageIntegrationTest` uses SQLite-only `ON CONFLICT` SQL, so it does not prove portability to MySQL even though runtime SQL must work on MySQL.
- No tests cover auth flows, commands/permissions, clans, areas, warps/teleport refunds, mailbox claims, orders, or MySQL concurrency.
- The test suite currently cannot run under Java 25 (see verification limits).

**Impact:** Most bugs in this report would not be caught by the suite. Passing tests give false confidence.

**Fix:** Add a JDK 21 CI matrix, tests against a real Paper test server or mocks, MySQL integration tests (including concurrency), and tests for economy/item flows using a fake storage provider. Assert behavior, not enum ordinals.

**Severity:** Medium.

### 24. MySQL connection uses insecure TLS options

**Location:** `src/main/java/com/fracturedsmp/storage/MySqlStorageProvider.java:33-39`

**Evidence:** JDBC URL contains `useSSL=false&allowPublicKeyRetrieval=true`.

**Impact:** Database traffic, including ledger and auth data, is unencrypted. Public key retrieval can expose credentials to man-in-the-middle attackers.

**Fix:** Enable TLS by default and require explicit server certificate verification; make insecure options an opt-in for local development only.

**Severity:** Medium.

### 25. Config and permission mismatches

**Location:** `src/main/resources/config.yml`, `src/main/java/com/fracturedsmp/core/config/ConfigManager.java`, `SettingsModule.java`, `WarpsModule.java`

**Evidence:**
- Default freeze allowed command list contains `mail`, but the mailbox command is `/mailbox`; `/mail` is not a registered command.
- `security.rate-limit.chat` is read by `SettingsModule.rateLimit(...)`, but that helper is only called by `/msg` and `/reply` (lines 127 and 155). Public chat (`onChat`) has no rate-limit check. Public chat spam is not limited as documented.
- `security.rate-limit.auction` is configured but no auction listener or command applies it.
- These configured keys are never read in Java code: `warps.page-size`, `warps.max-name-length`, `orders.page-size`, `homes.allow-nested-names`, `servercontrol.maintenance.kick-message`, `servercontrol.tps-warning`, and `servercontrol.mspt-warning`.
- `TeleportWarmup` reads `homes.teleport-warmup-seconds` for all teleports, so `warps.teleport-warmup-seconds` has no effect.

**Impact:** Operators tune config values that do nothing. Players can use `/mailbox` while frozen because the allowlist has `mail`; chat spam protection is absent; warp warmup does not match its config.

**Fix:** Fix the allowlist entry to `mailbox`, wire the chat and auction rate limits, either use or remove dead config keys, and pass the module-specific warmup key to `TeleportWarmup`.

**Severity:** Medium.

---

## Low-severity and code-quality findings

### 26. Schema migrations repeat every startup and differ by dialect

**Location:** `src/main/java/com/fracturedsmp/storage/SchemaInitializer.java:502-525`, `:557-580`

**Evidence:**
- `migrate(...)` runs all `ALTER TABLE` statements on every startup. On fresh databases the columns already exist, so SQLExceptions are caught and logged as warnings.
- MySQL migration adds only `playtime_seconds`; SQLite migration also adds `kills` and `deaths`. Older MySQL databases may miss those columns or fail if expected columns are absent.

**Impact:** Startup log noise hides real migration errors. Schema drift between SQLite and MySQL.

**Fix:** Check `DatabaseMetaData` columns or schema version before running migrations. Add the missing MySQL migrations and make each migration idempotent.

**Severity:** Low.

### 27. Homes cache and menu issues

**Location:** `src/main/java/com/fracturedsmp/modules/homes/HomesModule.java`; `src/main/java/com/fracturedsmp/modules/homes/HomesMenu.java:79-86`

**Evidence:**
- Tab-completion home names are cached in `homeNames`; updating a home can append a duplicate name because the cache list is not deduplicated.
- Deleting a home from the menu does not remove it from `homeNames` (only the command path does).
- `HomesMenu` sends `homes.teleporting` on the success callback; if teleport is immediate or fails, the message may be misleading.

**Impact:** Wrong tab completion and confusing messages.

**Fix:** Rebuild the cache from DB after create/update/delete or use a set. Send the "teleporting" message when the request is accepted, not after success.

**Severity:** Low.

### 28. Warp cache/message issues

**Location:** `src/main/java/com/fracturedsmp/modules/warps/WarpsModule.java:311-360`; warp menu paths

**Evidence:**
- `warpNames` is loaded on enable but not updated after creating a warp.
- Warp menu sends "teleporting" before the teleport completes; refund messages can say "refunded" even if refund payment fails.

**Impact:** New warps do not appear in tab completion until reload; messages can be inaccurate.

**Fix:** Update the cache on create/delete and rebuild from the service after mutations. Send completion messages from the teleport result and check the refund result before claiming success.

**Severity:** Low.

### 29. Scoreboard re-renders all lines every second; delayed tasks after disable

**Location:** `src/main/java/com/fracturedsmp/modules/scoreboard/ScoreboardModule.java:107-108`, `:177`, `:238`; `src/main/java/com/fracturedsmp/modules/nametags/NametagModule.java:58-68`

**Evidence:**
- The tick updates every online player each second and calls `renderLines` for every line, parsing MiniMessage even when placeholders did not change; only the scoreboard set operation is skipped for unchanged text.
- `syncLater` tasks are scheduled without checking `isEnabled()` / module disabled state.

**Impact:** Main-thread CPU grows with players x lines. A queued task can run after module disable and modify boards/teams.

**Fix:** Cache rendered components for static lines and only re-render placeholder-dependent lines when the placeholder values change. Check enabled state inside delayed tasks or cancel them on disable.

**Severity:** Low.

### 30. Teleport warmup uses the homes setting for warps

**Location:** `src/main/java/com/fracturedsmp/core/teleport/TeleportWarmup.java`; `WarpsModule` / `HomesModule`

**Evidence:** The helper reads `homes.teleport-warmup-seconds`; `warps.teleport-warmup-seconds` is never read.

**Impact:** Changing warp warmup in config has no effect unless homes warmup is also changed.

**Fix:** Accept a config path or module id, or read the appropriate module setting at each call site.

**Severity:** Low.

### 31. `Bukkit.getPlayer` from storage callback thread

**Location:** `src/main/java/com/fracturedsmp/economy/EconomyService.java:248-249`

**Evidence:** `notifyTarget` is called from the payment completion callback (storage thread) and calls `Bukkit.getPlayer(targetId)`.

**Impact:** Bukkit API calls off the main thread can be unsafe and cause subtle issues on Paper. Sending messages/scoreboards from the storage thread is also thread-unsafe.

**Fix:** Wrap the notification in a main-thread scheduler task; only compute the result off-thread.

**Severity:** Low.

### 32. Index and query scalability issues

**Location:**
- `PlayerService.findByName`: `LOWER(name) = LOWER(?)`, defeats the `name` index.
- `AuctionService.browse`: orders by `price_cents DESC, created_at DESC` while the available index is `(status, category, created_at DESC)`; no price index exists.
- `AuctionService.browse` search uses `LOWER(item_name) LIKE '%token%'` (leading wildcard, full scan).

**Impact:** On larger player/auction tables, lookups and browsing become full table scans, increasing latency and DB CPU (especially on SQLite's single worker).

**Fix:** Store names normalized or use case-insensitive collation and an index; add `(status, price_cents DESC, created_at DESC)` and category/price indexes if category filters return; consider prefix search or full-text index for item names.

**Severity:** Low (scales to medium with data size).

### 33. Dead code, unused services, and committed scratch files

**Evidence:**
- `AnimationService`, `BossBarService`, and `HologramService` are never instantiated in `src/main/java`.
- `ConfigManager.modulesManifest` is loaded but never consumed.
- `MailboxService.deliverOrMail` is unused.
- Git tracks `:memory`, `:memory:`, `memory:`, `Data/*-session.md`, and `serverlogs/*.md`, which look like local scratch/session artifacts.

**Impact:** Confusing codebase surface, larger repository, and possible leakage of session notes/logs.

**Fix:** Remove unused classes or wire them; delete dead methods and unused manifest loading; untrack scratch files and add patterns to `.gitignore`.

**Severity:** Low.

### 34. Clan invite/pending-war memory growth and ordering

**Location:** `src/main/java/com/fracturedsmp/modules/clans/ClanModule.java` invites and wars maps; `ClanWarsMenu`

**Evidence:**
- Invites have an expiry check but expired entries are removed only when the target tries to join (or a similar operation); unused invites persist in memory.
- Pending war cleanup runs on a tick, but accepted/expired edge handling is spread across methods; menu entries iterate `HashMap` values without sorting.

**Impact:** Small memory leak on long-running servers; unstable menu ordering.

**Fix:** Sweep expired invites in the existing periodic task or use an expiry-aware cache; sort menu entries by creation/name for stable display.

**Severity:** Low.

### 35. Area cache and persistence mismatch

**Location:** `src/main/java/com/fracturedsmp/modules/areas/AreaService.java:104-186`

**Evidence:** Save/update/delete modify `areas` and refresh the snapshot before the async DB write; failures are not handled or rolled back.

**Impact:** A failed write leaves the area visible in memory until restart, then it disappears. Operators receive no error.

**Fix:** Handle storage results: on failure, restore the previous snapshot or tell the actor. Consider DB-first writes for destructive operations.

**Severity:** Low/Medium.

---

## Additional observations

- **Server control TPS placeholder:** `ServerControlModule` sets both `tps` and `tps1` to `tps[0]` (1-minute TPS). This is harmless but may be confusing if `{tps}` is expected to be a "current" value; Bukkit's Paper TPS API only provides averages.
- **`OrdersService` refund ordering:** `expireDue` credits money before the status update. Even on SQLite, a failure after the credit and before the update inside the same transaction should roll back, but the lack of affected-row checks and MySQL concurrency still make this risky.
- **`ScoreboardModule` and `VanishService` loops:** `applyAll`/vanish refresh loops over all online players and are called on joins/quits; this is O(n^2) at high player counts. Fine at small scale, but worth noting for large servers.
- **`EconomyService.pay` and `ShardsModule.pay` rate limits:** pay is rate-limited, but admin commands and auction listing have no matching rate limiter despite config keys. See finding 25.
- **`ConfigManager` docs vs README:** README advertises a "Server Shop" feature and a shop menu style hook, but no shop module/command exists in `src/main`. README also omits the always-enabled auth module from the feature/module overview. Update docs to match code.

---

## Suggested fix order

1. Fix shard amount parsing (finding 1) and the unauthenticated-player action bypass (finding 2).
2. Fix MySQL path issues (`key` quoting, database creation, TLS) and auction/order atomic status transitions (3-5).
3. Move password hashing off the main thread and correct auth session/timeout semantics (6-7).
4. Fix warp refund paths, auction expiry checks, and item-loss windows (8-10).
5. Resolve async/mutable-state races, security-monitor direction handling, and NPC persistence (11-13).
6. Wire or remove declared permissions/config keys; fix freeze allowlist and chat rate limit (14, 20, 25).
7. Add a real test suite on JDK 21 with MySQL concurrency tests and Paper runtime tests (22-23).

---

## Final note

The code is broadly organized and uses a clear module/command framework, but the critical issues above affect money, permissions, data durability, and database portability. Most can only be safely fixed with a working JDK 21 build and tests that run against both SQLite and MySQL.

---

## Remediation status (v3.0.2)

| # | Status | Notes |
|---|--------|-------|
| 1 | Fixed | Shard amounts now parsed as whole numbers via Money.parseWholeUnits. |
| 2 | Fixed | Unauthenticated players can no longer break/place blocks, attack, drop, or use inventory. |
| 3 | Fixed | MySQL reserved column `key` quoted in ServerControlModule. |
| 4 | Fixed | MySQL provider creates database before pool. |
| 5 | Partially fixed | cancel/expire now status-first with affected-row checks; further concurrency tests needed. |
| 6 | Not fixed | PBKDF2 still runs on main thread; deferred. |
| 7 | Fixed | Online sessions no longer expire every 5 min; lockout persists on quit. |
| 8 | Fixed | Warp refunds on quit and shutdown. |
| 9 | Fixed | Expired auctions rejected at buy time. |
| 10 | Partially fixed | Serialization wrapped in try/catch; offline restore still uses mailbox. |
| 11 | Not fixed | Async mutable state races remain; deferred. |
| 12 | Fixed | Security monitor tracks gains only for credit events. |
| 13 | Partially fixed | NPC null checks, click cooldown, no destroy on disable; persistence still in memory. |
| 14 | Not fixed | Clan permissions still not enforced. |
| 15 | Not fixed | Kit cooldown race remains. |
| 16 | Not fixed | Main-thread DB joins remain. |
| 17 | Not fixed | Fire-and-forget saves remain. |
| 18 | Not fixed | Playtime flush on shutdown remains. |
| 19 | Partially fixed | Load failure leaves prompt; unique-constraint handling remains. |
| 20 | Not fixed | General freeze service still only blocks movement/commands; auth gate covers unauthenticated players. |
| 21 | Partially fixed | Mailbox validates payload before delete. |
| 22 | Fixed | SQLite handles :memory:. |
| 23 | Partially fixed | Added Money regression test; suite still shallow. |
| 24 | Not fixed | MySQL TLS options unchanged. |
| 25 | Partially fixed | Freeze allowlist mail->mailbox. Chat/auction rate limits remain. |
| 26 | Fixed | MySQL migrations now include kills/deaths. |
| 27 | Not fixed | Homes cache/message remain. |
| 28 | Not fixed | Warp cache/message remain. |
| 29 | Not fixed | Scoreboard re-render remains. |
| 30 | Fixed | TeleportWarmup supports module-specific key. |
| 31 | Fixed | Economy notification moved to sync thread. |
| 32 | Not fixed | Query/index issues remain. |
| 33 | Not fixed | Dead code/scratch files remain. |
| 34 | Not fixed | Clan invite growth remains. |
| 35 | Not fixed | Area cache mismatch remains. |

Remaining risks: PBKDF2 on main thread, async state races, permission/config wiring, MySQL TLS, and shallow tests.
