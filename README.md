# EV_PNC_hub-gateway

Roaming hub adapters behind canonical ports: Hubject (OICP 2.3, OPCP), GIREVE (OCPI 2.2.1, PNCP), and e-clearing.net (ECHX, OCPI 2.2.1) for the **EV_PNC** platform (`ROA` Squad, Apache-2.0).

## 1. Point of View and value pitch

- **Point of view:** `EV_PNC_hub-gateway` is the platform's multi-hub anticorruption layer (`ADR-0001`, `ADR-0018`) — one canonical Java library and adapter suite that translates Hubject, GIREVE, and e-clearing.net protocols, status codes, and Plug&Charge hooks into a single internal domain shape.
- **Business value:** Keeps EV_PNC hub-ready without becoming hub-dependent (`ADR-0005`), enabling EU-ready Plug&Charge and corridor roaming (`K1-H`, `K2`) while preserving Fallback Option E (bilateral OCPI + guest flow) if hub commercial/legal gates (`K4`, `K5`, `K6`) do not pass.
- **Product value:** Isolates protocol quirks, time budgets (Hubject 10 s authorize window), throttling/backoff, OCPI `2.3.0 -> 2.2.1` conversion, and idempotent CDR intake inside `hub-core` and per-hub modules (`hub-hubject`, `hub-gireve`, `hub-echx`) verified against pinned `EV_PNC_hub-contracts` profiles.

## 2. Exposed services and contracts

The table below reflects the repository manifest state. CI fails if it drifts once manifest automation (`PLT-71` / `PLT-75`) is enabled after the `PLT-76` two-repo pilot.

| Service | Interface (REST / event / MCP) | Version | Exposure (public / partner / internal) | Spec (Swagger / OpenAPI / AsyncAPI / MCP) | ASP catalog |
|---|---|---|---|---|---|
| `hub-hubject` / `hub-gireve` / `hub-echx` | Java library adapters today; target HTTP webhook/callback + Kafka events (`ev.hub.evse-status-changed.v1`, `ev.hub.authorization-decided.v1`) | `0.1.0` | partner / internal | [EV_PNC_hub-contracts](https://github.com/COPUR/EV_PNC_hub-contracts) (`profiles/`, `_sources/`); runtime OpenAPI/AsyncAPI bindings pending | gated on `PLT-76` pilot |

## 3. ASP registration (Api-Souq-Plus)

- **Manifest:** none yet — manifest filename (`api-manifest.yaml` / `.api-manifest.yaml`) and schema are governed by `PLT-70` and the `PLT-76` two-repo pilot.
- **Last registered:** not yet registered — ASP catalog integration and automated README badge updates are gated on the `PLT-76` pilot (`EV_PnC_Consent_contracts` + one runtime service); bulk pushes across 81 repositories are prohibited.
- **How it stays current:** Once `PLT-76` lands, a GitHub App scoped exclusively to `COPUR/Api-Souq-Plus` (no cross-repo write PATs) will open or update a per-service shard PR on every push to `main` and every release tag. Re-import is idempotent (unchanged SHA/specs produce no diff), OpenAPI `3.x` is normalized to `3.1`, and this badge/version line will be updated automatically rather than by hand.

## 4. Architecture Vision (BDAT)

- **Vision last reviewed:** `2026-12-04 Europe/Istanbul` — Drafted under `ROA-46` (`application-architect`); pending layer-owner reviews — Business: `business-architect`; Data: `data-architect`; Application: `application-architect`; Technology: `technology-architect`; Pipeline: `cicd-devsecops`. Next review due `2027-06-02` (180-day target-4 cadence).
- **ADRs and diagrams:** [ADR-0018 eMSP hub adapter framework](docs/adr/0018-emsp-hub-adapter-framework.md), [ADR-0001 Translate at the edge](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/adr/0001-translate-at-the-edge.md), [ADR-0003 Plug&Charge port](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/adr/0003-plugcharge-port.md), [ADR-0004 ECHX OCPI only](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/adr/0004-echx-ocpi-only.md), [ADR-0005 Hub sequencing](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/adr/0005-hub-sequencing.md), and [PnC Authorize Sequence](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/architecture/diagrams/pnc-roaming-authorize-sequence.svg).

```mermaid
flowchart LR
    Hubs["Hubject (OICP 2.3)\nGIREVE (OCPI 2.2.1)\nECHX (OCPI 2.2.1)"] -->|"mTLS + profile rules"| Adapters["hub-hubject / hub-gireve / hub-echx"]
    Adapters --> Core["hub-core\nPorts, Capability Matrix,\nResilience & 2.3->2.2.1 Compat"]
    Core -->|"Fail-closed (target)"| Consent["EV_PnC_Consent_decision"]
    Core -->|"Ingest port (target)"| EMSP["EV_PNC_ocpi-emsp\n(CDR single writer)"]
    Core -->|"Outbox (target)"| Kafka["ev.hub.evse-status-changed.v1\nev.hub.authorization-decided.v1"]
```

### 4.1 Business (owner: business-architect)

- **Current state:** Implements mock-verified online authorize, remote start/stop, and idempotent CDR receive across Hubject, GIREVE, and ECHX (`hub-echx` Phase 5 per `ADR-0004`), plus GIREVE token PUT, built strictly from published specs in `EV_PNC_hub-contracts` with zero live hub accounts or probes.
- **Target vision:** Reach depth `4` (`business-depth-map.md`) with certified Hubject/GIREVE QA onboarding (subject to `K1-H`/`K2`/`K4`–`K7` Go/No-Go), OPCP/PNCP Plug&Charge adapters (`K2`), and documented roaming authorization & failure-classification journeys (`CP-PNC-002`).
- **Gaps:** No hub certification, live sandbox account, or OPCP/PNCP Plug&Charge implementation yet; `K1-H`, `K2`, `K4`, `K5`, `K6`, `K7` gate outcomes are still `RED`/`UNKNOWN` (`2026-12-04 truth report`); KPI instrumentation and operator journeys are missing.

### 4.2 Data (owner: data-architect)

- **Current state:** Vendors immutable YAML hub profiles and mappings (`contracts.lock` -> `EV_PNC_hub-contracts`, CI-verified via `make sync-check`), with normalized in-memory CDR/status DTOs and zero live database tables or PII logs.
- **Target vision:** Maintain local event-fed read models from `ev.roaming.token-changed.v1`, `ev.pnc.contract-changed.v1`, `ev.identity.vehicle-binding-changed.v1`, `ev.consent.grant-changed.v1`, and `ev.policy.policy-changed.v1` (Caffeine L1 + Valkey/Redis L2) so real-time authorize meets the `0.5 s` internal / `10 s` hub budget even if Kafka stops (`AP-5`, `X-08`), and publish `ev.hub.evse-status-changed.v1` + `ev.hub.authorization-decided.v1` via transactional outbox.
- **Gaps:** Local PostgreSQL/Caffeine/Redis read model (`X-08`), transactional outbox, and Kafka producer/consumer wiring are not yet built; `EV_PNC_ocpi-model` dependency is currently shape-aligned rather than compiled against a published artifact.

### 4.3 Application (owner: application-architect)

- **Current state:** Clean multi-module separation (`hub-core` abstractions, concrete `hub-hubject`, `hub-gireve`, `hub-echx` adapters) enforcing `ADP`, `SDP`, and `SAP` (`components_v2_1.csv`: `hub-core` `Ca=3 Ce=2 I=0.40 A=0.30`; hub deployables `Ca=0 Ce=5..6 I=1.00`), verified via `HubAdapterContract` test fixtures and resilient time-budget/throttler/backoff wrappers.
- **Target vision:** Wrap each hub adapter in an executable Spring Boot `4.1.2` deployable (`hub-hubject`, `hub-gireve`, `hub-echx`) exposing webhook/callback endpoints (`OpenAPI 3.1.0`), calling `EV_PnC_Consent_decision` fail-closed, forwarding hub CDRs to `EV_PNC_ocpi-emsp`'s ingest port (`DP-1`), and passing `EV_PNC_simulator` redelivery/latency-budget E2E tests (`K9`, `X-08`).
- **Gaps:** No Spring Boot HTTP transport/runtime entrypoint yet (`ENTRYPOINT ["java", "-version"]` in `Dockerfile`), no `OpenAPI`/`AsyncAPI` spec files in this repo, and no live `Consent_decision` / `policy-engine` / `ocpi-emsp` integration yet.

### 4.4 Technology (owner: technology-architect; cicd-devsecops for the pipeline)

- **Current state:** Java `26` toolchain (`options.release.set(26)`, `-Xlint:all -Werror`) + Gradle `9.8.2` wrapper + multi-stage `Dockerfile` (`eclipse-temurin:26-jdk-alpine` -> `eclipse-temurin:26-jre-alpine`, non-root `USER app`). CI runs `./gradlew clean test --no-daemon`, `make sync-check`, `EV_PNC_infra-modules@f00e29f8` (`forbid-python: true`, `gitleaks`), and `review / verdict` pinned to `36e19a31` (`req-id-pattern: ""`).
- **Target vision:** Add Checkstyle (`10.26.1`, `maxWarnings = 0`) and JaCoCo `>= 85%` gates, wire Spring Boot `4.1.2` + OpenTelemetry `traceparent` + HSM/KMS mTLS partitions (`TR-17` static egress, `TR-18` per-hub KMS), pass `COPUR/cvedetector`, and deploy to `tr-istanbul-1` + `tr-ankara-1` (`ADR-0020`).
- **Gaps:** `build.gradle.kts` lacks `checkstyle` and `jacoco` plugins; `Dockerfile` base image uses tag without digest pin and placeholder `java -version` entrypoint; static egress (`TR-17`) and HSM (`TR-18`) live wiring remain open.

## 5. Domain position, rules, KPIs and compliance

- **Domain position:** `Roaming / Hub Gateway` (`EV_PNC_hub-gateway`, Supporting domain, target depth `4`). Upstream dependencies: `EV_PNC_hub-contracts` (pinned specs/profiles), `EV_PNC_ocpi-model` (`Published Language`), `EV_PnC_Consent_contracts` (`Customer-Supplier` fail-closed PDP), `EV_PNC_policy-engine`, `EV_PNC_plugcharge`. Downstream/peers: `EV_PNC_ocpi-emsp` (hub CDR ingest port), `EV_PNC_telemetry`, `EV_PNC_pilot-analytics`.
- **Key business rules:**
  - `ADR-0001` / `DP-3`: Translate all hub-specific protocols and status codes at the adapter boundary; hub rules live in `EV_PNC_hub-contracts` data profiles.
  - `ADR-0005` / `CP-ACCESS-001`: Hubject (`OICP`, ZES) is the primary Hub channel where active; GIREVE `PNCP` targets Plug&Charge; ECHX stays Phase 5 (`ADR-0004`).
  - `AP-5` / `AP-7` / `RC-GATE-001..003`: Fail-closed consent gating before hub token/data exchange; authorize answers within the `10 s` hub time budget from local state (`X-08`).
  - `DP-1`: Hub CDRs route through `ocpi-emsp` as the single writer of `ev.roaming.cdr-received.v1`.
- **KPIs:** Contributes to **`K1-H`** (Hubject corridor coverage), **`K2`** (CCP reachability), **`K9`** (mock hub `@happy`/`@error` CI green), **`KPI-3`** (PnC success `>= 85%`), and **`KPI-7`** ([EV_PNC_docs `kpis.md`](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/pilot/kpis.md), [go-no-go.md](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/pilot/go-no-go.md)).
- **Regulatory notes:** `KVKK Law No. 6698` Art. 9 cross-border transfer safeguards (`RC-SFG-001..003` required before any EU hub call, `TR-05`), `TR-03` EMAID prefix (`K5`), and `TR-17`/`TR-18` static IP & HSM isolation. All live hub certifications remain open (`go-no-go.md`).
- **Requirements:** [EV_PNC_hub-contracts `specs/`](https://github.com/COPUR/EV_PNC_hub-contracts/tree/main/specs) (`RH-*`), [EV_PNC_docs `spec.md`](https://github.com/COPUR/EV_PNC_docs/blob/main/docs/pilot/spec.md), and [ADR-0018](docs/adr/0018-emsp-hub-adapter-framework.md).
- **Business-depth rating:** `3` (Target `4`) — last reviewed `2026-12-04 Europe/Istanbul` by `application-architect` (`ROA-46`, pending `business-architect` and remaining BDAT layer-owner reviews). Next pass due `2027-06-02`.

## Build and test

```bash
./gradlew clean test --no-daemon   # Java 26 + Gradle 9.8.2 wrapper across all 4 modules
make sync-check                    # verifies vendored profiles match EV_PNC_hub-contracts
```

## License

Apache-2.0.
