# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

phase4 is an embeddable, lightweight Java library to send and receive AS4 (Applicability Statement 4) messages. It implements the EBMS 3.0 / AS4 messaging standard with support for multiple network profiles (Peppol, BDEW, CEF, ENTSOG, etc.). Version 5.0.0-SNAPSHOT, Java 21+.

## Build Commands

```bash
# Full build (compile + test)
mvn clean install

# Build without tests
mvn clean install -DskipTests

# Build a single module
mvn clean install -pl phase4-lib -DskipTests

# Build a module and its dependencies
mvn clean install -pl phase4-peppol-client -am -DskipTests

# Run a single test class
mvn test -pl phase4-lib -Dtest=com.helger.phase4.model.pmode.PModeTest

# Run a single test method
mvn test -pl phase4-lib -Dtest=com.helger.phase4.model.pmode.PModeTest#testBasic

# JAXB code generation (phase4-lib only, runs during generate-sources)
mvn generate-sources -pl phase4-lib
```

Tests use JUnit 4. Some integration tests require an embedded Jetty server (ph-oton-jetty).

The forbidden-apis plugin (`check` and `testCheck`, signatures from `com.helger:parent-pom` plus `ph-forbidden-apis`) is activated in the root `pom.xml` and fails the build on a violation, also in test code. Use the ph-commons replacements (`PDTFactory.getCurrent...` instead of `X.now ()`, `NonBlockingByteArrayOutputStream`, `StringHelper.getExploded...` / `StringReplace.replaceAll`, a `LOGGER` instead of `System.out`). Class `<excludes>` there are only for unavoidable cases (`java.security.Provider` extends `java.util.Properties`, tests using `com.sun.net.httpserver`, BouncyCastle `PEMParser`) and each group carries a comment with the reason.

## Module Architecture

### Core
- **phase4-lib** - Core AS4 library: SOAP/EBMS marshalling, crypto (WSS4J), PMode model, incoming request handling, outgoing client, servlet integration. Everything else depends on this.

### Profile Modules (one per AS4 network)
- **phase4-profile-{name}** - Profile definition, PMode factory, validation. Registers via SPI (`IAS4ProfileRegistrarSPI`).
- **phase4-{name}-client** - Sender utilities for the profile (e.g., `Phase4PeppolSender`).
- **phase4-{name}-servlet** - Incoming message handler SPI implementation for the profile.

Profiles: `peppol`, `bdew`, `cef`, `edelivery2`, `dbnalliance`, `entsog`, `euctp`, `hredelivery`, `eudamed` (client-only).

### Webapps
- **phase4-test-webapp**, **phase4-server-webapp**, **phase4-peppol-webapp** - Deployable WARs for testing/production.

### Other
- **phase4-bom** - Bill of Materials with all phase4 library artefacts (no test or webapp modules). Add new library modules there too.
- **phase4-test** - Shared test utilities and resources.
- **phase4-dynamic-discovery** - SMP-based dynamic discovery support.

## Key Source Paths (within phase4-lib)

| Path (under `src/main/java/com/helger/phase4/`) | Purpose |
|---|---|
| `incoming/AS4RequestHandler.java` | Core incoming message processing (2200 lines) |
| `incoming/AS4IncomingHandler.java` | Incoming message parsing and security validation |
| `sender/AbstractAS4UserMessageBuilder.java` | Base class for building outgoing user messages |
| `client/AbstractAS4Client.java` | Base client with crypto, retry, HTTP configuration |
| `servlet/AS4Servlet.java` | POST endpoint, delegates to `AS4XServletHandler` |
| `model/pmode/PMode.java` | PMode configuration model (parties, MEP, legs) |
| `mgr/MetaAS4Manager.java` | Global singleton managing all sub-managers |
| `profile/IAS4ProfileRegistrarSPI.java` | SPI interface for profile auto-discovery |
| `crypto/` | WSS4J integration, signing/encryption params, key management |

## Architecture Decision Records
Project-local ADRs are in `docs/adr/` (index in `docs/adr/README.md`): logger creation, payload streaming, size-limited response reading, strict defaults for new security settings, profile module layout, configuration via `AS4Configuration`, exception hierarchy, HTTP retries on the phase4 level only. The ecosystem-wide ADRs in `../meta/docs/adr/` always apply; a local ADR may add or tighten rules but never deactivate a global one (meta ADR-0041).

## Key Architectural Patterns

### Profile SPI System
Profiles register via Java ServiceLoader (`META-INF/services/com.helger.phase4.profile.IAS4ProfileRegistrarSPI`). Adding a profile JAR to the classpath auto-registers it. Each profile provides: ID, validator, PMode template factory, and PMode ID provider.

### Manager Factory
`MetaAS4Manager` uses `IAS4ManagerFactory` to create sub-managers (PMode, MPC, duplicate detection, timestamps). Two implementations: `AS4ManagerFactoryInMemory` (development) and `AS4ManagerFactoryPersistingFileSystem` (production, XML files).

### Message Flow
- **Sending**: Profile-specific sender (e.g., `Phase4PeppolSender`) -> `AbstractAS4UserMessageBuilder` -> `AbstractAS4Client` -> HTTP POST with SOAP+attachments
- **Receiving**: `AS4Servlet` -> `AS4XServletHandler` -> `AS4RequestHandler` (parses SOAP, validates security, invokes `IAS4IncomingMessageProcessorSPI` implementations)

### HTTP Accept Header
Every outgoing AS4 request carries `Accept: <SOAP mime type>, multipart/related, */*;q=0.1` (`ESoapVersion.getHttpAcceptHeaderValue ()`, #422). It is added to the custom HTTP header map in `AbstractAS4Client.sendMessageWithRetries` (only if no `Accept` is present yet) and for asynchronous responses in `AS4RequestHandler` - not in `BasicHttpPoster`, so that custom `IHttpPoster` implementations and the outgoing dumpers see it too. `BasicHttpPoster` applies the `Accept` from the map only after the HTTP customizer, only if the customizer set none, and never quoted. The `Accept` header of incoming requests is deliberately ignored (never HTTP 406).

### Incoming Payload Streaming
The Peppol, HR eDelivery and DBNAlliance message processor SPIs never read the payload into memory (#414). Pass 1 reads the SBDH/XHE with `extractDataStreaming (InputStream)` from peppol-commons (a `ShallowXMLStreamReader` from ph-xml skips the business message / payload contents, but the whole document is parsed); the stream is wrapped in `AS4ReadErrorRecordingInputStream`, so that a read failure is still reported as `EBMS_DECOMPRESSION_FAILURE`. The handler SPIs then get `Phase4PeppolIncomingSBD` / `Phase4HREDeliveryIncomingSBD` / `Phase4DBNAllianceIncomingXHE` (based on `AS4IncomingJAXBDocument` in phase4-lib), which re-open the attachment's source stream provider on every read - incoming attachments are always readable multiple times (temporary file or in-memory copy). Keep it that way: never add a `byte []` copy of the payload in these SPIs. The data objects passed to the handlers (`PeppolSBDHData` etc.) contain only the business message name, not the business message.

### HTTP Retries
Outgoing HTTP retries happen only on the phase4 level, in `BasicHttpPoster.sendGenericMessageWithRetries`, configured by `HttpRetrySettings`. `HttpRetryClassifier` decides per exception and HTTP status code whether a retry is feasible (`EHttpRetryClassification`). A response handler can veto the retry of the current response via `HttpRetryVeto.vetoRetry ()` (used for received SOAP Faults with a permanent disposition; transient SOAP Faults are retried according to the HTTP status code). Response bodies are read into memory only via `GenericAS4HttpResponseHandler.getEntityBytes (...)` / `getEntityString (...)`, limited by `phase4.outgoing.response.maxsize.bytes` - never call `EntityUtils.toByteArray (HttpEntity, int)` / `EntityUtils.toString (HttpEntity, int)` directly, because they silently truncate; the resulting `AS4HttpResponseTooLargeException` (like `AS4HttpUnauthorizedException`) is classified `NO_RETRY`. The automatic retries of Apache HttpClient are disabled via `HttpClientSettings.setDisableAutomaticRetries (true)` (ph-web) in all phase4 `*HttpClientSettings` classes and in `BasicHttpPoster.createDefaultHttpClientFactory ()` - keep it that way for new profiles, otherwise HttpClient silently retries 429/503 in addition. The only exception is `Phase4PeppolCRLHttpClientSettings`, which re-enables them, because CRL downloads are not retried on the phase4 level.

All phase4 AS4 `*HttpClientSettings` classes derive from `Phase4HttpClientSettings` (phase4-lib, since 5.0.0), which disables the cookie management of the HTTP client (`HttpClientSettings.setCookieManagementEnabled (false)`, ph-web 11.5.3+), because AS4 is stateless and a long living HTTP client would keep sending outdated cookies ([phoss-ap#160](https://github.com/phax/phoss-ap/issues/160)). `BasicHttpPoster.createDefaultHttpClientFactory ()` uses it too. New profile settings classes must extend it. The CRL downloads re-enable cookies (`Phase4PeppolCRLHttpClientSettings` and the default constructors of `DBNAllianceCRLDownloader` / `HREDeliveryCRLDownloader`), because CRL servers are usually the same.

SMP lookups (`AS4EndpointDetailProvider*` in phase4-dynamic-discovery) happen once, outside the HTTP retry loop. Their retry feasibility (`Phase4SMPException.isRetryFeasible ()`, mapped to `EAS4UserMessageSendResult.TRANSPORT_ERROR` / `TRANSPORT_ERROR_NO_RETRY`) is decided by `SMPRetryClassifier`, which reuses `HttpRetryClassifier`. The HTTP level retries of the SMP lookup itself are configured in peppol-commons (`SMPHttpClientSettings`).

### Receipt NRR Validation
`ValidatingAS4SignalMsgConsumer` compares the DSig references of the sent UserMessage one-to-one with the `MessagePartNRInformation` of a received Receipt and reports to an `IAS4SignalMessageValidationResultHandler` (#424). `AbstractAS4UserMessageBuilder.sendMessageAndCheckForReceipt` wraps that handler and returns `INVALID_SIGNAL_MESSAGE_RECEIVED` on any mismatch, unless `strictReceiptNrr (false)` / `phase4.outgoing.strict.receiptnrr=false`. Plain `sendMessage ()` only reports to the handler; Receipts without NRR are "not applicable", not errors.

### Logging of Remote Values
Every value controlled by the remote party (received ebMS header values, PMode IDs, HTTP/MIME headers, Content-IDs, SBDH/XHE values, texts of received Receipts, Errors and SOAP Faults, exception messages that carry them) is escaped with `LogEscapeHelper.getEscaped (...)` from ph-commons (since 12.9.3) before it is logged (CWE-117, #425). Escape only the log output: values that go on the wire (e.g. `errorDetail`), are stored or are passed to SPIs stay unchanged. The servlet SPIs build their `sLogPrefix` from the escaped message ID. Debug dumps of complete multi-line XML documents are not escaped.

### Logger Creation
phase4-lib obtains every logger via `Phase4LoggerFactory.getLogger (...)` (declared type `org.slf4j.Logger`), never via SLF4J's `LoggerFactory` - only `Phase4LoggerFactory` itself wraps it. Otherwise the thread-local log prefix/suffix of `Phase4LogCustomizer` is silently missing. Recorded in the project-local ADR `docs/adr/0001-phase4-lib-uses-phase4loggerfactory.md`.

### Telemetry
Spans and metrics go through ph-telemetry (#397); phase4 never registers a backend, so everything is a no-op unless the application registers one. All names are in `CPhase4Telemetry`, all instruments in `Phase4Metrics` (package `com.helger.phase4.telemetry` in phase4-lib, also used by phase4-dynamic-discovery via `SMPLookupTelemetry`). Instrumented: `AS4RequestHandler.handleRequest`, `AbstractAS4UserMessageBuilder.sendMessageAndCheckForReceipt`, `BasicHttpPoster.sendGenericMessage` (per attempt) plus the retry loop, and the SMP lookups of `AS4EndpointDetailProviderPeppol` / `BDXR` / `BDXR2`. Rules: never record participant identifiers (C1/C4); high-cardinality values (message ID, signal message ID, conversation ID, RefToMessageId, PMode ID, service, action, doc type, process, host) go on spans only, never on metric attributes. Tests use `CapturingTelemetry` and must skip metric assertions when `Phase4Metrics` was already loaded with no-op instruments (all tests share one JVM). Documented on the wiki page `Telemetry`.

### Peppol Reporting
peppol-reporting v5: an `IPeppolReportingBackend` is created via `PeppolReportingBackend.createBackend (IConfig)` and must be closed. Never use the deprecated `withBackendDo` / `getBackendService`. `Phase4PeppolSender` takes a long-living backend via the builder method `peppolReportingBackend (...)` (it never closes it); without one, `createAndStorePeppolReportingItemAfterSending` creates and closes a temporary backend per item and logs a warning. The item ID is the AS4 message ID, truncated to `PeppolReportingItemWithID.MAX_LEN_ITEM_ID`. `phase4-peppol-server-webapp` holds its single backend in `AppReportingBackend` (created in `Phase4PeppolWebAppListener`, closed on context destruction); reading goes via `IPeppolReportingItemReader`.

### JAXB Code Generation
`phase4-lib` generates Java classes from EBMS/AS4 XSD schemas during `generate-sources` phase. Bindings in `src/main/jaxb/bindings.xjb`, schemas in `src/main/resources/external/schemas/`.

## Dependencies

Core libraries from the ph-* ecosystem: `ph-commons`, `ph-web`, `ph-oton` (Photon web framework), `ph-xsds-*`. Crypto via WSS4J 4.0.3 and XMLSec 4.0.4. Peppol modules use `peppol-commons` and `peppol-reporting`.
