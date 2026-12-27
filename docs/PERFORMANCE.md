# Performance

FracturedSMP v2.0.0 performance model, monitoring, and guardrails.

## Scheduling Model

All I/O (database reads/writes, file writes) is offloaded from the Minecraft main thread:

- **SQLite**: one serialized connection on a dedicated worker thread; reads run on a shared executor, writes are queued behind the same writer thread so ordering is guaranteed without SQLITE_BUSY contention.
- **MySQL**: HikariCP pool (max 8, min 2) backed by a fixed 4-thread executor. All `storage.execute()` / `storage.transaction()` calls return `CompletableFuture`; callers never block the server thread.
- **File I/O**: config load/save and plugin data files run on the same worker thread as SQLite writes.

Scheduled repeating tasks use Bukkit's scheduler with explicit tick intervals; long-running or repeating work should prefer `runTaskTimerAsynchronously` where thread-safe.

## Staff Panel Refresh Cost

`StaffMenu` auto-refreshes every 20 ticks (1 second). Each refresh reads:
- TPS / MSPT (from `TimingRegistry`, O(1))
- Online player count (O(1))
- Memory usage (O(1))

No per-player iteration or chunk scanning is performed in the refresh loop, so cost is constant regardless of server size.

## TimingRegistry

`TimingRegistry` records command execution nanoseconds per command name with a ring buffer (default 1000 samples per command). It is lock-free per command slot and safe to call from any thread. `/lagreport` dumps:

- Server TPS and average MSPT
- Heap / non-heap memory usage
- Loaded chunks and entities
- Storage health (provider type, connection status)
- Module statuses (enabled/disabled per module)
- Pending scheduler tasks grouped by plugin
- Timing snapshots (p50 / p95 / max ms per command)

No alert broadcast fires on threshold breach yet; the alerting path is deferred post-v2.0.0.

## Database Performance

- Player row reads are point queries by UUID (indexed PK).
- Team reads/writes are point queries by team name (indexed unique).
- Ledger inserts append-only; balance lookups are point queries on `players.balance_cents`.
- No full-table scans in any module code path.

## Memory

The plugin holds no per-player caches beyond short-lived menu sessions (GUI state) and active boss bars / holograms. Menu sessions are cleared on close; boss bars and holograms are removed on player quit.

## Measurement

Run `/lagreport` while the server is under load to capture a snapshot. Compare baseline (no modules enabled) against target configuration to identify regressions.
