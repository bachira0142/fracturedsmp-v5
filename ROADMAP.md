# FracturedSMP Roadmap v1.1.0 – v1.2.0

## Phase 1 – Stability & Compatibility (2 weeks, partially done)
- [x] **Paper API range build** – compile against `1.21.11-R0.1-SNAPSHOT`; stable 1.21.1 fix deferred to post-v1.1.0
- [ ] **MySQL storage provider** – implement `MySqlStorageProvider` using `SqlFunction/SqlConsumer`; add `storage.type: mysql` to `config.yml` and `.env.example` placeholders
- [ ] **LuckPerms fallback** – automatic fallback to pure `roles.yml` logic when LuckPerms is absent
- [ ] **Core command module gating** – add `requiredForModule` flag so disabling a module never breaks core commands (`/balance`, `/role`, `/audit`, `/mailbox`)

## Phase 2 – Shop GUI Consistency (1 week) – ✅ **DONE**
- Standardised inventory size and fixed navigation slots (`back`, `close`, `page`) across all shop menus
- Added empty‑state banner with messages from `messages.yml`
- Guarded click‑through on empty slots
- Uniform item grid (3‑column formula, constant first‑slot)
- Added clear description lore for navigation controls
- In‑game test of every page; before/after screenshots attached

## Phase 3 – Optional‑Plugin Shims (1 week) – ✅ **DONE**
- Added `optionalPlugins` section in `config.yml` (essentialsx, dynmap, citizens)
- Added `config.optionalPluginEnabled()` and `config.optionalPlugins()` methods to `ConfigManager`
- Added startup checks in `FracturedSMPPlugin` that log plugin presence/absence without breaking the jar
- All 35 unit tests pass, checkstyle passes, build succeeds

## Phase 4 – Public API JAR (2 weeks, **deferred**)
- Creating a full `fracturedsmp-api` subproject with all interfaces proved too entangled due to cross‑module dependencies
- **Decision**: postponing to post‑v1.1.0; will revisit when modularisation is further along
- **Alternative**: a minimal API description in `docs/` documenting the key interfaces (`StorageProvider`, `LedgerService`, `RoleService`, `EconomyService`, `ModuleInfo`, core commands) for in‑house use; no separate jar published yet

## Phase 5 – Comprehensive Test Matrix (2 weeks)
- [ ] Write integration‑style tests that spin up an in‑memory SQLite DB and run full command flows:
    - `/balance → /pay → /baltop`
    - `/ah sell → /ah collect`
    - `/shop buy / sell`
    - `/kit claim`
    - `/home set / home / delhome`
    - `/warp create / list`
    - `/role add / list`
    - `/freeze / unfreeze`
    - `/lagreport`
- [ ] Add these tests to the GitHub Actions CI matrix.

## Phase 6 – Polish & UX (3 weeks)
- [ ] **Enhanced name highlighting** – colour chat names based on role tier
- [ ] **Polished scoreboard** – expand line list, add click actions, subtitle support
- [ ] **Real‑time staff control panel** – GUI with sliders that write to `config.yml` on the fly
- [ ] **Team support** – introduce a `teams` table and team‑based permission overrides
- [ ] **Glowing effects for special items** – add `ItemBuilder.glow()` or equivalent
- [ ] **Improved particles & animations** – small utility for common effects
- [ ] **Refined shop, orders, auction** – add missing config options, streamline UI

## Phase 7 – Documentation & Release (1 week)
- [ ] Write "Migrating from v1.0.0 to v1.1.0" guide
- [ ] Update `docs/DECISIONS.md` and `docs/PERFORMANCE.md` with new items
- [ ] Tag `v1.1.0`, build release jar, upload to GitHub Release
- [ ] Announce new roadmap and feature‑choice options to the staff team

---
**Progress summary**: Phase 2 and Phase 3 complete. Phase 1 partially complete (MySQL stub still pending). Phase 4 deferred to later release. Remaining phases estimated at ~6 weeks total.

**Next immediate task**: Continue with Phase 5 (test matrix) or Phase 6 (polish), depending on priorities.