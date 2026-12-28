# FracturedSMP Release Plan — v3.0.0 Pre-Stable → v3.1.0 Stable

## Release strategy

- **v3.0.0 Pre-Stable**: implement everything promised to staff, optimize for low-power/resource-constrained hosting, add in-game control commands, and harden the test matrix.
- **v3.1.0 Stable**: launch only after the plugin has been verified against real gameplay and bugs are fixed on a live test server.

---

## v3.0.0 Pre-Stable scope

### 1. Citizens & NPC support (Citizens as a real dependency)
- Change Citizens from `softdepend`/reflection to a declared dependency.
- `/npc create <name> [command]`, `/npc remove`, `/npc list`.
- NPCs run assigned commands on right-click; persist NPC data to storage.

### 2. Hoverboards + leaderboard integration
- Hoverboard item (glowing, toggleable mount effect).
- Hoverboard leaderboard (most distance traveled / longest ride time).
- Integrated into `/baltop`-style leaderboard UI.

### 3. Redesigned role system + improved role management
- `/role` rewritten: add/remove/list roles with inheritance and priority.
- Role-based permissions cached per player; role changes apply without reload.
- Role config in `roles.yml` with editable color, prefix, weight.

### 4. Enhanced name highlighting
- Role-tier MiniMessage colors in chat, tab list, and scoreboard.
- Configurable per-role color/prefix/suffix.

### 5. Polished scoreboard
- Dynamic sidebar: team prefix, balance, rank, ping, role.
- Per-player toggles; updates pushed efficiently (no full rebuild each tick).

### 6. Real-time in-game staff control panel
- `/staffmenu` (and `/sm`) polished GUI: TPS, MSPT, memory, player count, chunk count, entity count.
- Staff actions from the panel: freeze, vanish, gamemode, broadcast, maintenance toggle, reload.
- Live auto-refresh; low overhead (O(1) stats, no per-player scans).

### 7. Team support (v2.0.0 foundation carried forward)
- `/team create/leave/invite/list/info/disband`.
- Team persistence (SQLite + MySQL), team chat prefix on scoreboard.

### 8. Refined GUIs and visual effects
- Consistent GuiTheme across all menus.
- Glowing navigation/page-control items (ItemBuilder.glow + GuiItems.glowItem).
- Hover effects, pagination, empty states handled cleanly.

### 9. Polished animations and particle effects
- Teleport countdowns, warp visuals, hoverboard trails.
- Particle effects togglable per player (performance-friendly).

### 10. Paper API compatibility across supported versions
- Target Paper 1.21.x; verify compile + runtime on 1.21.11.
- Avoid version-specific NMS; use Paper APIs only.

### 11. Full MySQL storage support (v2.0.0 carried forward)
- HikariCP pool, schema, transactions, upsert per backend.
- Runtime switch via `storage.type` in `config.yml`.

### 12. Configuration-driven compatibility shims
- `optionalPlugins.enabled` list + `ConfigManager.optionalPluginEnabled()`.
- Startup logs detected optional plugins (Citizens, Dynmap, EssentialsX, LuckPerms).

### 13. Performance monitoring & MSPT guardrails
- `/lagreport`: TPS, MSPT, memory, chunks, entities, storage health, module statuses, pending scheduler tasks, per-command timing (p50/p95/max).
- TimingRegistry ring buffer; lock-free per command.
- MSPT guardrail thresholds (configurable); deferred alert broadcast to post-v3.

### 14. Public API JAR
- Extract `com.fracturedsmp.api` (StorageProvider, LedgerService, RoleService, EconomyService, ModuleInfo).
- Separate artifact for other plugins to depend on.

### 15. Comprehensive unit-test matrix
- Unit tests for economy, roles, storage, commands, GUI, timing.
- Integration tests for SQLite round-trip, ledger debit/credit, team persistence.
- CI runs on every push.

### 16. Updated documentation
- DECISIONS.md, PERFORMANCE.md, MIGRATION.md (v2 done; extend for v3).
- Staff-facing command reference.

### 17. Glowing effects (v2.0.0 carried forward)
- Glowing shop navigation/page-control items.

### 18. Improved shop, orders, and auction systems
- Shop GUI refinements; buy/sell orders with persistence.
- Auction house (`/ah`) improvements; order cancellation and expiry.

### 19. Low-power / resource consumption optimization (new)
- SQLite serialized writer on a single worker thread (no SQLITE_BUSY storms).
- All I/O off the main thread via CompletableFuture; no blocking on server thread.
- Scoreboard updates throttled; no per-player full rebuilds.
- Staff panel O(1) stats; no chunk/entity scans in refresh loop.
- Particle/animation toggles to reduce load on low-end hosts.
- Connection pooling tuned (MySQL: min 2 / max 8); SQLite single connection.
- Memory: no per-player caches beyond short-lived menu sessions; boss bars/holograms cleaned on quit.

### 20. In-minecraft plugin control commands (new)
- `/fs` / `/fractured` root command with subcommands:
  - `/fs reload` — reload configs/modules.
  - `/fs module <enable|disable|list> <id>` — toggle modules at runtime.
  - `/fs storage <status|switch sqlite|mysql>` — view/switch storage backend.
  - `/fs tps|mspt|memory` — quick server health.
  - `/fs maintenance <on|off|status>` — maintenance mode.
  - `/fs version` — show plugin version.
- Permission-gated (`fractured.admin.*`); staff-only by default.

---

## v3.1.0 Stable launch criteria

- v3.0.0 Pre-Stable deployed on a live test server.
- Real gameplay tested: economy, teams, shops, auctions, NPCs, hoverboards.
- All critical bugs from Pre-Stable fixed and verified.
- Performance confirmed acceptable on low-power hosting (MSPT within guardrails).
- Build gate green: compile + full test suite + checkstyle.
- Documentation and staff command reference published.

## Out of scope for v3.0.0 (deferred)
- AFK area
- Full in-game alert broadcast on MSPT breach
- Cross-server features (Bungee/Velocity)
