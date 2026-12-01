package com.festival.tap.core.domain.service;

import com.festival.tap.core.domain.exception.CorruptedEventStreamException;
import com.festival.tap.core.ports.dto.TapDto;
import com.festival.tap.core.ports.dto.TapEventDto;
import com.festival.tap.core.ports.dto.TapUsageReportDto;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.exception.TapNotFoundException;
import com.festival.tap.core.ports.in.command.CreateTapCommand;
import com.festival.tap.core.ports.in.command.FetchUsageReportCommand;
import com.festival.tap.core.ports.in.command.TapEventCommand;
import com.festival.tap.core.ports.out.PricingPort;
import com.festival.tap.core.ports.out.TapEventFetchingPort;
import com.festival.tap.core.ports.out.TapEventPublishingPort;
import com.festival.tap.core.ports.out.TapRegistryPort;
import com.festival.tap.core.ports.out.TimeProviderPort;
import com.festivaltap.persistence.Persistence;
import com.festivaltap.persistence.PersistenceEngine;
import com.sugarcoatlabs.persistence.Jdk;
import com.sugarcoatlabs.persistence.event.EventStreamEngine;
import com.sugarcoatlabs.persistence.state.StateStoreEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link TapUsageReportService}, covering usage report generation,
 * session pairing, open-session handling, validation, stream corruption checks,
 * repeated queries, and concurrent read access.
 *
 * <h2>Tested Methods on {@link TapUsageReportService}</h2>
 * <ul>
 *   <li>{@link TapUsageReportService#TapUsageReportService(TapRegistryPort, TapEventFetchingPort, PricingPort, TimeProviderPort)} &mdash;
 *       initializes the read-side service with registry, event-fetching, pricing, and clock ports</li>
 *   <li>{@link TapUsageReportService#fetchReportFor(FetchUsageReportCommand)} &mdash; validates the command
 *       and tap existence, replays events into pour sessions, and builds a {@link TapUsageReportDto}
 *       stamped with {@link TimeProviderPort#now()}</li>
 * </ul>
 *
 * <h2>Test Cases</h2>
 *
 * <h3>Happy Path</h3>
 * <ol>
 *   <li>{@link #buildsUsageReportForCompletedPourSessions()} &mdash; Replays paired {@code "open"} and
 *       {@code "close"} events into completed pour sessions and stamps the report with the provider clock.</li>
 * </ol>
 *
 * <h3>Edge Cases</h3>
 * <ol>
 *   <li>{@link #returnsEmptySessionsWhenTapHasNoEvents()} &mdash; Produces a valid report with no sessions
 *       when a registered tap has an empty event stream.</li>
 *   <li>{@link #preservesTrailingOpenSessionWithNullCloseTimestamp()} &mdash; Leaves an unclosed trailing
 *       {@code "open"} interval as an active session without throwing.</li>
 * </ol>
 *
 * <h3>Failure Paths</h3>
 * <ol>
 *   <li>{@link #rejectsNullConstructorDependencies()} &mdash; Passing {@code null} for any port throws
 *       {@link NullPointerException}.</li>
 *   <li>{@link #rejectsNullReportCommand()} &mdash; Passing a {@code null} command throws
 *       {@link InvalidTapCommandException}.</li>
 *   <li>{@link #rejectsUnknownTapIdentifier()} &mdash; Requesting a report for a tap not present in the
 *       registry throws {@link TapNotFoundException}.</li>
 *   <li>{@link #rejectsCorruptedOrUnpairedEventStream()} &mdash; Consecutive {@code "open"} events in the
 *       stream cause {@link TapUsageReportService#fetchReportFor(FetchUsageReportCommand)} to throw
 *       {@link CorruptedEventStreamException}.</li>
 * </ol>
 *
 * <h3>Idempotency</h3>
 * <ol>
 *   <li>{@link #producesConsistentSessionsAcrossRepeatedFetches()} &mdash; Repeated reads of the same
 *       stream at an updated snapshot time preserve session intervals and counts without mutating stored events.</li>
 * </ol>
 *
 * <h3>Concurrency</h3>
 * <ol>
 *   <li>{@link #fetchesReportsConcurrentlyWithoutDataLoss()} &mdash; Concurrent
 *       {@link TapUsageReportService#fetchReportFor(FetchUsageReportCommand)} calls across registered taps
 *       complete consistently.</li>
 * </ol>
 *
 * <h2>Implementation Details</h2>
 * <p>Uses real {@link TapRegistryPort}, {@link TapEventFetchingPort}, and {@link TapEventPublishingPort}
 * instances from {@link Persistence#using(PersistenceEngine)} over {@link Jdk#inMemory()}, recreated
 * cleanly per test via {@link #resetPersistence()} rather than mutating state in place, paired with
 * explicit {@link PricingPort} and {@link TimeProviderPort} implementations rather than mocks.
 * Assertion lambdas isolate single invocations to satisfy static analysis rules.</p>
 */
class TapUsageReportServiceTest {

    private static final Instant BASE_TIME = Instant.parse("2026-12-01T12:00:00Z");

    private TapRegistryPort registry;
    private TapEventFetchingPort eventFetching;
    private TapEventPublishingPort eventPublishing;
    private PricingPort pricingPort;
    private TimeProviderPort timeProvider;
    private TapService tapService;
    private TapEventIngressService ingressService;
    private AtomicReference<Instant> currentTime;
    private TapUsageReportService service;

    /**
     * Initializes a fresh in-memory persistence engine and domain service graph
     * before each test.
     */
    @BeforeEach
    void setUp() {
        this.currentTime = new AtomicReference<>(BASE_TIME.plusSeconds(60));
        this.pricingPort = fixedPricingPort(4.50);
        this.timeProvider = mutableTimeProvider(currentTime);
        resetPersistence();
    }

    /**
     * Destroys and recreates the in-memory {@link PersistenceEngine}, port
     * bindings, and application services so each test starts from a clean slate.
     */
    private void resetPersistence() {
        var pipeline = Jdk.inMemory();
        StateStoreEngine<String, TapDto> stateStore = pipeline.stateStore();
        EventStreamEngine<String, UUID, TapEventDto> eventStream = pipeline.eventStream();

        PersistenceEngine engine = new PersistenceEngine() {
            @Override
            public StateStoreEngine<String, TapDto> tapStateStore() {
                return stateStore;
            }

            @Override
            public EventStreamEngine<String, UUID, TapEventDto> tapEventStream() {
                return eventStream;
            }
        };

        var persistence = Persistence.using(engine);
        this.registry = persistence.tapRegistry();
        this.eventFetching = persistence.tapEventFetching();
        this.eventPublishing = persistence.tapEventPublishing();

        this.tapService = new TapService(registry);
        this.ingressService = new TapEventIngressService(registry, eventFetching, eventPublishing);
        this.service = new TapUsageReportService(registry, eventFetching, pricingPort, timeProvider);
    }

    // --- Happy Path ---

    /**
     * Verifies that completed {@code "open"}/{@code "close"} event pairs form
     * pour sessions in the generated {@link TapUsageReportDto}.
     */
    @Test
    void buildsUsageReportForCompletedPourSessions() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        ingressService.registerTapState(new TapEventCommand("evt-1", tap.id(), "open", BASE_TIME));
        ingressService.registerTapState(new TapEventCommand("evt-2", tap.id(), "close", BASE_TIME.plusSeconds(20)));

        Instant expectedSnapshot = BASE_TIME.plusSeconds(30);
        currentTime.set(expectedSnapshot);

        TapUsageReportDto report = service.fetchReportFor(new FetchUsageReportCommand(tap.id()));

        assertNotNull(report);
        assertEquals(tap.id(), report.tapId());
        assertEquals(expectedSnapshot, report.snapshotAt());
        assertEquals(1, report.pourSessionList().size());
    }

    // --- Edge Cases ---

    /**
     * Verifies that a registered tap with no recorded events yields an empty
     * session list.
     */
    @Test
    void returnsEmptySessionsWhenTapHasNoEvents() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));

        TapUsageReportDto report = service.fetchReportFor(new FetchUsageReportCommand(tap.id()));

        assertEquals(tap.id(), report.tapId());
        assertTrue(report.pourSessionList().isEmpty());
    }

    /**
     * Verifies that a trailing {@code "open"} event without a matching
     * {@code "close"} remains represented as an open session.
     */
    @Test
    void preservesTrailingOpenSessionWithNullCloseTimestamp() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        ingressService.registerTapState(new TapEventCommand("evt-1", tap.id(), "open", BASE_TIME));

        TapUsageReportDto report = service.fetchReportFor(new FetchUsageReportCommand(tap.id()));

        assertEquals(1, report.pourSessionList().size());
        assertNull(report.pourSessionList().get(0).closedAt());
    }

    // --- Failure Paths ---

    /**
     * Verifies that passing {@code null} for any constructor dependency throws
     * {@link NullPointerException}.
     */
    @Test
    void rejectsNullConstructorDependencies() {
        assertThrows(NullPointerException.class,
                () -> new TapUsageReportService(null, eventFetching, pricingPort, timeProvider));
        assertThrows(NullPointerException.class,
                () -> new TapUsageReportService(registry, null, pricingPort, timeProvider));
        assertThrows(NullPointerException.class,
                () -> new TapUsageReportService(registry, eventFetching, null, timeProvider));
        assertThrows(NullPointerException.class,
                () -> new TapUsageReportService(registry, eventFetching, pricingPort, null));
    }

    /**
     * Verifies that passing a {@code null} {@link FetchUsageReportCommand}
     * throws {@link InvalidTapCommandException}.
     */
    @Test
    void rejectsNullReportCommand() {
        assertThrows(InvalidTapCommandException.class, () -> service.fetchReportFor(null));
    }

    /**
     * Verifies that requesting a report for a non-existent tap throws
     * {@link TapNotFoundException}.
     */
    @Test
    void rejectsUnknownTapIdentifier() {
        FetchUsageReportCommand command = new FetchUsageReportCommand("missing-tap");

        assertThrows(TapNotFoundException.class, () -> service.fetchReportFor(command));
    }

    /**
     * Verifies that consecutive {@code "open"} events in the stream cause
     * {@link TapUsageReportService#fetchReportFor(FetchUsageReportCommand)}
     * to throw {@link CorruptedEventStreamException}.
     */
    @Test
    void rejectsCorruptedOrUnpairedEventStream() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        UUID firstEventId = UUID.randomUUID();
        UUID secondEventId = UUID.randomUUID();
        Instant firstOpen = BASE_TIME;
        Instant secondOpen = BASE_TIME.plusSeconds(10);

        eventPublishing.append(new TapEventDto(1L, firstEventId, tap.id(), "open", firstOpen), 1L);
        eventPublishing.append(new TapEventDto(2L, secondEventId, tap.id(), "open", secondOpen), 2L);

        FetchUsageReportCommand command = new FetchUsageReportCommand(tap.id());

        assertThrows(CorruptedEventStreamException.class, () -> service.fetchReportFor(command));
    }

    // --- Idempotency ---

    /**
     * Verifies that repeated report queries keep session history intact across
     * snapshot clock updates.
     */
    @Test
    void producesConsistentSessionsAcrossRepeatedFetches() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        ingressService.registerTapState(new TapEventCommand("evt-1", tap.id(), "open", BASE_TIME));
        ingressService.registerTapState(new TapEventCommand("evt-2", tap.id(), "close", BASE_TIME.plusSeconds(15)));

        FetchUsageReportCommand command = new FetchUsageReportCommand(tap.id());

        currentTime.set(BASE_TIME.plusSeconds(20));
        TapUsageReportDto first = service.fetchReportFor(command);

        currentTime.set(BASE_TIME.plusSeconds(40));
        TapUsageReportDto second = service.fetchReportFor(command);

        assertEquals(first.pourSessionList().size(), second.pourSessionList().size());
        assertEquals(first.pourSessionList().get(0).openedAt(), second.pourSessionList().get(0).openedAt());
        assertEquals(first.pourSessionList().get(0).closedAt(), second.pourSessionList().get(0).closedAt());
        assertEquals(2, eventFetching.streamForTap(tap.id()).size());
    }

    // --- Concurrency ---

    /**
     * Verifies that concurrent report fetches across registered taps return
     * valid reports without interference.
     */
    @Test
    void fetchesReportsConcurrentlyWithoutDataLoss() throws InterruptedException, ExecutionException {
        int tapCount = 8;
        List<TapDto> taps = java.util.stream.IntStream.range(0, tapCount)
                .mapToObj(i -> tapService.create(new CreateTapCommand(0.5)))
                .toList();

        for (TapDto tap : taps) {
            ingressService.registerTapState(new TapEventCommand("open-" + tap.id(), tap.id(), "open", BASE_TIME));
            ingressService.registerTapState(new TapEventCommand("close-" + tap.id(), tap.id(), "close", BASE_TIME.plusSeconds(10)));
        }

        List<Callable<TapUsageReportDto>> tasks = taps.stream()
                .<Callable<TapUsageReportDto>>map(tap -> () -> service.fetchReportFor(new FetchUsageReportCommand(tap.id())))
                .toList();

        try (ExecutorService executor = Executors.newFixedThreadPool(tapCount)) {
            List<Future<TapUsageReportDto>> futures = executor.invokeAll(tasks);
            for (Future<TapUsageReportDto> future : futures) {
                TapUsageReportDto report = future.get();
                assertNotNull(report);
                assertEquals(1, report.pourSessionList().size());
            }
        }
    }

    private static PricingPort fixedPricingPort(double pricePerLiter) {
        return new PricingPort() {
            @Override
            public double getPricePerLiter() {
                return pricePerLiter;
            }
        };
    }

    private static TimeProviderPort mutableTimeProvider(AtomicReference<Instant> clock) {
        return new TimeProviderPort() {
            @Override
            public Instant now() {
                return clock.get();
            }
        };
    }
}