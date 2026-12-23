# FracturedSMP v5.0.0 — Master Launch & Operations Playbook

Every item from the FracturedSMP Master Build Checklist is integrated into **FracturedSMP-5.0.0.jar** and its bundled packs:

## 1. Pre-Launch Server Setup (Do Once Before Opening)
1. **Plugins (`/plugins`)**: `FracturedSMP-5.0.0.jar`, `LuckPerms`, `Vault`/`VaultUnlocked`, `PlaceholderAPI`, `Citizens`, `WorldEdit`, `WorldGuard`, `CoreProtect`, `ViaVersion`, `ViaBackwards`, `Geyser-Spigot`, `floodgate-spigot`, `DiscordSRV`, `TAB`, `GrimAC`, `PacketEvents`, `Chunky`, *(optional)* `Simple Voice Chat`, `NuVotifier`.
2. **Branding & Packs**:
   - Upload `server-icon.png` to your server root (next to `server.properties`).
   - Upload `docs/datapacks/FracturedSMP-ESC-QuickMenu-Datapack.zip` and `docs/datapacks/FracturedSMP-Worldgen-Ruins-Datapack.zip` into `world/datapacks/`.
   - Host `docs/resource-pack/FracturedSMP-ResourcePack-1.21.11.zip` (e.g. `mc-packs.net`), paste URL + SHA-1 into `server.properties`, and set `resource-pack.use-glyph-badges: true` in `config.yml`.
3. **Performance & Security**:
   - Merge `docs/server-tuning/paper-world-defaults-recommended.yml` (includes **Anti-Xray Engine Mode 2**) and `docs/server-tuning/spigot-recommended.yml`.
   - Use `docs/server-tuning/start-watchdog.sh` (**Java 25 Generational ZGC** + 15s crash auto-restart) and `docs/server-tuning/backup-offserver.sh` (6h automated snapshots).
   - Connect **TCPShield** in front of your server IP and set `enable-rcon=false`.
4. **World Border & Chunky Pre-Gen**:
   ```text
   /border init 5000
   /end lock 7d
   chunky world world
   chunky center 0 0
   chunky radius 2500
   chunky start
   ```
5. **Spawn Setup Commands (In-Game)**:
   - `/setspawn` & `/zone setspawn 40`
   - `/pit set 20` & `/pit addpad` (at your drop-down Spawn Fracture Pit)
   - `/zone setfracture 45` (at your high-risk ore/PvP Fracture Zone)
   - `/npc tutorial` (creates all 5 clickable Spawn NPCs + holograms)
   - `/holo orders`, `/holo bounties`, `/holo leaderboard`, `/holo milestone`, `/holo showcase fractured_mace`
   - `/duel setarena 1`, `/duel setarena 2`, `/duel setarena spec`
   - `/shrine build north_ruin` (place 3–5 across the map)
   - `/fs hooks` (verify all hooked ecosystem plugins)

## 2. Hard Launch Day!
- Keep `/fs maintenance` ON while finishing setup.
- When players are ready in Discord, run **`/fs launch 60`** — triggers the 60s BossBar + 10..1 Title countdown, automatically disables Maintenance Mode, launches fireworks, and posts the **Season 1 Is Live!** Discord embed!
