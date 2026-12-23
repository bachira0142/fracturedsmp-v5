# FracturedSMP v3.2.0 APEX (Paper 1.21.11)

Complete 100x overhaul of `FracturedSMP-2.0.2.jar` for **fracturedsmp.mcsh.gg** on **Paper 1.21.11**.

## Key Fixes Over 2.0.2
- Removed hard `depend: [Citizens]` crash -> reflection-safe `softdepend` shims (`UnstableCore`, `Citizens`, `ProtocolLib`, `LuckPerms`, `Vault`, `PlaceholderAPI`).
- Upgraded `api-version` to `1.21.11` and removed legacy `ShardsModule`.
- Fixed missing `/npc` registration, fixed `scoreboard` IP (`fracturedsmp.mcsh.gg`), fixed team chat prefix (`[TeamName]` instead of generic `[Member]`/`[Leader]`), and fixed back-to-back 80% team bank withdrawal loophole with cooldown + reserve floor.
- Replaced MySQL stub with full HikariCP **SQLite + MySQL** dual backend.

## Major Systems Included
- **Zero-Flicker Reactive GUI Engine:** `/hub`, `/market`, `/sellgui` (45-slot drag-and-drop), `/ah` (Buy-Now + Live Bidding + Anti-Snipe), `/orders`, `/blackmarket`, `/team`, `/settings`, `/homes`, `/warps`, `/kits`, `/mailbox`, `/staffmenu`, `/freeze` GUI, `/serverstatus` GUI, `/bounty` GUI.
- **Full 2.0.2 QoL Parity:** `/tpa`, `/tpaccept`, `/tpdeny`, `/msg`, `/reply`, `/gm`, `/vanish`, `/broadcast [-s]`, `/lagreport` (writes diagnostic file to disk), `/audit`, `sounds.yml`, `messages.yml`.
- **Unstable SMP & PvP Economy:** Playable Black Market items + `UnstableCore` bridge, Soul Link 1-heart emergency stasis recall, Smart-Totem Immortality, Deathban + Pardon, 100-block Proximity Stealth, local Wither death audio, PvP Bounties (`/bounty`), Combat-Log protection, and UnderWorld/FarLands sell bonuses.
- **Native 1.21.11 TextDisplay Holograms (`/holo`) & Citizens NPC Command Binding (`/npc`).**

## Build Your `.jar` in 60 Seconds
1. Unzip and upload this folder (including `.github/workflows/build.yml`) to GitHub.
2. Open the **Actions** tab and wait ~60s for the green checkmark.
3. Download `FracturedSMP-3.2.0-APEX.jar` from **Artifacts** and drop it into `/plugins` on `fracturedsmp.mcsh.gg`.
