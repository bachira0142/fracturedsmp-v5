# Migration Guide (v2.0.2 -> v3.2.0 APEX)
1. Back up your `plugins/FracturedSMP/` directory before upgrading.
2. Replace `FracturedSMP-2.0.2.jar` with `FracturedSMP-3.2.0-APEX.jar`.
3. `ShardsModule` is removed cleanly; all v2.0.2 commands remain active alongside `/fs`, `/hub`, `/market`, `/sellgui`, `/blackmarket`, `/bounty`, `/holo`, and `/npc`.
4. To enable MySQL, set `storage.type: mysql` in `config.yml`; all 20 tables auto-initialize via HikariCP.
