---
status: accepted
date: TODO — introduced in v5.0.0
decision-makers: Philip Helger
---

# HTTP response bodies are read only through the size-limited helpers

## Context and Problem Statement

The response to an outgoing AS4 message comes from a remote party and can be arbitrarily large.
Reading it with `EntityUtils.toByteArray (HttpEntity)` has no limit, so a malicious or broken
receiver can exhaust the heap. The variants with a limit, `EntityUtils.toByteArray (HttpEntity, int)`
and `EntityUtils.toString (HttpEntity, int)`, silently **truncate** the body, which leads to
confusing parse errors instead of a clear failure.

## Considered Options

* **Central helpers** that read at most a configured number of bytes and fail with a dedicated
  exception when the limit is exceeded.
* **`EntityUtils` with a limit** (truncates silently).
* **No limit.**

## Decision Outcome

Chosen option: **central helpers**, because they protect the heap and turn an oversized response
into a clear, classified error.

* Response bodies are read into memory only via `GenericAS4HttpResponseHandler.getEntityBytes (...)`
  or `getEntityString (...)`, limited by the configuration property
  `phase4.outgoing.response.maxsize.bytes` (default 100 MB).
* `EntityUtils.toByteArray` / `EntityUtils.toString` are not called anywhere else, neither with nor
  without a limit.
* An oversized response raises `AS4HttpResponseTooLargeException`, which `HttpRetryClassifier`
  classifies as `NO_RETRY`.

### Consequences

* Good, because a remote party cannot exhaust the heap through the response body.
* Good, because an oversized response is a clear error instead of a truncated document.
* Bad, because the limit must be raised by configuration for legitimate very large synchronous
  responses.

## More Information

* `phase4-lib` `com.helger.phase4.messaging.http.GenericAS4HttpResponseHandler`,
  `com.helger.phase4.messaging.http.AS4HttpResponseTooLargeException`,
  `com.helger.phase4.config.AS4Configuration.getOutgoingResponseMaxSizeBytes ()`.
* Check: `grep -rn 'EntityUtils.to' */src/main/java` lists only `GenericAS4HttpResponseHandler`.
* Related: [ADR-0008](0008-http-retries-on-the-phase4-level-only.md).
