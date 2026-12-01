package com.festival.tap.core.domain.service;

import com.festival.tap.core.ports.dto.TapDto;
import com.festival.tap.core.ports.dto.TapEventDto;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.in.command.CreateTapCommand;
import com.festival.tap.core.ports.out.TapRegistryPort;
import com.festivaltap.persistence.Persistence;
import com.festivaltap.persistence.PersistenceEngine;
import com.sugarcoatlabs.persistence.Jdk;
import com.sugarcoatlabs.persistence.event.EventStreamEngine;
import com.sugarcoatlabs.persistence.state.StateStoreEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link TapService}, covering tap registration, listing,
 * command validation, engine recreation, and concurrent creation.
 *
 * <h2>Tested Methods on {@link TapService}</h2>
 * <ul>
 *   <li>{@link TapService#TapService(TapRegistryPort)} &mdash; initializes the service with a tap registry port</li>
 *   <li>{@link TapService#create(CreateTapCommand)} &mdash; creates a tap with a generated identifier and persists it in the registry</li>
 *   <li>{@link TapService#findAll()} &mdash; returns an unmodifiable list of registered taps</li>
 * </ul>
 *
 * <h2>Test Cases</h2>
 *
 * <h3>Happy Path</h3>
 * <ol>
 *   <li>{@link #createsPersistsAndListsTapsViaPersistenceRegistry()} &mdash; Creates multiple taps with
 *       distinct flow volumes, assigns unique non-blank identifiers, stores each {@link TapDto} in the
 *       registry, exposes them via {@link TapService#findAll()}, and returns an unmodifiable list.</li>
 * </ol>
 *
 * <h3>Edge Cases</h3>
 * <ol>
 *   <li>{@link #returnsEmptyListWhenNoTapsAreRegistered()} &mdash; Calling {@link TapService#findAll()}
 *       on a fresh registry returns an empty list.</li>
 *   <li>{@link #startsFreshAfterEngineRecreation()} &mdash; Destroying and recreating the in-memory
 *       persistence engine starts from an empty registry with no previously created taps.</li>
 * </ol>
 *
 * <h3>Failure Paths</h3>
 * <ol>
 *   <li>{@link #rejectsNullConstructorDependency()} &mdash; Passing {@code null} for {@link TapRegistryPort}
 *       throws {@link NullPointerException}.</li>
 *   <li>{@link #rejectsInvalidCreateCommandsWithoutPersisting()} &mdash; Passing a {@code null} command to
 *       {@link TapService#create(CreateTapCommand)} or constructing {@link CreateTapCommand} with invalid
 *       {@code flowVolume} values throws {@link InvalidTapCommandException} and leaves the registry empty.</li>
 * </ol>
 *
 * <h3>Idempotency</h3>
 * <ol>
 *   <li>{@link #leavesRegistryUnchangedAfterRejectedCommands()} &mdash; Rejected commands do not write
 *       partial or stray entries to the registry, keeping repeated invalid calls side-effect free.</li>
 * </ol>
 *
 * <h3>Concurrency</h3>
 * <ol>
 *   <li>{@link #createsTapsConcurrentlyWithoutLostOrDuplicateIds()} &mdash; Concurrent
 *       {@link TapService#create(CreateTapCommand)} calls produce unique identifiers and persist every
 *       tap in the store without loss.</li>
 * </ol>
 *
 * <h2>Implementation Details</h2>
 * <p>Uses {@link Persistence#using(PersistenceEngine)} over {@link Jdk#inMemory()} to obtain a real
 * {@link TapRegistryPort} rather than a mock. Engine resets destroy and recreate the in-memory
 * engine via {@link #resetPersistence()} rather than calling engine clear hooks or coupling tests
 * to engine internals. Assertion lambdas isolate single invocations to satisfy static analysis rules.</p>
 */
class TapServiceTest {

    private TapRegistryPort registry;
    private TapService service;

    /**
     * Initializes a fresh in-memory persistence engine and {@link TapService}
     * before each test.
     */
    @BeforeEach
    void setUp() {
        resetPersistence();
    }

    /**
     * Destroys and recreates the in-memory {@link PersistenceEngine}, port
     * binding, and {@link TapService} so each test or reset starts cleanly.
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

        this.registry = Persistence.using(engine).tapRegistry();
        this.service = new TapService(registry);
    }

    // --- Happy Path ---

    /**
     * Verifies that {@link TapService#create(CreateTapCommand)} assigns distinct
     * non-blank identifiers, stores each {@link TapDto} in the registry, and
     * returns an unmodifiable list from {@link TapService#findAll()}.
     */
    @Test
    void createsPersistsAndListsTapsViaPersistenceRegistry() {
        TapDto first = service.create(new CreateTapCommand(0.5));
        TapDto second = service.create(new CreateTapCommand(0.75));

        assertNotNull(first.id());
        assertFalse(first.id().isBlank());
        assertEquals(0.5, first.flowVolume());

        assertNotNull(second.id());
        assertNotEquals(first.id(), second.id());
        assertEquals(0.75, second.flowVolume());

        List<TapDto> allTaps = service.findAll();
        assertEquals(2, allTaps.size());
        assertTrue(allTaps.containsAll(List.of(first, second)));
        assertTrue(registry.exists(first.id()));
        assertTrue(registry.exists(second.id()));
        assertThrows(UnsupportedOperationException.class, () -> allTaps.add(first));
    }

    // --- Edge Cases ---

    /**
     * Verifies that {@link TapService#findAll()} returns an empty list when no
     * taps have been registered.
     */
    @Test
    void returnsEmptyListWhenNoTapsAreRegistered() {
        assertTrue(service.findAll().isEmpty());
    }

    /**
     * Verifies that recreating the persistence engine clears previously created
     * taps and starts from an empty registry.
     */
    @Test
    void startsFreshAfterEngineRecreation() {
        TapDto created = service.create(new CreateTapCommand(0.5));
        assertTrue(registry.exists(created.id()));

        resetPersistence();

        assertFalse(registry.exists(created.id()));
        assertTrue(service.findAll().isEmpty());
    }

    // --- Failure Paths ---

    /**
     * Verifies that constructing {@link TapService} with a {@code null}
     * {@link TapRegistryPort} throws {@link NullPointerException}.
     */
    @Test
    void rejectsNullConstructorDependency() {
        assertThrows(NullPointerException.class, () -> new TapService(null));
    }

    /**
     * Verifies that passing a {@code null} command to
     * {@link TapService#create(CreateTapCommand)} or constructing
     * {@link CreateTapCommand} with invalid {@code flowVolume} values throws
     * {@link InvalidTapCommandException} without persisting anything.
     */
    @Test
    void rejectsInvalidCreateCommandsWithoutPersisting() {
        assertThrows(InvalidTapCommandException.class, () -> service.create(null));
        for (double invalidFlow : List.of(0.0, -0.5, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertThrows(InvalidTapCommandException.class, () -> new CreateTapCommand(invalidFlow));
        }
        assertTrue(service.findAll().isEmpty());
    }

    // --- Idempotency ---

    /**
     * Verifies that repeated rejected commands leave the registry empty with no
     * side effects.
     */
    @Test
    void leavesRegistryUnchangedAfterRejectedCommands() {
        assertThrows(InvalidTapCommandException.class, () -> service.create(null));
        assertThrows(InvalidTapCommandException.class, () -> new CreateTapCommand(-1.0));
        assertThrows(InvalidTapCommandException.class, () -> new CreateTapCommand(-1.0));

        assertTrue(service.findAll().isEmpty());
    }

    // --- Concurrency ---

    /**
     * Verifies that concurrent {@link TapService#create(CreateTapCommand)}
     * calls against the in-memory store generate unique IDs without losing any
     * registered taps.
     */
    @Test
    void createsTapsConcurrentlyWithoutLostOrDuplicateIds() throws InterruptedException, ExecutionException {
        int threads = 8;
        List<Callable<TapDto>> tasks = java.util.stream.IntStream.range(0, threads)
                .<Callable<TapDto>>mapToObj(i -> {
                    CreateTapCommand command = new CreateTapCommand(0.25 + (i * 0.05));
                    return () -> service.create(command);
                })
                .toList();

        Set<String> ids = new HashSet<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<TapDto>> futures = executor.invokeAll(tasks);
            for (Future<TapDto> future : futures) {
                TapDto created = future.get();
                assertTrue(ids.add(created.id()), "Duplicate tap id generated: " + created.id());
                assertTrue(registry.exists(created.id()));
            }
        }

        assertEquals(threads, service.findAll().size());
    }
}