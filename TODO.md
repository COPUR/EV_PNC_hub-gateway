# EV_PNC_hub-gateway — Active TODO Checklist

- [x] Consolidate `origin/claude/project-thread-r4vout`, `CLAUDE.md`, `.github/CODEOWNERS`, `review.yml`, and pinned `auditor.yml` onto `main`.
- [x] Add Gradle 9.8.2 wrapper and align all modules to Java 26 (`JavaLanguageVersion.of(26)`).
- [x] Implement `hub-echx` (`com.evpnc.hub.echx.EchxHubAdapter`) + `EchxHubAdapterTest.java` passing `HubAdapterContract`.
- [x] Add non-root pinned `Dockerfile`, SHA-pinned `ci.yml`, and `.gitignore` artifact guardrails.
- [x] Run `./gradlew clean test --no-daemon` across all 4 modules (100% pass) and clean build caches.
- [ ] Wire `EV_PNC_infra-modules/packaging/packaging_check.py` into PR CI once multi-repo packaging graph includes `hub-echx`.
