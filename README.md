# FracturedLobby v4.0.0 — Next-Gen Companion for FracturedSMP v4.0.0

```
 Players ──> Velocity Proxy (bungee-plugin-message-channel = true)
               ├── Lobby Server (Paper 1.21.11) : FracturedLobby v4.0.0 ──READ──> MySQL
               └── SMP Server   (Paper 1.21.11) : FracturedSMP   v4.0.0 ──R/W───> MySQL
```

## Important: Keep Lobby & SMP in Separate Repositories!
Do **not** extract `FracturedLobby` into your `FracturedSMP` `src/` folder. Each plugin has its own `build.gradle.kts`, `plugin.yml`, and shaded JAR:
- Repo 1 (`fracturedsmp-v5`) -> builds `FracturedSMP-4.0.0.jar`
- Repo 2 (`fracturedlobby-v4` or separate repo) -> builds `FracturedLobby-4.0.0.jar`

## Features in Lobby v4.0.0
- Built-in Live Sidebar & Priority-Sorted Role Tablist (auto-yields to TAB if installed).
- Built-in Rotating BossBar with live vanish-aware SMP counts.
- My SMP Profile GUI (`/stats`, `/profile`, Slot 0 Head).
- Locked 3-Item Hotbar Kit: Profile Head (Slot 0), Server Selector Compass (Slot 4), Player Visibility Toggle (Slot 8).
- Mobility: Double Jump, Gold Pressure-Plate Launch Pads, Speed Boost, and `/fly`.
- Full Protection: Spawn TP, Void Rescue, Adventure mode, anti-PvP/damage/hunger/block/container/drop/pickup, clear-weather & noon time lock, welcome title, and SMP-role-tagged chat.
- PlaceholderAPI Expansion (`%fracturedlobby_*%`).
