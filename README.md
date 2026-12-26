# FracturedSMP v6.2.0 OMEGA — Universal World TP (`/world`, `/mvtp`, `/worlds`), Multi-World `/rtp`, 3 Dimension Clans & Full SMP

Built for **Paper 1.21.11** (Java 21+) on **fracturedsmp.mcsh.gg**.

## What's New in v6.2.0
- **Universal World Teleportation for Everyone (Multiverse-Style Built-In + Multiverse-Core Compatible):**
  - `/spawn` — Teleports any player to the main Server Spawn.
  - `/world` (also `/overworld` and `/wrold`) — Teleports straight to the main Survival Overworld (`world`), or `/world <worldName>` (`overworld`, `nether`, `end`, `spawn`, or any loaded Multiverse world!).
  - `/worlds` (also `/world list`) — Opens the interactive **Worlds & Dimensions Teleport GUI** (Left-Click = World Spawn, Right-Click = Safe `/rtp` in that world!).
  - `/mvtp <world>` (also `/wtp`, `/worldtp`) — Works for every player (`default: true`); staff can also run `/mvtp <player> <world>` or `/mvtp <world> <player>`.
  - Admin world tools: `/world setspawn`, `/world create <name> [NORMAL|NETHER|THE_END|FLAT|VOID]`, `/world load <name>`.
- **Upgraded Multi-World `/rtp [world]`:**
  - `/rtp` teleports safely in your current survival world (or Overworld if standing in a Lobby/Spawn world).
  - `/rtp overworld`, `/rtp nether` (safe below bedrock roof!), and `/rtp end` (safe solid End island!) let players RTP into any unlocked dimension.
- **Includes Everything from v6.1.0 OMEGA:**
  - 3 Dimension Clans (`🏮 VoidBorn` · End · `Voidwalkerz7`, `👻 Vsaders` · Overworld · `vsad_`, `⚔️ Arcs` · Nether · `_Ryftt_`) with newcomer prompt, dimension spawns & LuckPerms/DiscordSRV Max-1-Role sync, separate Player Teams (`/team`, `/teamwars`), 100% Player Economy (`/orders`, `/ah`, `/trade`, `/cf`, `/shards`, Rotating `/bm`), Custom Crates (`crates.yml`, **Orbital Stab / Wither / Nuke**, CS:GO Roulette), Live `/vote`, PBKDF2 Auth, Cuboid Areas, `SecurityMonitor`, `TimingRegistry`, and 30+ optional plugin hooks.

## Build `FracturedSMP-6.2.0.jar`
Run `./gradlew test shadowJar` (Linux/macOS) or `.\gradlew.bat test shadowJar` (Windows), or push to GitHub Actions to download `FracturedSMP-6.2.0-jar`.
