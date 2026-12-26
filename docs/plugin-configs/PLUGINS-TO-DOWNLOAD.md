# Recommended Plugins ("Mods") for FracturedSMP v4.1.0 (Paper 1.21.11)

Drop these Paper plugins directly into your server's `/plugins/` folder. **Players do NOT need to install any client mods!** FracturedSMP v4.1.0 auto-detects and hooks into every one of these cleanly (check `/fs hooks` in-game).

## 1. Better TAB, Nametags & Scoreboard (Zero Flicker)
- **TAB (by NEZNAMY)** — Download from Modrinth/GitHub.
  - FracturedSMP automatically detects TAB and yields its internal tablist/nametags so nothing flickers.
  - Copy `docs/plugin-configs/tab-config.yml` into `plugins/TAB/config.yml`!
- **PlaceholderAPI** — Required so TAB, Hoverboards, and DeluxeMenus can display `%fractured_clan_tag%`, `%fractured_orders_count%`, `%fractured_bm_timer%`, `%fractured_bounty%`, `%fractured_shards%`, `%fractured_tps%`.
- **LuckPerms** + **Vault / VaultUnlocked** — Permissions, ranks, and economy bridge.

## 2. Better Hoverboards (3D Floating Leaderboards & Holograms)
- **FancyHolograms** *(Recommended for Paper 1.21.11 — uses native Display Entities, zero lag!)* OR **DecentHolograms**.
- Also run `/holo hub` in-game at Spawn to instantly drop FracturedSMP's **3-panel Hoverboard Trio** (Top Buy Orders | Top Clans | Top Bounties), plus `/holo bm` for the live Black Market countdown!
- See `docs/plugin-configs/fancyholograms-sample.yml` for custom spawn Hoverboards using `%fractured_*%` placeholders.

## 3. Better GUIs, Custom Textures & Black Market Items
- **ItemsAdder** *(paid)* OR **Nexo** *(paid)* OR **Oraxen** — Adds custom GUI background textures, rank icons, and 3D textured Black Market weapons!
  - Paste your custom item ID into `plugins/FracturedSMP/unstable.yml` under `custom-item-id:` (e.g. `itemsadder:fractured:orbital_beacon` or `nexo:void_totem`) and `/bm` delivers it automatically!
- **DeluxeMenus** *(free)* — Optional custom textured menu layouts. Drop `docs/plugin-configs/deluxemenus-hub-sample.yml` into `plugins/DeluxeMenus/gui_menus/fractured_hub.yml` and set `external-guis.hub: "fractured_hub"` in `config.yml` if desired.
- **FancyNpcs** *(free, lightweight 1.21 display NPCs)* OR **Citizens** — Clickable Spawn NPCs for Orders, AH, Black Market, Clans & RTP!
- **Geyser-Spigot + Floodgate** *(free)* — Lets Bedrock/mobile players join with automatic Chest/SimpleForm GUI fallback.

## 4. Clans & Player-Driven Economy
- **FracturedSMP v4.1.0 Built-in Clans (`/clan`)**: Already includes Clan Tags (`[TAG]`), Levels & XP (from PvP & `/orders`), Leader/Officer/Member ranks, Shared Clan Vault (`/clan vault`), Clan Bank, Diplomacy (Ally/Enemy), and `/holo clans`!
- Optional external hooks: **SimpleClans** / **UltimateClans** are also soft-hooked if you ever want to run an external clan plugin.

## 5. Custom Crates, 3D Orbital Models & Automatic Voting Rewards
- **NuVotifier** *(or **VotifierPlus**)* — **Required for automatic vote rewards** when players vote on server list sites! FracturedSMP v4.2.0 hooks NuVotifier automatically and delivers Cash + Shards + Vote Crate Keys + VoteParty progress.
  - After starting your server and listing it on voting sites, add your live vote links right in-game with:
    `/vote addlink site1 https://your-vote-link-here PlanetMinecraft`
- **VotingPlugin** *(optional)* — Extra vote reminders & vote shop if you want advanced external vote tracking.
- **ModelEngine** + **ItemsAdder / Nexo** *(optional, for 3D Custom Crates & 3D Orbital Cannons)* — Adds animated 3D crate chests and custom 3D Orbital Stab / Wither / Nuke weapon textures! Put the custom item ID into `crates.yml` or `unstable.yml` under `custom-item-id:`.
- **ExcellentCrates** *(or **CrazyCrates**)* *(optional)* — FracturedSMP v4.2.0 already includes its own built-in Custom Crates (`crates.yml`), CS:GO Roulette UI, physical Spawn crate blocks (`/crate setblock unstable`), and 3D Hoverboards—so you only need ExcellentCrates/CrazyCrates if you want external crate animations!
