# Architecture Decisions — FracturedSMP v3.2.0 APEX
- **Zero Hard Dependencies**: `FracturedSMP-2.0.2.jar` had `depend: [Citizens]`, causing startup failure whenever Citizens was absent or updating for 1.21.11. v3.2.0 uses reflection-safe soft shims via `OptionalPluginBridge`.
- **Unified Reactive UI**: All 16 menus share `ReactiveMenu` diff-caching so unchanged slots never resend inventory packets during 1-second live ticks.
- **Full 2.0.2 Feature Parity + Expansion**: Every command from 2.0.2 (`/tpa`, `/msg`, `/reply`, `/settings`, `/gm`, `/vanish`, `/broadcast`, `/lagreport`, `/serverstatus`, `/audit`, `/freeze`) is preserved and upgraded with customizable `sounds.yml` and `messages.yml`.
