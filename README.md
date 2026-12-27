# FracturedLobby v4.0.0 — Connected Companion for FracturedSMP v4.0.0

```
 Players ──> Velocity Proxy (bungee-plugin-message-channel = true)
               ├── Lobby Server (Paper 1.21.11) : FracturedLobby v4.0.0 ──READ──> MySQL
               └── SMP Server   (Paper 1.21.11) : FracturedSMP   v4.0.0 ──R/W───> MySQL
```

## How Both Plugins Connect Together

1. **Velocity (`velocity.toml`)**
   - Set `bungee-plugin-message-channel = true`.
   - Name your servers `lobby` and `smp` under `[servers]` (with `try = ["lobby"]`).
2. **MySQL Database**
   - On the **SMP server** (`plugins/FracturedSMP/config.yml`), set `storage.type: mysql` and fill in `storage.mysql`.
   - Start the SMP server once so it creates `players`, `clans`, and `player_roles`.
   - Run `lobby-setup/sql/create_lobby_reader.sql` on MySQL to create a safe read-only user for the Lobby.
3. **SMP Proxy Lobby Mode (`plugins/FracturedSMP/lobby.yml`)**
   - Set `lobby.proxy.enabled: true` and `lobby.proxy.server-name: "lobby"`.
   - `/lobby` and `/hub` on the SMP transfer players straight back to your Lobby server; `/lobby`, `/hub`, or `/spawn` on the Lobby teleport players back to the Lobby spawn.
4. **Lobby Server (`plugins/FracturedLobby/config.yml`)**
   - Enter the same MySQL host/port/database with your `lobby_reader` username/password.
   - Run `/setlobbyspawn`, then `/fracturedlobby status` to confirm `DB: OK`.

## Commands
- `/servers` (`/server`, `/play`, `/hubservers`) — Opens the built-in server selector GUI.
- `/smp` — Connects directly to the configured SMP server.
- `/lobby` (`/hub`, `/spawn`) — Teleports back to the Lobby spawn.
- `/setlobbyspawn` — Saves the Lobby spawn at your location (`fracturedlobby.admin`).
- `/fracturedlobby <status|reload|refresh|setspawn>` — Admin diagnostics, reload, immediate DB refresh, and spawn setter.

## Placeholders (`%fracturedlobby_*%`)
- **Leaderboards (`balance`, `kills`, `deaths`, `playtime`, `shards`, `clans`):**
  `%fracturedlobby_top_<board>_<rank>_name%`, `_value%`, `_raw%`, or `%fracturedlobby_top_<board>_<rank>%`
- **Per-Player SMP Stats:**
  `%fracturedlobby_player_balance%`, `kills`, `deaths`, `kdr`, `playtime`, `shards`, `clan`, `role`, `vanished`
- **Live Proxy Counts & Status:**
  `%fracturedlobby_online_smp%`, `%fracturedlobby_online_smp_visible%` (vanish-aware), `%fracturedlobby_online_all%`, `%fracturedlobby_status%`, `%fracturedlobby_updated%`
