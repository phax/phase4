---
status: accepted
date: TODO — the own configuration files were removed in v5.0.0
decision-makers: Philip Helger
---

# Library configuration via ph-config, centralised in `AS4Configuration`

## Context and Problem Statement

phase4 used to read its own `phase4.properties` / `private-phase4.properties` files in addition to
the standard ph-config sources. Two configuration mechanisms confused users (which file wins?) and
duplicated code. Property names and their defaults were also scattered over the code base.

## Considered Options

* **ph-config only** (`application.properties`, `private-application.properties`, environment
  variables, system properties), with all library properties defined in `AS4Configuration`.
* **Own configuration files** next to ph-config.
* **Programmatic configuration only.**

## Decision Outcome

Chosen option: **ph-config only, centralised in `AS4Configuration`**, because it is the standard
mechanism of the ecosystem and gives users one place to look for every property.

* phase4-lib reads its configuration only via `AS4Configuration.getConfig ()` (replaceable with
  `AS4Configuration.setConfig (...)`); no own configuration files.
* Each library property has a `PROPERTY_<NAME>` constant, a `DEFAULT_<NAME>` constant where a
  default exists, and a typed getter in `AS4Configuration`. Property names start with `phase4.`
  and follow `phase4.<direction or area>.<name>` (e.g. `phase4.incoming.security.enforcepmode`,
  `phase4.outgoing.strict.receiptnrr`). Exception: the ecosystem-wide ph-commons settings
  `global.debug`, `global.production`, `global.nostartupinfo` and `global.datapath`, which
  `AS4Configuration` reads with their common names.
* A replaced property stays readable for one major version, with a warning, and its constant is
  deprecated for removal (as done for `phase4.incoming.duplicate.returnerror`).
* Properties that only concern one network live in a configuration class of that network's
  profile module, named `AS4<Network>Configuration`, with the same `PROPERTY_` / `DEFAULT_` /
  getter pattern and reading from `AS4Configuration.getConfig ()` (e.g. `AS4PeppolConfiguration`
  in `phase4-profile-peppol` with `phase4.peppol.inbound.reject-on-non-compliance` and
  `phase4.peppol.inbound.check-seat-id`). Their names start with `phase4.<network>.`.
* Applications (the webapp modules) have their own configuration classes (e.g. `APConfig`) on top
  of the same ph-config instance.

### Consequences

* Good, because there is one configuration mechanism and one class listing all library properties.
* Good, because environment variables and system properties work for every property.
* Bad, because `AS4Configuration` grows with every new property.

## More Information

* `phase4-lib` `com.helger.phase4.config.AS4Configuration`, `phase4-profile-peppol`
  `com.helger.phase4.profile.peppol.AS4PeppolConfiguration`; wiki page `Configuration`.
* meta ADR-0038 (deprecation policy).
