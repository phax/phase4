---
status: accepted
date: TODO — long-standing convention
decision-makers: Philip Helger
---

# One AS4 network = profile, client and servlet modules registered via SPI

## Context and Problem Statement

phase4 supports many AS4 networks (Peppol, BDEW, CEF, eDelivery2, DBNAlliance, ENTSOG, EuCTP,
HR eDelivery, Nemhandel, EUDAMED). Each network has its own PMode defaults, validation rules,
sending conventions and inbound processing. Users of one network should not need the code and
dependencies of all others, and adding a network should not require changes in phase4-lib.

## Considered Options

* **Separate modules per network**: `phase4-profile-<name>`, `phase4-<name>-client`,
  `phase4-<name>-servlet`, with the profile registered via `IAS4ProfileRegistrarSPI`.
* **Everything in phase4-lib** with configuration switches.
* **One module per network** containing profile, client and servlet code.

## Decision Outcome

Chosen option: **separate modules per network with SPI registration**, because users only pull in
what they need, and a profile is activated simply by adding its JAR to the classpath.

* `phase4-profile-<name>`: the profile definition (ID, `IAS4ProfileValidator`, PMode template
  factory, PMode ID provider) and its `IAS4ProfileRegistrarSPI` implementation, registered in
  `META-INF/services/com.helger.phase4.profile.IAS4ProfileRegistrarSPI`. It also holds what both
  the client and the servlet module need, e.g. the network's configuration class
  (`AS4PeppolConfiguration`), its CRL downloader and the `Phase4<Name>HttpClientSettings` that the
  CRL downloader uses (Peppol, HR eDelivery, DBNAlliance).
* `phase4-<name>-client`: the sender (`Phase4<Name>Sender` with its builders) and, unless the
  profile module already has them, `Phase4<Name>HttpClientSettings`.
* `phase4-<name>-servlet`: the incoming message processor SPI and, where needed, a dedicated servlet.
* A network may omit the client or servlet module when it is not needed (e.g. EUDAMED has only a
  client module, Nemhandel only a profile module; only Peppol, HR eDelivery and DBNAlliance have
  servlet modules).
* Every new library module is added to `phase4-bom` (meta ADR-0040).

### Consequences

* Good, because applications depend only on the networks they use.
* Good, because new networks are added without touching phase4-lib.
* Bad, because the number of modules is high and some code is duplicated between similar networks
  (e.g. the Peppol, HR eDelivery and DBNAlliance servlet SPIs).

## More Information

* `phase4-lib` `com.helger.phase4.profile.IAS4ProfileRegistrarSPI`, `IAS4Profile`, `AS4Profile`.
* meta ADR-0019 (SPI / ServiceLoader), meta ADR-0040 (BOM module).
