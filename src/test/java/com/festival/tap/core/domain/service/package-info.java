/**
 * Domain application services enforcing festival tap lifecycle invariants,
 * event-stream state transitions, and usage-report projections.
 *
 * <h2>Domain Service Test Suites</h2>
 * <p>Tests in this package exercise application services directly against
 * real outbound ports backed by in-memory JDK persistence engines rather than
 * hand-rolled stubs or heavy mocking frameworks:</p>
 * <ul>
 *   <li><strong>Tap creation &amp; registry lifecycle</strong> &mdash; verifies
 *       flow-rate validation, tap registration, lookup semantics, stream
 *       isolation, reset behavior, and concurrent creation without lost
 *       entries.</li>
 *   <li><strong>Tap event ingress &amp; state machine</strong> &mdash; verifies
 *       open/close state transitions, sequence assignment, status
 *       normalization, conflict detection, and concurrent event handling.</li>
 *   <li><strong>Usage report projection</strong> &mdash; verifies event-stream
 *       replay into pour sessions, open-session handling, stream-corruption
 *       detection, repeatable reads across clock shifts, and concurrent
 *       report queries.</li>
 * </ul>
 *
 * <h2>What Was Unrealistic with Mocks vs. Full-Fledged JDK Engines</h2>
 * <p>Traditional mock-heavy unit tests often encode assumptions about internal
 * call order and canned return values rather than actual state evolution. A
 * mock can easily drift out of sync with real store or stream semantics,
 * letting subtle state bugs pass green.</p>
 * <p>Pairing {@code PersistenceEngine} with in-memory JDK state store and
 * event stream engines makes several test suites realistic at unit-test speed
 * without external infrastructure:</p>
 * <ul>
 *   <li><strong>Multi-step state &amp; stream replay</strong> &mdash; a service
 *       can write state or append events and immediately read back real
 *       ordered history, sequence numbers, and paired open/close intervals
 *       instead of relying on scripted stub responses.</li>
 *   <li><strong>Stream corruption &amp; boundary conditions</strong> &mdash;
 *       tests can seed out-of-order, duplicate, or unpaired stream states
 *       and verify how read projections react, as well as exercise
 *       resettable engine lifecycles.</li>
 *   <li><strong>Multi-tenant / multi-tap isolation &amp; contention</strong> &mdash;
 *       independent keys and shared stores behave like real collections under
 *       concurrent execution, exposing race conditions or key collisions that
 *       isolated mocks never simulate.</li>
 *   <li><strong>Cross-service workflows in memory</strong> &mdash; creation,
 *       ingress, and reporting services can share the same in-memory engine
 *       wiring to validate end-to-end domain invariants deterministically.</li>
 * </ul>
 *
 * <h2>Impact on the Test Pyramid and Quality Assurance</h2>
 * <p>Because real stateful persistence runs in memory inside the JVM, a large
 * share of behavioral, state-transition, and edge-case verification moves
 * down into fast, deterministic unit tests. Slow infrastructure-backed
 * integration tests remain focused on adapter wiring, serialization, and
 * external engine contracts rather than re-testing domain rules.</p>
 * <p>Quality assurance gains higher signal and lower maintenance overhead:
 * tests assert observable domain outcomes and persisted state rather than
 * brittle interaction counts, while keeping feedback loops fast enough to
 * run continuously during refactoring and development.</p>
 */
package com.festival.tap.core.domain.service;