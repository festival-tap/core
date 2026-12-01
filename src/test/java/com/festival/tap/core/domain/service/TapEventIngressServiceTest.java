package com.festival.tap.core.domain.service;

import com.festival.tap.core.ports.dto.TapDto;
import com.festival.tap.core.ports.dto.TapEventDto;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.exception.TapConflictException;
import com.festival.tap.core.ports.exception.TapNotFoundException;
import com.festival.tap.core.ports.in.command.CreateTapCommand;
import com.festival.tap.core.ports.in.command.TapEventCommand;
import com.festival.tap.core.ports.out.TapEventFetchingPort;
import com.festival.tap.core.ports.out.TapEventPublishingPort;
import com.festival.tap.core.ports.out.TapRegistryPort;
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

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link TapEventIngressService}, covering tap state transitions,
 * sequence assignment, validation, conflict handling, engine recreation, and concurrent
 * event registration.
 *
 * <h2>Tested Methods on {@link TapEventIngressService}</h2>
 * <ul>
 *   <li>{@link TapEventIngressService#TapEventIngressService(TapRegistryPort, TapEventFetchingPort, TapEventPublishingPort)} &mdash;
 *       initializes the service with registry, event-fetching, and event-publishing ports</li>
 *   <li>{@link TapEventIngressService#registerTapState(TapEventCommand)} &mdash; validates tap existence,
 *       state transitions, and status values, then appends the next sequenced {@link TapEventDto}</li>
 * </ul>
 *
 * <h2>Test Cases</h2>
 *
 * <h3>Happy Path</h3>
 * <ol>
 *   <li>{@link #registersOpenAndCloseTransitionsWithSequentialNumbers()} &mdash; Registers an {@code "open"}
 *       event followed by a {@code "close"} event for an existing tap, verifying normalized statuses,
 *       1-based sequence numbers, and stream retrieval via {@link TapEventFetchingPort#streamForTap(String)}.</li>
 * </ol>
 *
 * <h3>Edge Cases</h3>
 * <ol>
 *   <li>{@link #normalizesCaseAndWhitespaceInStatus()} &mdash; Accepts mixed-case or padded status strings
 *       such as {@code " OPEN "} and normalizes them to {@code "open"}.</li>
 *   <li>{@link #isolatesEventStreamsAcrossDistinctTaps()} &mdash; Events appended for one tap do not
 *       appear in the stream of another tap.</li>
 *   <li>{@link #startsFreshAfterEngineRecreation()} &mdash; Destroying and recreating the in-memory
 *       persistence engine starts from an empty stream with sequence numbering back at {@code 0}.</li>
 * </ol>
 *
 * <h3>Failure Paths</h3>
 * <ol>
 *   <li>{@link #rejectsNullConstructorDependencies()} &mdash; Passing {@code null} for any required port
 *       throws {@link NullPointerException}.</li>
 *   <li>{@link #rejectsNullOrUnsupportedStatusCommand()} &mdash; Passing {@code null} or an unsupported status
 *       throws {@link InvalidTapCommandException} without appending events.</li>
 *   <li>{@link #rejectsEventForUnregisteredTap()} &mdash; Submitting an event for an unknown tap ID throws
 *       {@link TapNotFoundException} without modifying the event stream.</li>
 *   <li>{@link #rejectsRedundantStateTransitions()} &mdash; Opening an already-open tap or closing an
 *       already-closed tap throws {@link TapConflictException} without appending duplicate state changes.</li>
 * </ol>
 *
 * <h3>Idempotency</h3>
 * <ol>
 *   <li>{@link #leavesEventStreamUnchangedAfterRejectedAndConflictingCommands()} &mdash; Repeated invalid,
 *       missing-tap, or conflicting state commands leave the stream state untouched.</li>
 * </ol>
 *
 * <h3>Concurrency</h3>
 * <ol>
 *   <li>{@link #handlesConcurrentEventsAcrossDistinctTaps()} &mdash; Concurrent state registrations across
 *       independent taps persist each tap's events without cross-stream interference.</li>
 * </ol>
 *
 * <h2>Implementation Details</h2>
 * <p>Uses real {@link TapRegistryPort}, {@link TapEventFetchingPort}, and {@link TapEventPublishingPort}
 * instances obtained from {@link Persistence#using(PersistenceEngine)} over {@link Jdk#inMemory()}
 * rather than mocks. Engine resets destroy and recreate the in-memory engine via
 * {@link #resetPersistence()} rather than calling engine clear hooks or coupling tests to engine
 * internals. Assertion lambdas isolate single invocations to satisfy static analysis rules.</p>
 */
class TapEventIngressServiceTest {

    private TapRegistryPort registry;
    private TapEventFetchingPort eventFetching;
    private TapEventPublishingPort eventPublishing;
    private TapService tapService;
    private TapEventIngressService service;

    /**
     * Initializes a fresh in-memory persistence engine and domain service graph
     * before each test.
     */
    @BeforeEach
    void setUp() {
        resetPersistence();
    }

    /**
     * Destroys and recreates the in-memory {@link PersistenceEngine}, port
     * bindings, and application services so each test or reset starts cleanly.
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
        this.service = new TapEventIngressService(registry, eventFetching, eventPublishing);
    }

    // --- Happy Path ---

    /**
     * Verifies that registering {@code "open"} then {@code "close"} for an
     * existing tap appends sequenced events in order.
     */
    @Test
    void registersOpenAndCloseTransitionsWithSequentialNumbers() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        Instant t0 = Instant.parse("2026-12-01T10:00:00Z");

        service.registerTapState(new TapEventCommand("evt-1", tap.id(), "open", t0));
        service.registerTapState(new TapEventCommand("evt-2", tap.id(), "close", t0.plusSeconds(15)));

        List<TapEventDto> stream = eventFetching.streamForTap(tap.id());
        assertEquals(2, stream.size());
        assertEquals(1L, stream.get(0).sequenceNumber());
        assertEquals("open", stream.get(0).status());
        assertEquals(2L, stream.get(1).sequenceNumber());
        assertEquals("close", stream.get(1).status());
        assertEquals(2L, eventFetching.getCurrentSequenceNumber(tap.id()));
    }

    // --- Edge Cases ---

    /**
     * Verifies that status strings with surrounding whitespace or mixed casing
     * are normalized before persistence.
     */
    @Test
    void normalizesCaseAndWhitespaceInStatus() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        Instant now = Instant.parse("2026-12-01T10:05:00Z");

        service.registerTapState(new TapEventCommand("evt-1", tap.id(), " OPEN ", now));

        List<TapEventDto> stream = eventFetching.streamForTap(tap.id());
        assertEquals(1, stream.size());
        assertEquals("open", stream.get(0).status());
    }

    /**
     * Verifies that events recorded for one tap do not appear in another tap's
     * stream.
     */
    @Test
    void isolatesEventStreamsAcrossDistinctTaps() {
        TapDto first = tapService.create(new CreateTapCommand(0.5));
        TapDto second = tapService.create(new CreateTapCommand(0.75));
        Instant now = Instant.parse("2026-12-01T10:10:00Z");

        service.registerTapState(new TapEventCommand("evt-1", first.id(), "open", now));

        assertEquals(1, eventFetching.streamForTap(first.id()).size());
        assertTrue(eventFetching.streamForTap(second.id()).isEmpty());
        assertEquals(0L, eventFetching.getCurrentSequenceNumber(second.id()));
    }

    /**
     * Verifies that recreating the persistence engine starts with an empty
     * stream and resets sequence numbering.
     */
    @Test
    void startsFreshAfterEngineRecreation() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        Instant now = Instant.parse("2026-12-01T10:15:00Z");

        service.registerTapState(new TapEventCommand("evt-1", tap.id(), "open", now));
        assertEquals(1L, eventFetching.getCurrentSequenceNumber(tap.id()));

        resetPersistence();

        TapDto recreatedTap = tapService.create(new CreateTapCommand(0.5));
        assertTrue(eventFetching.streamForTap(recreatedTap.id()).isEmpty());
        assertEquals(0L, eventFetching.getCurrentSequenceNumber(recreatedTap.id()));
        service.registerTapState(new TapEventCommand("evt-2", recreatedTap.id(), "open", now.plusSeconds(5)));
        assertEquals(1L, eventFetching.getCurrentSequenceNumber(recreatedTap.id()));
    }

    // --- Failure Paths ---

    /**
     * Verifies that constructing {@link TapEventIngressService} with any
     * {@code null} port throws {@link NullPointerException}.
     */
    @Test
    void rejectsNullConstructorDependencies() {
        assertThrows(NullPointerException.class, () -> new TapEventIngressService(null, eventFetching, eventPublishing));
        assertThrows(NullPointerException.class, () -> new TapEventIngressService(registry, null, eventPublishing));
        assertThrows(NullPointerException.class, () -> new TapEventIngressService(registry, eventFetching, null));
    }

    /**
     * Verifies that a {@code null} command or an unsupported status throws
     * {@link InvalidTapCommandException} without appending to the stream.
     */
    @Test
    void rejectsNullOrUnsupportedStatusCommand() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        Instant now = Instant.parse("2026-12-01T10:20:00Z");
        TapEventCommand unsupportedStatusCommand = new TapEventCommand("evt-1", tap.id(), "pause", now);

        assertThrows(InvalidTapCommandException.class, () -> service.registerTapState(null));
        assertThrows(InvalidTapCommandException.class, () -> service.registerTapState(unsupportedStatusCommand));
        assertTrue(eventFetching.streamForTap(tap.id()).isEmpty());
    }

    /**
     * Verifies that registering an event for an unknown tap ID throws
     * {@link TapNotFoundException}.
     */
    @Test
    void rejectsEventForUnregisteredTap() {
        Instant now = Instant.parse("2026-12-01T10:25:00Z");
        TapEventCommand command = new TapEventCommand("evt-1", "missing-tap", "open", now);

        assertThrows(TapNotFoundException.class, () -> service.registerTapState(command));
        assertTrue(eventFetching.streamForTap("missing-tap").isEmpty());
    }

    /**
     * Verifies that opening an already-open tap or closing an already-closed
     * tap throws {@link TapConflictException}.
     */
    @Test
    void rejectsRedundantStateTransitions() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        Instant now = Instant.parse("2026-12-01T10:30:00Z");
        TapEventCommand prematureClose = new TapEventCommand("evt-1", tap.id(), "close", now);
        TapEventCommand duplicateOpen = new TapEventCommand("evt-3", tap.id(), "open", now.plusSeconds(2));

        assertThrows(TapConflictException.class, () -> service.registerTapState(prematureClose));

        service.registerTapState(new TapEventCommand("evt-2", tap.id(), "open", now.plusSeconds(1)));
        assertThrows(TapConflictException.class, () -> service.registerTapState(duplicateOpen));

        assertEquals(1, eventFetching.streamForTap(tap.id()).size());
    }

    // --- Idempotency ---

    /**
     * Verifies that repeated rejected or conflicting commands do not append
     * stray events to the tap stream.
     */
    @Test
    void leavesEventStreamUnchangedAfterRejectedAndConflictingCommands() {
        TapDto tap = tapService.create(new CreateTapCommand(0.5));
        Instant now = Instant.parse("2026-12-01T10:35:00Z");
        TapEventCommand conflictingClose = new TapEventCommand("evt-1", tap.id(), "close", now);
        TapEventCommand invalidStatus = new TapEventCommand("evt-2", tap.id(), "invalid", now);

        assertThrows(TapConflictException.class, () -> service.registerTapState(conflictingClose));
        assertThrows(TapConflictException.class, () -> service.registerTapState(conflictingClose));
        assertThrows(InvalidTapCommandException.class, () -> service.registerTapState(invalidStatus));

        assertTrue(eventFetching.streamForTap(tap.id()).isEmpty());
        assertEquals(0L, eventFetching.getCurrentSequenceNumber(tap.id()));
    }

    // --- Concurrency ---

    /**
     * Verifies that concurrent state registrations across distinct taps succeed
     * without interfering with one another.
     */
    @Test
    void handlesConcurrentEventsAcrossDistinctTaps() throws InterruptedException, ExecutionException {
        int tapCount = 16;
        Instant now = Instant.parse("2026-12-01T10:40:00Z");
        List<TapDto> taps = java.util.stream.IntStream.range(0, tapCount)
                .mapToObj(i -> tapService.create(new CreateTapCommand(0.5)))
                .toList();

        List<Callable<String>> tasks = java.util.stream.IntStream.range(0, tapCount)
                .<Callable<String>>mapToObj(i -> () -> {
                    String tapId = taps.get(i).id();
                    service.registerTapState(new TapEventCommand("evt-" + i, tapId, "open", now.plusSeconds(i)));
                    return tapId;
                })
                .toList();

        try (ExecutorService executor = Executors.newFixedThreadPool(tapCount)) {
            List<Future<String>> futures = executor.invokeAll(tasks);
            for (Future<String> future : futures) {
                String tapId = future.get();
                assertEquals(1, eventFetching.streamForTap(tapId).size());
                assertEquals(1L, eventFetching.getCurrentSequenceNumber(tapId));
            }
        }
    }
}