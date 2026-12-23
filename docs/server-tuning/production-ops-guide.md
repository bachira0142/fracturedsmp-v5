# FracturedSMP v4.2 SENTINEL — Production Operations, Security & Season Playbook

## 1. DDoS Protection (TCPShield Free Tier)
1. Sign up at `tcpshield.com` and create a Network for `fracturedsmp.mcsh.gg`.
2. Add your real backend server `IP:PORT` as a Backend Set and point your domain's `SRV` / `A` record to TCPShield's CNAME (never expose your raw host IP publicly!).
3. Install the **TCPShield** plugin in `/plugins` so real player IPs still pass cleanly to `AltProtectionService` and `CoreProtect`.

## 2. Database & Console Security Hardening
Never give your Minecraft server MySQL `root` credentials! Create a dedicated least-privilege MySQL user:
```sql
CREATE DATABASE IF NOT EXISTS fracturedsmp CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'fractured_smp'@'%' IDENTIFIED BY 'USE_A_LONG_RANDOM_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX ON fracturedsmp.* TO 'fractured_smp'@'%';
FLUSH PRIVILEGES;
```
Also verify in `server.properties`:
- `enable-rcon=false`
- `enable-query=false` (unless required by your host)
- Enable 2FA on your hosting panel, SFTP, and Discord Admin accounts.

## 3. Structured Discord Ticket Categories & Mojang EULA Compliance
Set up 4 Discord ticket categories (via Ticket Tool / TicketsBot):
1. **Player Reports** (require 10–30s video clip for PvP reports; pair with in-game `/report`)
2. **Bug Reports** (paired with in-game `/bug`)
3. **Ban Appeals & IP Whitelists** (for siblings/shared Wi-Fi requesting `/fs ipwhitelist add`)
4. **Media & Staff Apps** (for `/media` 500+ view Short/Reel creators)

**Mojang EULA & Sustainable Non-P2W Store (Tebex / CraftingStore):**
- Sell **Cosmetic Ranks** (`fractured.cosmetic.nick`, `fractured.cosmetic.hat`, `fractured.cosmetic.joinquit`, gradient chat colors, kill effects) — zero combat stats!
- Sell **Server-Wide Boosters** using console command: `booster give {username} xp 60` or `booster give {username} sell 60` (benefits the entire server with a BossBar crediting the buyer!).

## 4. Full 4-Week Season Lifecycle (Beating the Week 2 Drop-Off)
- **Week 1 — Launch & Rush:** `/border init` (`5,000 × 5,000`), `/end lock 7d`, `/npc tutorial`, `/holo orders`, `/holo bounties`, `/holo milestone`, `/holo showcase fractured_mace`.
- **Week 2 — End Opening + Border Fracture:** The End auto-unlocks for the Dragon Fight + Buffed Dragon Egg hot potato; run `/border expand 2000 60` (`7,000 × 7,000`).
- **Week 3 — Mid-Season Content Drop:** Spawn **The Fractured Warden** (`/boss spawn`) and awaken a new 1-of-1 Artifact (`/artifact spawn chrono_blade`).
- **Week 4 — Team War Finale & Clean Transition:** Run your Weekend Dimension War Finale (`/war start ...`), immortalize champions with `/hof build`, and run `/fs newseason confirm` to reset seasonal economy/teams while keeping everyone's Cosmetics, Unlocked Titles, and Hall of Fame intact for Season 2!
