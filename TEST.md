# FracturedSMP v3.9.9 Test Checklist

Use this checklist on a test Paper 1.21.11 server.
Mark each row `P` (pass) or `F` (fail). Write a short note when something fails.

## 0. Setup

1. Stop the server. Put `FracturedSMP-3.9.9.jar` in `plugins/`.
2. Start the server.
3. Check console: no `Module ... failed` lines and no `Could not register command` lines.
4. Check `plugins/FracturedSMP/` has `config.yml`, `roles.yml`, `messages.yml`, `sell.yml`, and the `GUI/` folder.
5. Check database exists at `<server>/fracturedsmp/fracturedsmp.db`.
6. Join with a normal player and keep an admin account ready.

## 1. Recent fixes (v3.9.3-v3.9.9)

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 1.1 | Run `/clan rank <player>` and press tab for the role | Tab shows role names (and player names where valid). | |
| 1.2 | Run `/delhome` and press tab | Tab shows your home names. | |
| 1.3 | Run `/home` with no name | The homes menu opens. | |
| 1.4 | Run `/home <name>` | You teleport to that home. | |
| 1.5 | Open `/sell`, put priced and unpriced items in, then close the GUI | Priced items sell. Unsold items return. No confirm/cancel buttons. | |
| 1.6 | In `/sell`, try to swap a filled slot with another filled cursor item | The swap is blocked (no item loss/duplication). | |
| 1.7 | Run `/clan` with no arguments as a player | Clan menu opens from `GUI/clan.yml` with info/select/list/home/stats/capital/rtp/wars buttons. | |
| 1.8 | Run `/lobbybeautify` and `/lb` | Commands are unknown; no lobbybeautify module is loaded. | |
| 1.9 | Try to open a door, trapdoor, fence gate, button or lever in the lobby as a normal player | Interaction is blocked with the protection message. | |
| 1.10 | Set a home name in the homes menu with invalid characters or over the length limit | Rejected with the invalid-name message and error sound; no home is created. | |
| 1.11 | Trigger mailbox claim on a full inventory or missing entry | Correct failure message and error sound; successful claims show feedback and refresh the menu. | |
| 1.12 | Open the clan selection menu with more than three selectable clans | Clans paginate in the grid; page controls work, and selecting a clan gives success feedback. | |
| 1.13 | Claim a kit while on cooldown, without permission, or without enough money | Correct error message and error sound. | |
| 1.14 | Open `/settings` while player data is loading | Loading item is shown and feedback is sent instead of a silent failure. | |
| 1.15 | In `/ah` and `/orders`, disable the `search` or `mine` button in `GUI/*.yml` | Disabled slots keep the border instead of becoming blank. | |

## 2. Lobby behavior

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 2.1 | Try block break/place/drop as normal player in lobby | Blocked when protections are enabled. | |
| 2.2 | As staff with `lobby.bypass.staff.interact: true`, open a lobby door | Staff bypass allows interaction; set it false to block staff too. | |

## 3. Core commands

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 3.1 | Console: `fs status` | Status output appears. | |
| 3.2 | Console: `fs reload` | Reload completes. | |
| 3.3 | In game: `/corereload` | Reload completes. | |
| 3.4 | `/fs module list` | Modules show with enabled/disabled state and no `lobbybeautify` module. | |

## 4. Economy/trade sanity

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 4.1 | `/balance`, `/pay`, `/baltop` | Commands work and balances update. | |
| 4.2 | `/ah sell <price>` and buy flow | Listing/buy works. | |
| 4.3 | `/orders` create/fill/cancel flow | Order flow works. | |
| 4.4 | `/sell` with no priced items | No sale; items returned. | |

## 5. Homes/warps/kits

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 5.1 | `/sethome test`, `/homes`, `/home`, `/delhome test` | Set/list/teleport/delete work. | |
| 5.2 | `/warp` create/list/use/delete (with perms) | Warp flow works. | |
| 5.3 | `/kit` list/claim | Kit flow works. | |

## 6. Clans and lobby

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 6.1 | Clan create/join/leave/rank flow | Normal clan flow works. | |
| 6.2 | Clan war declare/status/surrender flow | War flow works. | |
| 6.3 | `/lobby` and `/setlobby` | Lobby teleport/spawn works. | |

## 7. Config, GUI and sound safety (v3.9.9)

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 7.1 | Copy all `plugins/FracturedSMP` files aside, start the new jar, compare values/comments | User values and comments preserved; missing defaults added; changed files have timestamped backups under `backups/` (GUI files under `backups/GUI/`). | |
| 7.2 | Add an unknown key to `config.yml`, run `/corereload` | Unknown key remains in the file and the plugin reloads. | |
| 7.3 | Break YAML syntax in `config.yml` (unclosed quote), run `/corereload` | Console logs exact YAML error; file is unchanged; last valid config stays active. Fix and reload. | |
| 7.4 | Repeat 7.3 with `messages.yml` and a `GUI/*.yml` file | Error names the file; previous valid messages/layout remain until fixed. | |
| 7.5 | Set `config-version: 99` in a copy of a file | Warning that the file is newer; file left unchanged. | |
| 7.6 | Edit a `GUI/*.yml` title, size, filler and button slot/material/name/lore; `/fs reload`; open menu | Menu reflects all configured values. | |
| 7.7 | Set a button `enabled: false` (for example homes `create` or auction `search`); reload | Button is hidden/disabled and clicking its slot does nothing; disabled action slots keep the border. | |
| 7.8 | Put an invalid material in a GUI button; reload; open menu | Warning logged; menu opens with the safe fallback material. | |
| 7.9 | Set `sounds.master-volume: 0.5` and test click/purchase/error sounds; toggle `/settings` sounds | Volume scales; per-player toggle silences only that player's plugin sounds. | |
| 7.10 | Set an event sound `key` to `not.a.real.sound`; reload | Warning logged; event falls back to default sound. | |
| 7.11 | Set a `GUI/` navigation slot negative (e.g. `-1`); reload | Button appears at the correct relative slot. | |
| 7.12 | Open `/staffmenu` and `/serverstatus`; close with Back/Close and wait | Live metrics render, configured buttons work, refresh task stops after closing. | |
| 7.13 | Record modified times of all files in `plugins/FracturedSMP`, restart the server twice without changes | No config files are rewritten or backed up on the second start; values/comments stay byte-stable. | |
| 7.14 | Replace the JAR while the server is stopped/restarting with customized `config.yml` and `scoreboard.yml` | Existing values stay intact; only missing/outdated keys are added with a single backup. | |
| 7.15 | Edit `GUI/clan.yml` slot/material/title, `/fs reload`, run `/clan` | Clan menu reflects the edited configuration and safe fallbacks. | |
| 7.16 | Place a legacy `lobbybeautify.yml` and legacy `lobbybeautify` / `modules.lobbybeautify` keys in `config.yml`, start the server | Backups are created in `backups/`, then the obsolete file and keys are removed without touching other config. | |

## Automated checks (this workspace)

Run with JDK 21:

```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew build
```

Current build in this workspace: `./gradlew build` passed for `3.9.9`.
Jar: `build/libs/FracturedSMP-3.9.9.jar`

## Not checked yet

- Real in-game verification on a live Paper server for the v3.9.9 fixes.
- Clan selector/selection behavior with real clan data and more than three clans.
- Menu navigation, pagination and sound feedback on a live server.
- Sell GUI close-sale behavior with full inventories and edge cases.
