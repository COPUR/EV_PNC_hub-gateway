# EV_PNC_hub-gateway — TOGAF ADM & SDLC Backlog

## Completed (Wave 1)
- [x] **ROA-HG-01 (`ADR-0018` Adapter Framework)**: Implemented `hub-core` ports, resilience guards, OCPI 2.3.0→2.2.1 compat, `HubAdapterContract`, `hub-hubject` (OICP 2.3), and `hub-gireve` (OCPI 2.2.1).
- [x] **ROA-HG-02 (`ADR-0012 rev 0.4` Java 26 + Wrapper + `hub-echx`)**: Added Gradle 9.8.2 wrapper, aligned toolchain to Java 26 (`-Xlint:all -Werror`), implemented Phase-5 e-clearing.net adapter (`hub-echx`, `EchxHubAdapter`, `EchxHubAdapterTest`), and added non-root pinned `Dockerfile`.
- [x] **ROA-HG-03 (CI & Hygiene Gates)**: SHA-pinned `ci.yml`, pinned `auditor.yml` (`required-checks: "review / verdict"`), `review.yml`, `CLAUDE.md`, `.github/CODEOWNERS`, and `.gitignore` artifact guardrails.

## Next Waves (Wave 2–3)
- [ ] **ROA-HG-04 (HTTP & Kafka Edge Bindings)**: Wire Spring Boot 4 virtual-thread HTTP controllers, mTLS transport, and Kafka event consumers/producers when `hub-gateway` service runtime is activated.
- [ ] **ROA-HG-05 (OPCP / PNCP Plug&Charge Adapters)**: Implement Hubject OPCP and GIREVE PNCP certificate-provisioning clients once hub QA access is granted.
