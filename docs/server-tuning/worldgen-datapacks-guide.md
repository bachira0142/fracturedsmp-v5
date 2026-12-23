# Server-Side Worldgen Datapacks & Loot Shrines Setup (Zero Client Mods)

## 1. Install Server-Side Datapacks BEFORE Chunky Pre-Gen
Drop lightweight server-side datapacks into **`world/datapacks/`** before starting a fresh season and running Chunky:
1. **`FracturedSMP-Worldgen-Ruins-Datapack.zip`** (bundled in `docs/datapacks/` — upgrades Ruined Portals & Dungeons with PvP consumables: Golden Apples, Ender Pearls, Wind Charges, XP Bottles, and rare Totems).
2. *(Optional Terrain & Ruins — 100% server-side, zero client mods needed):*
   - **Structory** (Modrinth) — adds custom ruins, towers, and campfires across vanilla biomes.
   - **Terralith** (Modrinth) — adds 95+ custom biomes using only vanilla blocks.
   - **Incendium** (Modrinth) — overhauls the Nether for intense Arcs dimension wars.

After uploading datapacks to `world/datapacks/`, restart the server and pre-generate your `5,000 × 5,000` border:
```text
border init 5000
chunky world world
chunky center 0 0
chunky radius 2500
chunky start
```

## 2. Place 3–5 Auto-Refilling Loot Shrines Across the Map
Fly to 3–5 scenic landmarks across your Overworld/Nether and run:
```text
/shrine build north_ruin
/shrine build desert_temple
/shrine build crater_shrine
```
Each shrine spawns a custom obsidian/amethyst ruin + chest + live `TextDisplay` countdown hologram and automatically refills every **2 hours** with PvP consumables and a 20% chance for a **Fracture Relic Crate Key**!
