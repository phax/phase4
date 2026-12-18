---
status: accepted
date: 2026-12-18
decision-makers: Philip Helger
consulted:
informed:
---

# phase4-lib obtains every logger from Phase4LoggerFactory

## Context and Problem Statement

phase4 lets an application add a per-thread prefix and suffix to every log message phase4
writes, for example the ID of the message currently being processed
(`Phase4LogCustomizer.setThreadLocalLogPrefix` / `setThreadLocalLogSuffix`, see
[#320](https://github.com/phax/phase4/issues/320), since 3.1.0-beta3). This only works if each
log call goes through a logger that applies the customisation. A class that gets its logger
directly from SLF4J's `LoggerFactory` silently writes messages without the prefix and suffix,
and nothing in the build notices it.

## Considered Options

* **`Phase4LoggerFactory` everywhere in phase4-lib** - every logger is created via
  `Phase4LoggerFactory.getLogger (...)`, which wraps the SLF4J logger in a
  `Phase4DelegatedLogger`.
* **Plain SLF4J `LoggerFactory`, customisation via MDC** - leave the prefix/suffix to the
  logging backend (SLF4J MDC plus a layout pattern).
* **Mixed** - use `Phase4LoggerFactory` only where the prefix is known to matter.

## Decision Outcome

Chosen option: **`Phase4LoggerFactory` everywhere in phase4-lib**, because it is the only
option that guarantees the customisation for every message, independent of the logging backend
and its configuration of the application.

The rule for the `src/main/java` and `src/test/java` code of phase4-lib:

* Loggers MUST be obtained via `Phase4LoggerFactory.getLogger (Class)` or
  `Phase4LoggerFactory.getLogger (String)`:
  `private static final Logger LOGGER = Phase4LoggerFactory.getLogger (Foo.class);`
  The declared type stays `org.slf4j.Logger`.
* `org.slf4j.LoggerFactory` MUST NOT be used. The only exception is
  `Phase4LoggerFactory` itself, which wraps it.
* Other logging APIs (`java.util.logging`, `System.Logger`, Log4j, Commons Logging) MUST NOT be
  used either.

### Consequences

* Good, because the thread-local log prefix and suffix are applied to every log message of
  phase4-lib.
* Good, because there is one place (`Phase4LoggerFactory`) to change if the log customisation is
  extended.
* Bad, because a plain `LoggerFactory.getLogger` compiles and works, so a violation is only found
  by a review or a check (see below).
* Bad, because every log call goes through one more delegation (`Phase4DelegatedLogger`), which is
  negligible compared to the logging itself.

## More Information

* Source: `phase4-lib/src/main/java/com/helger/phase4/logging/` (`Phase4LoggerFactory`,
  `Phase4DelegatedLogger`, `Phase4LogCustomizer`).
* Check: `grep -rn 'org.slf4j.LoggerFactory' phase4-lib/src` must only list
  `Phase4LoggerFactory.java`.
* The other phase4 modules follow the same pattern today, but this ADR only makes it mandatory
  for phase4-lib.
* Ecosystem-wide logging style (inline string concatenation, `LOGGER` naming, debug guard):
  meta ADR-0007 (`meta/docs/adr/0007-slf4j-inline-string-concatenation.md`).
