/**
 * <h2>Festival Tap Core Domain Module</h2>
 *
 * <p>Defines the pure Java 24 domain layer of the {@code festival-tap}
 * self-service beer dispenser platform, including immutable domain models,
 * stream-integrity exceptions, and event-sourced application services.</p>
 *
 * <h2>Architectural Boundaries</h2>
 * <ul>
 *   <li><b>Framework &amp; SDK Independence:</b> Main sources depend solely on
 *       {@code java.base} and {@code com.festivaltap.core.ports}, with no
 *       Spring, HTTP, logging, or cloud SDK imports.</li>
 *   <li><b>Split-Package Avoidance:</b> Packages reside under
 *       {@code com.festival.tap.core.domain.*} to remain distinct from
 *       {@code com.festivaltap.core.ports.*} and
 *       {@code com.festivaltap.persistence.*}.</li>
 *   <li><b>Deterministic Execution:</b> Services rely on injected ports rather
 *       than implicit wall-clock time or unseeded randomness.</li>
 * </ul>
 *
 * @uses com.festival.tap.core.ports.in.TapCreationUseCase
 * @uses com.festival.tap.core.ports.in.TapListUseCase
 * @uses com.festival.tap.core.ports.in.TapEventIngressUseCase
 * @uses com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase
 * @uses com.festival.tap.core.ports.out.TapRegistryPort
 * @uses com.festival.tap.core.ports.out.TapEventFetchingPort
 * @uses com.festival.tap.core.ports.out.TapEventPublishingPort
 * @uses com.festival.tap.core.ports.out.PricingPort
 * @uses com.festival.tap.core.ports.out.TimeProviderPort
 */
module com.festival.tap.core.domain {
    requires transitive com.festivaltap.core.ports;

    exports com.festival.tap.core.domain.model;
    exports com.festival.tap.core.domain.exception;
    exports com.festival.tap.core.domain.service;
}
