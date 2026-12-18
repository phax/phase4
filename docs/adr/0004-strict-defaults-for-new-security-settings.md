---
status: accepted
date: 2026-12-18
decision-makers: Philip Helger
---

# New security-relevant settings default to the strict behaviour

## Context and Problem Statement

phase4 handles signed and encrypted messages between organisations. Many checks can be relaxed by
configuration for interoperability with lenient partners. When a new check is lenient by default,
most installations never switch it on, and the protection exists only on paper. Changing existing
defaults, on the other hand, is a breaking change for existing installations.

## Considered Options

* **Strict default for every new security-relevant setting**, with an explicit opt-out.
* **Lenient default** with an opt-in for the strict behaviour.
* **No configuration** at all for security checks.

## Decision Outcome

Chosen option: **strict default with an explicit opt-out, for new settings only**, because it makes
new protections effective in every installation while leaving the behaviour of existing settings
unchanged.

* A new setting that enables, disables or relaxes a security check (signature, encryption,
  certificate validity / trust / revocation, receipt NRR, size limits, compliance checks) defaults
  to the strict behaviour.
* The lenient behaviour is available through a configuration property (and, where there is a
  builder, a builder method), and its Javadoc and the wiki say why relaxing it is risky.
* Checks that a network profile mandates are not configurable at all (e.g. the incoming signature
  and encryption requirements of `IAS4Profile`).
* The default of an **existing** setting is only changed in a major version and is then listed on
  the wiki page `Migrations` (as done in v5.0.0 for `phase4.incoming.security.enforcepmode`, the
  key store type and the receipt NRR check).

### Consequences

* Good, because new protections work in every installation without extra configuration.
* Good, because the opt-out is explicit and visible in the configuration.
* Bad, because a new strict check can reject messages from lenient partners after an update until
  the operator relaxes it.

## More Information

* Examples: `phase4.outgoing.strict.receiptnrr` (default `true`),
  `phase4.outgoing.response.maxsize.bytes`, `IAS4Profile.getIncomingSignatureRequirement ()` /
  `getIncomingEncryptionRequirement ()`.
* meta ADR-0038 (deprecation and breaking-change policy).
