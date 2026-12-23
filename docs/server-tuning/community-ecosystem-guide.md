# FracturedSMP Community Ecosystem & Hype Playbook

## 1. Discord Server Booster Perks (Zero Pay-to-Win)
In `plugins/DiscordSRV/synchronization.yml`, map your Discord Server Booster role to a LuckPerms group `booster` (which grants `fractured.discord.booster`):
```yaml
GroupRoleSynchronizationGroupsAndRolesToSync:
  "booster": "PASTE_YOUR_DISCORD_SERVER_BOOSTER_ROLE_ID"
```
Then run these 2 LuckPerms commands once in-game:
```text
/lp creategroup booster
/lp group booster permission set fractured.discord.booster true
```
Boosters automatically unlock the `[✦ Booster]` gradient tag in `/tag` AND a lightweight cosmetic cherry-petal particle trail (automatically hidden for players who toggle Particles OFF in `/settings`).

## 2. Weekly `#clip-of-the-week` Contest Channel
1. Create a `#clip-of-the-week` channel in Discord and paste its Webhook URL into `plugins/FracturedSMP/discord.yml -> webhooks.clips`.
2. Players submit 15–30s Shorts/TikToks/Reels right from in-game using `/clip <url> [caption]`.
3. Pin this message in `#clip-of-the-week`:
   > **🎬 WEEKLY CLIP OF THE WEEK** — Submit 15–30s clips of clutches, betrayals, or Artifact steals with `/clip <url>`. Most 🔥 reactions by Sunday 8 PM wins a **Cosmetic Crate Key** + repost on official FracturedSMP Shorts/TikTok!

## 3. Pre-Launch `#team-recruitment` Channel (Open 5–7 Days Before Launch!)
Pin this roster template in `#team-recruitment`:
```text
Team Name:
Dimension Army (Vsaders / Executors / Arcs):
Playstyle (PvP / Grinding / Base Hunting):
Timezone & Voice Chat (Yes/No):
Looking For:
```
