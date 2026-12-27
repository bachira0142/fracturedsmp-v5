# FracturedSMP v3.6.0 Test Checklist

Use this checklist on a test Paper server after you install the new jar.
Mark each row `P` (pass) or `F` (fail). Write a short note when something fails.

## 0. Setup

1. Stop the server. Put `FracturedSMP-3.6.0.jar` in `plugins/`.
2. Start the server.
3. Check the console. There must be no `Module ... failed` lines and no `Could not register command` lines.
4. Check `plugins/FracturedSMP/`. It should contain `config.yml`, `roles.yml`, `messages.yml`, and the split config files: `auth.yml`, `clans.yml`, `dimensions.yml`, `kits.yml`, `lobby.yml`, `scoreboard.yml`.
5. Check the database file exists at `<server>/fracturedsmp/fracturedsmp.db` (outside `plugins/`).
6. Join with a normal test account. Keep an admin account ready too.

## 1. v3.6.0 fixes and new features

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 1.1 | As a clan leader, run `/clan announce Hello team` | The message appears in clan chat for online clan members. You also get the announce title/subtitle and notification sound. No "missing message" error appears. | |
| 1.2 | Run `/npc create testnpc` as an admin, then look at the NPC location | The NPC spawns and is visible in the world. `/npc list` shows it. | |
| 1.3 | Move away, come back, and restart the server. Then check the NPC again | The NPC is still there after chunk unload/load and after restart. Clicking it still works if an action is bound. | |
| 1.4 | Run `/homes` and click `Create Home` (lime button). Type a name in chat (for example `base`) | The home is saved at your current location. You get the normal home-set message. The menu refreshes and shows the new home. | |
| 1.5 | In `/homes`, left-click a home | You teleport to that home (normal warmup/teleport rules apply). | |
| 1.6 | In `/homes`, shift-right-click a home and confirm | The home is deleted. It disappears from the menu. | |
| 1.7 | Open `/orders`. Click `Search Orders`, then type an item keyword | The orders GUI opens again and shows only matching active orders. | |
| 1.8 | Open `/orders`. Click `My Orders` | The GUI shows only your active orders. Clicking one of your orders asks to cancel it; confirming cancels it. | |
| 1.9 | As another player, click a normal active order listing and confirm the fill | The fill works as before (items taken, money paid, order updated). | |
| 1.10 | Open `/ah`. Click `Search Auction`, then type an item keyword | The auction GUI opens again and shows only matching active listings. | |
| 1.11 | Open `/ah`. Click `My Listings` | The GUI shows only your active listings. Clicking one asks to cancel it; confirming cancels it and returns the item by the normal mailbox flow. | |
| 1.12 | As another player, buy a normal auction listing | Buying works as before (money, delivery, listing removed). | |
| 1.13 | As an admin, run `/tpdimension overworld`, `/tpdimension nether`, `/tpdimension end` | You teleport to that dimension. A teleport sound plays. The location is random (not always spawn). | |
| 1.14 | As a player with the server leader role (and `fractured.teleport.dimension`), run `/tpdimension overworld` | The command works. | |
| 1.15 | As a normal player without `fractured.teleport.dimension`, run `/tpdimension overworld` | The command is denied. | |
| 1.16 | Check tab completion for `/tpdimension` | It suggests `overworld`, `nether`, `end`. | |

## 2. Split config files

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 2.1 | Open `plugins/FracturedSMP/auth.yml`, `clans.yml`, `dimensions.yml`, `kits.yml`, `lobby.yml`, `scoreboard.yml` | Each file exists and has its own section. | |
| 2.2 | Change a value in `clans.yml` (for example `clans.rtp.min-radius`), run `/fs reload`, then test `/rtp` | The new value is used. | |
| 2.3 | Change a value in `lobby.yml` (for example a lobby setting), run `/fs reload` | The new value is used. No config warning for a valid value. | |
| 2.4 | Change a scoreboard setting in `scoreboard.yml`, run `/fs reload` | The scoreboard updates to the new setting. | |
| 2.5 | (Upgrade case) Start from an older server config that still has old values in `config.yml` but no split values yet | On startup/reload, values are copied into the split files. Existing behavior stays the same. | |

## 3. NPC regression checks

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 3.1 | `/npc create shop` as admin | NPC is created and listed by `/npc list`. | |
| 3.2 | `/npc shop /ah` then right-click the NPC | The player runs `/ah`. | |
| 3.3 | `/npc shop /orders` then right-click the NPC | The player runs `/orders`. | |
| 3.4 | `/npc shop rtp` then right-click the NPC | The player uses RTP behavior. | |
| 3.5 | `/npc remove shop` | NPC is removed and does not come back after restart. | |

## 4. Lobby, auth, and clan flow

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 4.1 | Register or log in with a normal player | Auth works. After login, clan selection opens when enabled. | |
| 4.2 | Pick a clan in the selection menu | The player joins the clan. The confirmation flow works. | |
| 4.3 | `/lobby` as a normal player | Teleports to lobby spawn (if spawn is safe and set). | |
| 4.4 | Break/place/drop in lobby as a normal player | Blocked by lobby protection rules. | |
| 4.5 | `/clan announce <message>` as clan leader | Works with no missing-message error (same as 1.1). | |

## 5. Console and reload

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 5.1 | Console: `fs status` | Status output appears. No unknown-command error. | |
| 5.2 | Console: `fs reload` | Reload completes. No warnings for valid config. | |
| 5.3 | Console: `fsreload` | Reload completes. | |
| 5.4 | After reload, test `/login`, `/rtp`, `/clan`, `/lobby`, `/homes`, `/orders`, `/ah`, `/tpdimension` | Commands still work. | |

## 6. GUI and sound sanity checks

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 6.1 | Open `/homes`, `/orders`, `/ah`, `/warp`, `/kits` (if enabled) | Menus open. Borders/navigation buttons look normal. No broken item names. | |
| 6.2 | Click normal buttons in those menus | You hear one click sound per action (not repeated spam). | |
| 6.3 | Trigger a success action (for example create home, cancel own listing) | Success sound plays once. | |
| 6.4 | Trigger a blocked/error action (for example invalid home create, no permission) | Error/blocked feedback is clear. No sound spam. | |
| 6.5 | Turn sounds off in `/settings` (if available) and click menus again | Plugin sounds do not play for that player. | |

## 7. Safety checks

| # | Do this | Expected | P/F |
| --- | --- | --- | --- |
| 7.1 | `/tpdimension` in Nether | Player lands on a safe place. Check this carefully (Nether roof/lava risk). | |
| 7.2 | `/tpdimension` in End | Player lands on a safe place and does not fall into void. | |
| 7.3 | Use `/orders` and `/ah` search with empty input/cancel | Prompt cancels cleanly. No error in console. | |
| 7.4 | Use `/homes` create with an invalid/too-long name | The normal validation/limit message appears. No data corruption. | |

## Automated checks (already run for this build)

Run with JDK 21:

```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew clean compileJava test checkstyleMain spotlessCheck build
```

- Result in this workspace (v3.6.0): `compileJava`, `test`, `checkstyleMain`, `spotlessCheck`, and `build` passed on JDK 21.
- Jar: `build/libs/FracturedSMP-3.6.0.jar`
- Local copy: `/home/vsad/Assets/Development/FractureSMPPlugin/FracturedSMP-3.6.0.jar`

## Not checked yet (needs live server)

- Real in-game NPC visibility and click behavior after chunk load/restart.
- `/tpdimension` safety in Nether/End and permission behavior for server leader vs clan-leader role.
- `/homes` create prompt flow in chat and menu refresh behavior.
- `/orders` and `/ah` search, My Listings/My Orders, cancel, and normal buy/fill flows in a real GUI session.
- Clan announce showing no missing-message error in real chat/title.
- Sound volume/spam feel in real gameplay.
- Split-config migration on an old existing server install.
