# FracturedSMP Production Optimization & Scaling Playbook

## 1. Pre-Generate Your 5,000 × 5,000 World Border with Chunky (Before Launch!)
Install **Chunky** (`chunky.jar`), run `/border init` first, then run these 3 commands from console before opening the server to players:
```text
chunky world world
chunky center 0 0
chunky radius 2500
chunky start
```
Wait for `100%` completion (~10–20 minutes). This eliminates ~90% of Day-1 `/rtp` and exploration MSPT spikes!

## 2. CoreProtect MySQL + 14-Day Auto-Purge
In `plugins/CoreProtect/config.yml`, enable `use-mysql: true` (or keep DuckDB on small servers) and run this maintenance command once a week (or via your hosting panel's scheduled tasks) to keep disk usage tiny:
```text
co purge t:14d
```

## 3. Velocity Proxy + Dedicated Auth Lobby + Sonar Bot Protection (When Scaling > 50 Players)
1. **Velocity (`velocity.toml`)**:
   - Set `player-info-forwarding-mode = "modern"` and copy `forwarding.secret` into your Paper server's `config/paper-global.yml` (`proxies.velocity.enabled: true`).
   - Add two backend servers: `auth` (lightweight void world running LoginSecurity/LimboAuth) and `smp` (main Paper 1.21.11 FracturedSMP world).
   - Set `try = ["auth"]` so cracked/premium players authenticate in the Auth Lobby before ever loading Survival chunks.
2. **Sonar (`Sonar-Velocity.jar`)**:
   - Drop Sonar into Velocity's `plugins/` folder to block bot floods at the proxy layer with zero CPU cost to your Paper SMP server.
3. **Recommended Companion Plugins**:
   - **GrimAC** (open-source packet anti-cheat — requires **PacketEvents**)
   - **TAB** by NEZNAMY (sorted LuckPerms Tablist using `%fractured_team%`, `%fractured_bounty%`, `%fractured_faction%`)
   - **Spark** (already built into Paper 1.21.11 — run `/spark profiler start` if MSPT rises)
   - **Geyser-Spigot + Floodgate** (doubles playerbase with Bedrock/mobile cross-play)
   - **Simple Voice Chat** (proximity diplomacy & alliances)

## 4. Enable the Lightweight Server Resource Pack (`FracturedSMP-ResourcePack-1.21.11.zip`)
1. Host `FracturedSMP-ResourcePack-1.21.11.zip` (e.g., on `mc-packs.net` or GitHub Releases) and copy the direct download URL + SHA-1 hash.
2. Paste `resource-pack=<URL>` and `resource-pack-sha1=<SHA1>` into `server.properties`.
3. Set `resource-pack.use-glyph-badges: true` in `plugins/FracturedSMP/config.yml` and run `/fs reload` to activate pixel-art rank badges (`[OWNER]`, `[ADMIN]`, `[MOD]`, `[MEDIA]`, `[APEX]`, `[VIP]`) alongside the custom 16x16 textures for all 4 1-of-1 Fracture Artifacts!
