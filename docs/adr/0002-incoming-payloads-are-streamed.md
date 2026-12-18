---
status: accepted
date: TODO — implemented for v5.0.0 (issue #414)
decision-makers: Philip Helger
---

# Incoming payloads are never held in memory

## Context and Problem Statement

Peppol, HR eDelivery and DBNAlliance messages can carry very large business documents. Until v5 the
message processor SPIs read the whole payload into a `byte []` and parsed it into a JAXB tree, so
the heap had to hold the document several times. A 256 MB document needed far more than 1 GB of
heap; several parallel messages made this worse (issue #414).

## Considered Options

* **Stream the payload**: read only the envelope (SBDH / XHE header) with a streaming parser and
  give the handler an object that re-opens the payload on every read.
* **Keep the `byte []` copy** and require more heap.
* **Spool to a temporary file but still hand a `byte []` to the handler.**

## Decision Outcome

Chosen option: **stream the payload**, because memory use then no longer depends on the document
size (a 256 MB SBD was processed with 64 MB of heap).

* Pass 1 reads the SBDH / XHE with `extractDataStreaming (InputStream)` from peppol-commons; the
  business message / payload content is skipped with a `ShallowXMLStreamReader` (ph-xml). The
  stream is wrapped in `AS4ReadErrorRecordingInputStream` so a read failure is still reported as
  `EBMS_DECOMPRESSION_FAILURE`.
* The handler SPIs get `Phase4PeppolIncomingSBD`, `Phase4HREDeliveryIncomingSBD` or
  `Phase4DBNAllianceIncomingXHE` (based on `AS4IncomingDocument` / `AS4IncomingJAXBDocument`),
  which re-open the attachment's source stream on every read. Incoming attachments are always
  readable multiple times (temporary file or in-memory copy).
* No `byte []` copy of the payload is added in these SPIs, and the data objects passed to the
  handlers (`PeppolSBDHData`, `HREDeliverySBDHData`, `DBNAllianceXHEData`) contain no business
  message, only its root element name.
* New profiles with large payloads follow the same pattern.

### Consequences

* Good, because large documents no longer cause `OutOfMemoryError`s.
* Good, because handlers can copy the payload to storage without ever holding it in memory.
* Bad, because the payload is read and parsed at least twice (header pass plus the handler).
* Bad, because the payload must be consumed inside the handler method: the temporary files are
  deleted after processing.
* Bad, because it changed the handler SPI signatures (breaking change in v5.0.0).

## More Information

* `phase4-lib` `com.helger.phase4.incoming.IAS4IncomingDocument`, `AS4IncomingDocument`,
  `AS4IncomingJAXBDocument`, `com.helger.phase4.attachment.AS4ReadErrorRecordingInputStream`.
* Wiki page `Incoming Payload Streaming`; `CLAUDE.md` section "Incoming Payload Streaming".
