# FracturedSMP: Launch Review and Redesign Plan

Prepared by Claude · 29 December 2026 · source version 3.9.11

## Verdict

The foundation is better than most two-week plugins: money moves in database transactions, items fall back to a mailbox, and storage runs off the main thread. It is **not safe to launch yet**. There is a way for a stranger to take the leader role, passwords reach the console, and open sell menus can lose items.

Fix those first. Polish second. Save the large rebuilds for after 1 January.

This review comes from reading the docs, configs, one server log and the riskiest code paths. I did not compile it, run it or read every line.

## 1. Launch blockers

### 1.1 Anyone can become leader by changing capital letters

Your log shows the server in offline mode. There, `vsad_` and `VSAD_` get **different UUIDs**, so they are different accounts. `roles.yml` matches names **ignoring case** (`RoleConfig.configuredRoleFor`). An attacker joins with your name in other capitals, registers a new password and is given your role.

- Deny at pre-login any name that differs only in case from a known or configured name.
- Match staff roles by UUID after the first binding, not by name.
- Before opening, register every staff account yourself. An unregistered staff name can be claimed by anyone.

### 1.2 Passwords are written to the console

Your committed log `serverlogs/v2.0.3 logs.md` contains `/login` lines with the password readable. Paper logs a command before plugins receive it, so cancelling the event in `AuthModule` does not hide it.

- Today: set `commands.log: false` in `spigot.yml`, or add a log filter for `/login` and `/register`. Check that DiscordSRV console forwarding is not relaying them.
- Change that password everywhere it is used.
- Delete `serverlogs/` and `Data/` (AI session logs and a private chat) from the repo **and from git history** if it was ever pushed.

### 1.3 Items vanish from the sell menu

Nothing closes open menus on shutdown or when a module is disabled. The listeners are removed first, so items left in `/sell` are never returned. Other menus also stop being protected, so their icons can be taken.

- In `onDisable`, close every plugin menu first. During shutdown, return sell items without selling them.

### 1.4 Sell prices ignore what the item is

`priceCents` looks only at the material. An enchanted, renamed or filled item of a priced type sells for the base price. All 54 slots are sell slots and pressing Esc sells instantly.

- Refuse items with enchantments, custom names, contents or plugin data.
- Add a **Sell** button with a live total. Esc returns everything.

### 1.5 Login protection has gaps

| Gap | Fix |
| --- | --- |
| Entity interaction, armor stands, vehicles and inventory opening are not blocked before login | Block them too |
| The same IP is logged in automatically for 5 minutes | Turn off by default. Behind a proxy without IP forwarding, everyone shares one IP |
| Lockout is per account, so a troll can lock out the real owner | Lock by IP and account together |
| Minimum password length is 4 | Use 6 or more |
| A second join with the same name can kick the real player | Refuse the new connection while that name is online |

## 2. Fix before launch if at all possible

### Gameplay

- **Combat escape.** Combat tags apply only between members of two different clans. `/home`, `/warp`, `/tpa` and `/lobby` are not blocked even then. Tag all PvP and block all four in one place, inside `TeleportService`.
- **Every rejoin teleports to the lobby** (`teleport-on-join: true`). Survival players lose their spot, and relogging is an escape. Teleport on first join only.
- **Alt farming.** In offline mode every new name gets starting money and kits. Limit accounts per IP and require some playtime before `/pay` and paid-out kits.
- **Scoreboard shows a double dollar sign.** The balance already includes `$`, and `scoreboard.yml` adds another. Change `${balance}` to `{balance}`.
- **Clan cap is 3** server-wide. Confirm that is intended before players find out.

### Moderation

- **Mutes disappear on restart** because they live only in memory. Store them in the database.
- **Muted players can still use `/msg` and `/reply`.** Clan chat also does not use the mute list. Route all chat through one mute check.
- **Offline players cannot be unmuted**, since `/unmute` needs them online.
- **No ban, tempban, kick, warn, history or report** in the plugin. For launch, install a proven punishment plugin. Build your own later.

## 3. A clear identity: “Fracture”

You already have a good signature: the teal to violet gradient in the message prefix. The scoreboard uses a different blue and lime, and GUI files use old `&6` codes. Unify them.

### Palette

| Token | Color | Use |
| --- | --- | --- |
| `<brand>` | `#3FE0D0` to `#7C5CFF` | Titles, prefix, rare celebrations |
| `<accent>` | `#3FE0D0` | Clickable things |
| `<money>` | `#FFD166` | Balance, prices |
| `<good>` | `#6EE7A0` | Success |
| `<bad>` | `#FF6B7A` | Errors |
| `<muted>` | `#8A8FA3` | Explanations |

Define these once in `theme.yml` and register them as MiniMessage tags. Changing one line then recolors the whole server.

### Messages

- Action bar for quick feedback (teleport, cooldown, toggles). Chat for things worth rereading (trades, deliveries, punishments). Titles only for big moments.
- One line each, saying what happened and what to do next. Example: `✘ Need $250 more · /sell to earn`.
- Make names and commands clickable: `[Accept] [Deny]` for TPA, `[Collect]` for mailbox.

### Menus

One frame for every menu: content in the middle, navigation in the bottom row, Back always bottom left, Close always bottom center. Lore is always value, blank line, `▶ Left-click to ...`.

```
. . . . . . . . .      sell menu
. i i i i i i i .      i = item slots
. i i i i i i i .      $ = live total
. i i i i i i i .      S = sell
. . . . . . . . .      X = cancel
. X . . $ . . S .
```

- Add a `/menu` hub (also a locked hotbar item in the lobby) linking shop, sell, auction, homes, warps, kits, clans and settings. New players should never need to memorize commands.
- Auction sorts by most expensive first. Default to newest and add a sort button.

### Sound

Chest sounds on every menu, plus a click on each navigation, will tire players fast. Use short, quiet cues.

| Moment | Suggested sound |
| --- | --- |
| Click | `ui.button.click`, volume 0.25 |
| Menu open | `block.amethyst_block.chime`, volume 0.4 |
| Close | silent |
| Success | two rising `block.note_block.bell` notes |
| Error | `block.note_block.bass`, pitch 0.7 |
| Teleport countdown | `block.note_block.hat`, pitch rising each second |
| Sale or purchase | `entity.experience_orb.pickup` |

Play confirm sounds by action. Today `ConfirmMenu` plays the purchase sound even when the action is deleting a home.

### Animation

Use one shared ticker that runs only while something is animating.

- **Menu open:** fill the border from the center outward over 4 ticks, on first open only.
- **Teleport:** a small particle ring during warmup and a burst on arrival, visible only nearby.
- **Sell and earnings:** count the total up over half a second.
- **First join:** title, one firework with no damage, starter kit and a three-step checklist.

### What keeps players coming back

In order of value after launch: daily login streak, first-day quests (sell, set a home, join a clan), playtime rewards, kill and playtime leaderboards, auction “your item sold” summary on join.

## 4. Configuration and clutter

- `ConfigManager` is 1,142 lines and `config.yml` repeats settings that also live in split files (for example lobby join teleport). Give every setting exactly one home: `config.yml` for global switches, one file per module.
- The “admin commands disabled” check reads **six different key spellings** (`CommandService`). Keep one.
- `modules.yml` is described as “only a readable list”. A file that looks editable but does nothing should be removed.
- Delete `AnimationService.teleportCountdown`. Nothing calls it, and its cancel handle would only cancel the first step.
- Remove `report.md` and old release plans from the repo. The README says 3.9.10 and the build says 3.9.11.

## 5. Code quality and performance (after launch)

| Area | Now | Target |
| --- | --- | --- |
| Clans | `ClanModule` is 3,584 lines | Split into service, repository, commands, war, combat, listeners |
| Combat | Lives inside clans | Its own module that teleports and commands ask |
| Menus | Sell menu bypasses the menu base class | One framework with a shared close and shutdown path |
| Totem check | Scans every inventory each second | React to pickup, click and join events |
| Startup queries | Clans and lobby block the main thread with `join()` | Fine at startup, keep them out of reload |
| Tests | No coverage of the auth and role takeover path | Add tests for case variants, sell filtering and mutes |

Performance rules to keep: no database work on the main thread, no per-tick loops over all players, cache scoreboard lines (already done), and check with `/spark profiler` using real players.

## 6. Plan to launch

| When | Do |
| --- | --- |
| 29 Dec | 1.1 and 1.2, clean the repo, back up the database |
| 30 Dec | 1.3 to 1.5, combat teleport block, rejoin teleport, persistent mutes |
| 31 Dec | Scoreboard fix, sounds, palette, message pass. Test with 3 to 5 friends. Freeze code by evening |
| 1 Jan | Launch. Watch console, spark and the audit log. No hotfixes without a backup |
| Week 1 | `/menu` hub, animations, punishments |
| Weeks 2 to 4 | Clan split, config cleanup, retention features |

### Test before opening

1. Join with your name in different capitals. It must be refused.
2. Run `/login` and search the console for the password.
3. Stop the server with items in `/sell`. They must survive.
4. Fight, then try `/home`, `/warp`, `/tpa`, `/lobby` and logging out.
5. Mute someone, restart, and check chat and `/msg`.
6. Spam-click buy on one auction with two accounts.

Your log also shows YAML errors in `messages.yml` and `roles.yml`. It is from version 2.0.3, so confirm the current jar starts with a clean console.
