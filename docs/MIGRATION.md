# Migration Guide: v1.0.0 → v2.0.0

## Overview

v2.0.0 is backward-compatible for players and server operators. All existing data, config sections, and permissions continue to work. New features are opt-in.

## Configuration Changes

### New sections in `config.yml`

| Section | Default | Purpose |
|---|---|---|
| `storage.type` | `sqlite` | `sqlite` or `mysql` |
| `storage.mysql.host` | `localhost` | MySQL host (only used if `storage.type: mysql`) |
| `storage.mysql.port` | `3306` | MySQL port |
| `storage.mysql.database` | `fracturedsmp` | MySQL database name |
| `storage.mysql.username` | `fracturedsmp` | MySQL username |
| `storage.mysql.password` | `""` | MySQL password |
| `optionalPlugins.enabled` | `[citizens, dynmap, essentialsx]` | Optional plugins detected at startup |
| `modules.teams.enabled` | `true` | Teams module toggle |

### Existing config unchanged

All v1.0.0 config keys (`modules.<id>.enabled`, `economy`, `roles`, etc.) remain unchanged.

## Database Changes

### New table: `teams`

Added to both SQLite and MySQL schemas. Auto-created on first startup with v2.0.0. No data migration required.

```sql
-- SQLite
CREATE TABLE IF NOT EXISTS teams (
    name TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    prefix TEXT NOT NULL DEFAULT '',
    suffix TEXT NOT NULL DEFAULT '',
    color TEXT NOT NULL DEFAULT 'white',
    members TEXT NOT NULL DEFAULT '[]',
    created_by TEXT NOT NULL,
    created_at INTEGER NOT NULL
);

-- MySQL
CREATE TABLE IF NOT EXISTS teams (
    name VARCHAR(64) PRIMARY KEY,
    display_name VARCHAR(64) NOT NULL,
    prefix VARCHAR(32) NOT NULL DEFAULT '',
    suffix VARCHAR(32) NOT NULL DEFAULT '',
    color VARCHAR(32) NOT NULL DEFAULT 'white',
    members JSON NOT NULL DEFAULT '[]',
    created_by VARCHAR(64) NOT NULL,
    created_at BIGINT NOT NULL
);
```

No existing tables were altered. Player, ledger, and shard tables are unchanged.

## Permissions

New permissions added in `plugin.yml`:

| Permission | Default | Description |
|---|---|---|
| `fracturedsmp.team` | `true` | Base team command access |
| `fracturedsmp.team.create` | `op` | Create a team |
| `fracturedsmp.team.invite` | `true` | Invite players to your team |
| `fracturedsmp.team.leave` | `true` | Leave your team |
| `fracturedsmp.team.list` | `true` | List all teams |
| `fracturedsmp.npc.create` | `op` | Create Citizens NPCs (requires Citizens) |
| `fracturedsmp.staff.tps` | `op` | View TPS in staff panel |

Existing permissions are unchanged.

## Commands

### New commands

- `/team <create|invite|leave|list|info|disband> [args]` — team management (requires `modules.teams.enabled`)
- `/npc create <name> [command]` — Citizens NPC creation (requires Citizens + `optionalPlugins.enabled` includes citizens)

### Changed commands

None. All v1.0.0 commands behave identically.

## Plugin Dependencies

### Citizens soft dependency

Citizens is now declared as a `softdepend` in `plugin.yml`. The plugin compiles and runs without Citizens installed. When Citizens is present on the server, the `citizens-npcs` module binds to it at runtime via reflection and `/npc create` becomes available.

To use Citizens NPCs:
1. Install Citizens on the server.
2. Ensure `citizens` is in `optionalPlugins.enabled` (default includes it).
3. Reload or restart the plugin.

## Chat Name Highlighting

Player names in chat are now colored by role tier using MiniMessage:

| Role | Color |
|---|---|
| OWNER | dark_red |
| ADMIN | red |
| MOD | gold |
| HELPER | green |
| default | white |

This replaces legacy section-sign color codes. No config change is required; the change is automatic.

## Dropped Features

The following v2.0.0-planned items were removed from scope and are **not** present in v2.0.0:

- AFK area
- Shards features beyond the existing shards module
- Hoverboards (replaced by boss bars + holograms)
- Full animations / particle system

## Verification

After upgrading:

1. Start the server with v2.0.0.
2. Confirm `config.yml` gained the new sections (regenerated on first run).
3. Run `/modules` to confirm `teams` is enabled.
4. Run `/team list` to confirm team commands work.
5. Run `/lagreport` to confirm storage health and module statuses.
6. If using Citizens, confirm `/npc create` is available.

## Rollback

To roll back to v1.0.0, simply replace the jar with the v1.0.0 build and restart. v2.0.0 does not modify existing tables, so v1.0.0 will read the `teams` table as unknown and ignore it. No data loss.
