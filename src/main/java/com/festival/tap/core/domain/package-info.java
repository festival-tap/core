/**
 * <h1>Festival Tap Domain Layer ({@code com.festival.tap.core.domain})</h1>
 *
 * <p>Root package of the pure Java 24 domain layer in the
 * {@code com.festival.tap.core.domain} JPMS module. It defines the internal
 * domain vocabulary, event-stream replay semantics, state-transition rules,
 * and application use-case orchestration for the {@code festival-tap} beer
 * dispenser platform.</p>
 *
 * <h2>Subpackage Structure &amp; Responsibilities</h2>
 * <ul>
 *   <li>{@link com.festival.tap.core.domain.model} — Immutable Java 24 domain
 *       records ({@code Tap}, {@code TapEvent}, {@code PourSession},
 *       {@code TapUsageReport}), domain invariants, and explicit boundary
 *       conversions ({@code fromDto} / {@code toDto}).</li>
 *   <li>{@link com.festival.tap.core.domain.exception} — Domain-level integrity
 *       exceptions such as
 *       {@link com.festival.tap.core.domain.exception.CorruptedEventStreamException}
 *       for malformed event sequences.</li>
 *   <li>{@link com.festival.tap.core.domain.service} — Application services
 *       implementing inbound use cases ({@code TapService},
 *       {@code TapEventIngressService}, {@code TapUsageReportService}) over
 *       outbound SPI ports.</li>
 * </ul>
 *
 * <h2>Permitted Dependencies &amp; Boundary Contracts</h2>
 * <p>Main sources in this package hierarchy depend exclusively on
 * {@code java.base} and the hexagonal boundary contracts exported by
 * {@code com.festivaltap.core.ports}:</p>
 * <ul>
 *   <li><b>Boundary DTOs ({@code com.festival.tap.core.ports.dto}):</b>
 *       {@code TapDto}, {@code TapEventDto}, {@code PourSessionDto}, and
 *       {@code TapUsageReportDto} exchanged across the inner hexagon wall.</li>
 *   <li><b>Inbound Use Cases &amp; Commands ({@code com.festival.tap.core.ports.in}
 *       and {@code .command}):</b> {@code TapCreationUseCase},
 *       {@code TapListUseCase}, {@code TapEventIngressUseCase},
 *       {@code TapUsageReportFetchingUseCase}, {@code CreateTapCommand},
 *       {@code TapEventCommand}, and {@code FetchUsageReportCommand}.</li>
 *   <li><b>Outbound SPIs ({@code com.festival.tap.core.ports.out}):</b>
 *       {@code TapRegistryPort}, {@code TapEventFetchingPort},
 *       {@code TapEventPublishingPort}, {@code PricingPort}, and
 *       {@code TimeProviderPort}.</li>
 *   <li><b>Boundary Exceptions ({@code com.festival.tap.core.ports.exception}):</b>
 *       {@code FestivalException}, {@code PortErrorCategory},
 *       {@code InvalidTapCommandException}, {@code TapNotFoundException}, and
 *       {@code TapConflictException}.</li>
 * </ul>
 *
 * <h2>Prohibited Dependencies &amp; Isolation Rules</h2>
 * <ul>
 *   <li><b>No Persistence or Cloud SDKs in Main Sources:</b> Persistence
 *       implementations ({@code persistence-jdk}, {@code persistence-aws}),
 *       ORM/database APIs, and cloud SDKs are prohibited in {@code src/main}
 *       and restricted to adapters or test-scope verification.</li>
 *   <li><b>No Framework, Transport, or Serialization Coupling:</b> Dependency-injection
 *       containers, HTTP/REST types, serialization annotations, and external
 *       wire schemas must not leak into the domain layer.</li>
 *   <li><b>Strict Split-Package Isolation:</b> Never place classes from this
 *       module inside {@code com.festival.tap.core.ports.*} or
 *       {@code com.festival.tap.persistence.*}.</li>
 * </ul>
 */
package com.festival.tap.core.domain;