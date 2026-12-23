# Performance & MSPT Guardrails — v3.2.0 APEX
- **Adaptive Live-Menu Throttling**: `MenuManager` scales live refresh cadence `1x` (Normal), `2x` (Elevated >=35ms), and `3x` (Critical >=45ms), pausing corner animations automatically.
- **Scoreboard Diff-Updates**: Updates at most once per second (20 ticks) and mutates only changed team prefixes.
- **Disk Lag Reports (`/lagreport`)**: Writes timestamped TPS, MSPT, memory, world chunk/entity counts, and module health snapshots asynchronously to `plugins/FracturedSMP/lagreports/`.
