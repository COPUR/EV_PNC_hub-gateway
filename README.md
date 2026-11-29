# EV_PNC_hub-gateway

Roaming hub adapters behind canonical ports: Hubject (OICP 2.3, OPCP), GIREVE (OCPI 2.2.1, PNCP), and e-clearing.net (ECHX, OCPI 2.2.1). One module per hub; the platform sees one model.

Part of the **EV_PNC** platform: a neutral eMSP integration layer for Turkey-first, Europe-ready Plug&Charge, navigation and payments. The platform is neither a CPO nor a payment institution.

> Plug in, charging starts, payment completes in the background.

Hubs are future integration points for the Europe expansion. This code is built and tested from published specifications only (the contracts in [EV_PNC_hub-contracts](https://github.com/COPUR/EV_PNC_hub-contracts)); no hub account, contract or live system is involved. Design: [ADR-0018](docs/adr/0018-emsp-hub-adapter-framework.md).

## Modules

| Module | Content |
|---|---|
| `hub-core` | Ports (`AuthorizationPolicy`, `CdrSink`, `RemoteSessionPort`, `HubTransport`), `HubAdapter` and `HubRegistry` with the capability matrix, failure classes, resilience (time budget, guarded policy, throttler, backoff, idempotent CDR intake), profile loader, the OCPI 2.3.0 to 2.2.1 compatibility layer and routing headers. Test fixtures include `HubAdapterContract`. |
| `hub-hubject` | OICP 2.3 online EMP: authorize start with policy hook and the 10 s budget, StatusCode catalogue and decision mapping, CDR receiver, remote start/stop client. |
| `hub-gireve` | OCPI 2.2.1 IOP partner: real-time token authorize, CDR intake with remark pricing, START/STOP_SESSION, token PUT with UID rules. |
| `hub-echx` | e-clearing.net (ECHX) Phase-5 OCPI 2.2.1 adapter (`EchxHubAdapter`, `EchxProfile`, placeholder `"-"` normalization, `START/STOP_SESSION`, `CDR_RECEIVE`). |

## Capabilities today

| Capability | Hubject | GIREVE | e-clearing.net (ECHX) |
|---|---|---|---|
| Online authorize | yes | yes | yes |
| Remote start / stop | yes | yes | yes |
| CDR receive (idempotent, answer first) | yes | yes | yes |
| Token push | no (online EMP) | yes (PUT, no EMAID) | no |
| CDR reconciliation, EVSE data and status, notifications | no | n/a | n/a |
| Registration, locations, tariffs, sessions | n/a | no | no |
| Plug&Charge contracts (OPCP, PNCP) | no | no | no |

## Build and test

```bash
./gradlew clean test --no-daemon   # Java 26 + Gradle 9.8.2 wrapper across all 4 modules
make sync-check                    # verifies vendored profiles match EV_PNC_hub-contracts
```

Java 26 library modules (stack per ADR-0012 rev 0.4: Java and Go, zero Kotlin). `contracts.lock` pins the commit of `EV_PNC_hub-contracts`; profiles are vendored under each module's `src/main/resources/profiles/` and CI fails when they differ from that commit.

## Packaging

- Published components: `hub-core`, `hub-hubject`, `hub-gireve`, `hub-echx`
- Depends on: `EV_PNC_hub-contracts` (data, pinned), `EV_PNC_ocpi-model` (canonical JSON shape; no code dependency yet), `EV_PNC_plugcharge`, `EV_PNC_policy-engine`, `EV_PnC_Consent_contracts` (through the policy hook)
- Dependency rules: no cycles (ADP); depend towards more stable components (SDP); abstractions in `hub-core`, concrete code in the hub modules (SAP).
- Owner: Roaming / Backend agent · Wave 1 · Visibility: public

## Status

Framework and all three hub adapters (`hub-hubject`, `hub-gireve`, `hub-echx`) are implemented and tested against mocks and pinned contracts. Not production ready: no HTTP binding, transport, persistence or Kafka yet, and no hub certification.

## License

Apache-2.0
