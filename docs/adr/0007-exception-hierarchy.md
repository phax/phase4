---
status: accepted
date: TODO — long-standing convention
decision-makers: Philip Helger
---

# Exception hierarchy rooted at `Phase4Exception`

## Context and Problem Statement

Callers of phase4 need to handle phase4 failures without catching unrelated exceptions, and the
retry logic needs to tell transport problems apart from other failures. Without a common base,
every module would invent its own exception types.

## Considered Options

* **A checked base class `Phase4Exception`** with one subclass per network and a dedicated
  subclass for incoming processing; transport-level problems as `IOException` subclasses.
* **Unchecked exceptions only.**
* **Plain JDK exceptions** (`IllegalStateException`, `IOException`).

## Decision Outcome

Chosen option: **checked base class plus `IOException` subclasses for transport problems**,
because callers can catch "everything from phase4" with one type, and the HTTP retry logic can
classify transport problems by type.

* Checked phase4 exceptions extend `Phase4Exception` (package `com.helger.phase4.util`).
* A network client that needs its own checked exception uses
  `Phase4<Network>Exception extends Phase4Exception` (e.g. `Phase4PeppolException`,
  `Phase4BDEWException`; the eDelivery2 client has none); errors during incoming processing use
  `Phase4IncomingException` (with an HTTP status code) and its per-network servlet subclasses.
* Problems on the transport level that the retry logic must classify extend `IOException`
  (`AS4HttpUnauthorizedException`, `AS4HttpResponseTooLargeException`, `AS4SizeLimitException`).
* Unchecked problems use `Phase4RuntimeException` or a subclass (e.g. `AS4DecompressException`).
* Exceptions that are not phase4 specific (e.g. the generic `APIParamException` for invalid REST
  API parameters in the server webapps) are not part of this hierarchy and may extend JDK
  exceptions directly.

### Consequences

* Good, because callers can catch all phase4 failures with `Phase4Exception`.
* Good, because `HttpRetryClassifier` can decide on retries by exception type.
* Bad, because checked exceptions make lambdas and streams of callers more verbose.

## More Information

* `phase4-lib` `com.helger.phase4.util.Phase4Exception`, `Phase4IncomingException`,
  `Phase4RuntimeException`; `com.helger.phase4.messaging.http.HttpRetryClassifier`.
