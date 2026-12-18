# phase4 Architecture Decision Records

Project-local decisions that only apply to phase4. The ecosystem-wide ADRs of all phax projects
live in the `meta` project under `docs/adr/` and always apply: a local ADR may add or tighten rules,
but never deactivate or weaken a global one (meta ADR-0041). Global ADRs are referenced as
"meta ADR-NNNN".

ADRs use the [MADR](https://adr.github.io/madr/) format of the `meta` project and are numbered
sequentially (`NNNN-short-title.md`). An accepted ADR is not edited in place; a changed decision
gets a new ADR that supersedes it.

| No. | Title | Status |
|-----|-------|--------|
| [0001](0001-phase4-lib-uses-phase4loggerfactory.md) | phase4-lib obtains every logger from Phase4LoggerFactory | accepted |
| [0002](0002-incoming-payloads-are-streamed.md) | Incoming payloads are never held in memory | accepted |
| [0003](0003-size-limited-reading-of-http-responses.md) | HTTP response bodies are read only through the size-limited helpers | accepted |
| [0004](0004-strict-defaults-for-new-security-settings.md) | New security-relevant settings default to the strict behaviour | accepted |
| [0005](0005-profile-module-layout.md) | One AS4 network = profile, client and servlet modules registered via SPI | accepted |
| [0006](0006-configuration-via-as4configuration.md) | Library configuration via ph-config, centralised in `AS4Configuration` | accepted |
| [0007](0007-exception-hierarchy.md) | Exception hierarchy rooted at `Phase4Exception` | accepted |
| [0008](0008-http-retries-on-the-phase4-level-only.md) | Outgoing HTTP retries happen only on the phase4 level | accepted |
