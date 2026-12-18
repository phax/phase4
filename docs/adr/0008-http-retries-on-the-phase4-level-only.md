---
status: accepted
date: TODO — consolidated in v4.9.0 (issue #416)
decision-makers: Philip Helger
---

# Outgoing HTTP retries happen only on the phase4 level

## Context and Problem Statement

An outgoing AS4 message must not be sent more often than configured: every retry is a new
transmission that the receiver may have to detect as a duplicate. Apache HttpClient has its own
automatic retries (e.g. for HTTP 429 and 503 and for some I/O errors). Combined with phase4's own
retries, a single message could be transmitted many more times than configured, and the
retries were invisible to phase4's logging, dumping and telemetry.

## Considered Options

* **Retries only in phase4** (`BasicHttpPoster.sendGenericMessageWithRetries` with
  `HttpRetrySettings`), automatic retries of HttpClient disabled.
* **Retries only in HttpClient.**
* **Both layers retry.**

## Decision Outcome

Chosen option: **retries only in phase4**, because only phase4 knows the AS4 semantics (SOAP
Faults with a permanent disposition, receipts, duplicate handling) and can log, dump and trace
every attempt.

* `HttpRetryClassifier` decides per exception and HTTP status code whether a retry is feasible
  (`EHttpRetryClassification`); a response handler can veto the retry of the current response
  with `HttpRetryVeto.vetoRetry ()`.
* All phase4 `*HttpClientSettings` classes and `BasicHttpPoster.createDefaultHttpClientFactory ()`
  call `setDisableAutomaticRetries (true)`. New profiles do the same.
* SMP lookups happen once, outside the HTTP retry loop; their retry feasibility is decided by
  `SMPRetryClassifier` (phase4-dynamic-discovery).
* Exception: `Phase4PeppolCRLHttpClientSettings` re-enables the automatic retries, because CRL
  downloads are not retried on the phase4 level.

### Consequences

* Good, because the number of transmissions per message is exactly what is configured.
* Good, because every attempt is visible in logs, dumps and telemetry.
* Bad, because every new `HttpClientSettings` subclass must remember to disable the automatic
  retries; nothing enforces it.

## More Information

* `phase4-lib` `com.helger.phase4.messaging.http.BasicHttpPoster`, `HttpRetrySettings`,
  `HttpRetryClassifier`, `HttpRetryVeto`; `phase4-dynamic-discovery` `SMPRetryClassifier`.
* `CLAUDE.md` section "HTTP Retries".
* Related: [ADR-0003](0003-size-limited-reading-of-http-responses.md).
