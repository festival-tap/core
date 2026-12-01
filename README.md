# festival-tap/core

The pure **Java 24** domain core of the **festival-tap** self-service beer dispenser platform.

This repository houses all domain business logic, state transition rules, event-stream replay, and usage-report calculations (`com.festival.tap.core.domain`), compiling strictly against the external `festival-tap/ports` contract artifact (`com.festivaltap:ports`) with **zero framework or cloud SDK dependencies**.

## Table of Contents

- [Architectural Design: Separate `ports` & `core` Repositories](#architectural-design-separate-ports--core-repositories)
    - [Why This Separation Exists](#why-this-separation-exists)
- [Module Overview](#module-overview)
- [Testing, Test Pyramid & Quality Assurance](#testing-test-pyramid--quality-assurance)
- [Repository Structure](#repository-structure)
- [Build & Release Lifecycle](#build--release-lifecycle)
- [Guardrails for Contributors & AI Coding Agents](#guardrails-for-contributors--ai-coding-agents)

---

## Architectural Design: Separate `ports` & `core` Repositories

To maintain strict Hexagonal Architecture boundaries while testing domain services directly against the real JDK persistence adapter from `festival-tap/persistence` (`Persistence.using(PersistenceEngine)` over `Jdk.inMemory()` from `sugarcoat-labs/persistence-engines-core`)—without circular dependencies or duplicated adapter wrappers—the hexagon contracts and domain implementation live in separate repositories:

```text
  festival-tap/ports             (Separate repo: com.festivaltap:ports / JPMS: com.festivaltap.core.ports)
          ▲
          │  (compile scope)
          │
  festival-tap/persistence       (Separate repo: wraps sugarcoat-labs engines -> exposes Persistence)
          ▲
          │  (test scope)
          │
  festival-tap/core              (This repo: com.festival.tap.core.domain & JUnit 5 tests)
```

### Why This Separation Exists
1. **Independent Contract Ownership (`festival-tap/ports`):** DTOs, domain exceptions, inbound use cases, commands, and outbound SPI ports are versioned and published independently in `festival-tap/ports` (`com.festivaltap:ports`).
2. **Real JDK Engine Testing in `core`:** `festival-tap/core` imports `festival-tap/persistence` and `sugarcoat-labs/persistence-engines-core` strictly in `<scope>test</scope>` so domain services are verified against real stateful in-memory engines (`Jdk.inMemory()`) rather than mocks or throwaway stubs.
3. **Zero Framework or Cloud Leakage:** `src/main` compiles using only `java.base` and `com.festivaltap.core.ports`—never Spring, Micronaut, Quarkus, HTTP servers, serialization annotations, or AWS SDK classes.
4. **Acyclic Build & Release Graph:** Keeping `ports` in a separate upstream repository allows both `festival-tap/persistence` and `festival-tap/core` to depend on `com.festivaltap:ports` cleanly without Maven dependency cycles.

---

## Module Overview

### `festival-tap/core` (`JPMS: com.festival.tap.core.domain`)
The pure business logic and behavioral verification module (`requires transitive com.festivaltap.core.ports`):
- **Domain Services (`com.festival.tap.core.domain.service`):** Pure constructor-injected implementations of inbound use cases from `com.festivaltap.core.ports`:
    - `TapService` — Implements `TapCreationUseCase` and `TapListUseCase`, validating commands and registering taps via `TapRegistryPort`.
    - `TapEventIngressService` — Implements `TapEventIngressUseCase`, normalizing `"open"` / `"close"` statuses, deriving current state from event history, and appending sequenced events (`nextSeq = currentSeq + 1`).
    - `TapUsageReportService` — Implements `TapUsageReportFetchingUseCase`, replaying event streams into pour sessions, detecting corrupted streams, and stamping reports via `TimeProviderPort`.
- **Domain Exceptions (`com.festival.tap.core.domain.exception`):** Domain-specific runtime exceptions such as `CorruptedEventStreamException`.
- **Deterministic Behavioral Test Suite (`src/test`):** JUnit 5 tests (`TapServiceTest`, `TapEventIngressServiceTest`, `TapUsageReportServiceTest`) wiring domain services to real `Persistence.using(PersistenceEngine)` ports backed by `Jdk.inMemory()`, recreated cleanly per test via `resetPersistence()`.

---

## Testing, Test Pyramid & Quality Assurance

Using real, in-memory JDK persistence engines (`Persistence.using(PersistenceEngine)` over `Jdk.inMemory()`) instead of traditional mocks shifts critical test cases—such as full event-stream lifecycles, sequence progression, state conflicts, corrupted stream recovery, cross-tap isolation, engine recreation, and concurrent access—down from slow integration suites into fast, sub-second unit tests. This drastically flattens the test pyramid, gives developers rapid feedback during refactoring, and keeps heavy infrastructure tests focused strictly on wire contracts and external adapters while unit tests verify real persisted state rather than brittle mock call counts.

---

## Repository Structure

```text
festival-tap/core/
├── pom.xml                                 # Single-module POM (Java 24, JUnit 5, GitHub Packages)
├── src/main/java/
│   ├── module-info.java                    # module com.festival.tap.core.domain
│   └── com/festival/tap/core/domain/
│       ├── exception/                      # CorruptedEventStreamException, etc.
│       └── service/                        # package-info.java, TapService, TapEventIngressService, TapUsageReportService
└── src/test/java/
    └── com/festival/tap/core/domain/
        └── service/                        # TapServiceTest, TapEventIngressServiceTest, TapUsageReportServiceTest
```

---

## Build & Release Lifecycle

Because `festival-tap/ports` and `festival-tap/persistence` sit upstream of `festival-tap/core`, releases follow a strict linear order:

1. **Publish `festival-tap/ports`:**
   Build and deploy `com.festivaltap:ports` from the `festival-tap/ports` repository.
2. **Build & Publish `festival-tap/persistence`:**
   Compile `persistence` against the published `com.festivaltap:ports` version and deploy `com.festivaltap:persistence` and `com.festivaltap:persistence-jdk` to GitHub Packages.
3. **Verify & Publish `festival-tap/core`:**
   ```bash
   mvn clean deploy
   ```
   *(When only `festival-tap/core` internal logic changes without modifying `festival-tap/ports`, `mvn clean deploy` runs immediately against the existing upstream artifacts.)*

---

## Guardrails for Contributors & AI Coding Agents

- **No External Imports in `src/main`:** `src/main` must compile using only the Java 24 standard library (`java.base`) and `com.festivaltap.core.ports`. Never add Jackson, DynamoDB, HTTP, or logging framework dependencies.
- **No `Instant.now()` or `UUID.randomUUID()` in Domain Services:** Always inject `TimeProviderPort` (and identifier generators where needed) via constructor parameters so report snapshots and domain behavior remain 100% deterministic.
- **Test Isolation via Engine Recreation:** In unit tests, model persistence resets by destroying and recreating the `Jdk.inMemory()` engine and port bindings (`resetPersistence()`) rather than mutating state in place or coupling tests to engine-specific reset interfaces.
- **Upstream Contract Changes Require SemVer Discipline:** Any breaking change to `festival-tap/ports` requires incrementing its `MAJOR` version and propagating through `festival-tap/persistence` before updating `festival-tap/core`.