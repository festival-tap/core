package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.PourSessionDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link PourSession}, covering temporal invariants, open/closed
 * session state, pour duration/volume/spend/price calculations, and DTO mapping.
 *
 * <h2>Tested Methods on {@link PourSession}</h2>
 * <ul>
 *   <li>{@link PourSession#PourSession(String, double, Instant, Instant, double)} &mdash; creates a beer-dispensing interval for a tap</li>
 *   <li>{@link PourSession#fromDto(PourSessionDto)} &mdash; reconstructs a {@link PourSession} from a boundary {@link PourSessionDto}</li>
 *   <li>{@link PourSession#toDto(Instant)} &mdash; exports a {@link PourSession} to a boundary {@link PourSessionDto}, including US-09 metrics</li>
 *   <li>{@link PourSession#isOpen()} &mdash; whether the pour session is still in progress ({@code closedAt == null})</li>
 *   <li>{@link PourSession#durationMillis(Instant)} &mdash; session duration in milliseconds up to {@code closedAt} or {@code snapshotAt}</li>
 *   <li>{@link PourSession#totalVolumeDispensed(Instant)} &mdash; beer volume dispensed in litres over the session</li>
 *   <li>{@link PourSession#totalSpent(Instant)} &mdash; spent amount mapped 1:1 with dispensed volume</li>
 *   <li>{@link PourSession#totalPrice(Instant)} &mdash; monetary price (volume × beer price)</li>
 *   <li>{@link PourSession#tapId()} &mdash; identifier of the tap dispenser</li>
 *   <li>{@link PourSession#tapFlowVolume()} &mdash; dispensing flow rate in litres per second</li>
 *   <li>{@link PourSession#openedAt()} &mdash; timestamp when dispensing started</li>
 *   <li>{@link PourSession#closedAt()} &mdash; timestamp when dispensing ended, or {@code null} if open</li>
 *   <li>{@link PourSession#beerPrice()} &mdash; price charged per litre</li>
 * </ul>
 */
class PourSessionTest {

    @Test
    void enforcesTemporalAndStructuralInvariants() {
        Instant openedAt = Instant.parse("2026-12-01T00:00:10Z");
        Instant earlierClose = Instant.parse("2026-12-01T00:00:05Z");

        assertThrows(IllegalArgumentException.class, () -> new PourSession(null, 0.5, openedAt, null, 12.0));
        assertThrows(IllegalArgumentException.class, () -> new PourSession(" ", 0.5, openedAt, null, 12.0));

        // FIXED: Changed from NullPointerException to IllegalArgumentException to match the production code
        assertThrows(IllegalArgumentException.class, () -> new PourSession("tap-1", 0.5, null, null, 12.0));

        assertThrows(IllegalArgumentException.class, () -> new PourSession("tap-1", 0.5, openedAt, earlierClose, 12.0));
        assertThrows(IllegalArgumentException.class, () -> PourSession.fromDto(null));
    }

    @Test
    void calculatesMetricsForClosedSession() {
        Instant openedAt = Instant.parse("2026-12-01T00:00:00Z");
        Instant closedAt = Instant.parse("2026-12-01T00:00:20Z");
        Instant snapshotAt = Instant.parse("2026-12-01T00:01:00Z");

        PourSession session = new PourSession("tap-1", 0.5, openedAt, closedAt, 12.0);
        assertFalse(session.isOpen());
        assertEquals("tap-1", session.tapId());
        assertEquals(0.5, session.tapFlowVolume());
        assertEquals(openedAt, session.openedAt());
        assertEquals(closedAt, session.closedAt());
        assertEquals(12.0, session.beerPrice());

        assertEquals(20_000L, session.durationMillis(snapshotAt));
        assertEquals(10.0, session.totalVolumeDispensed(snapshotAt), 1e-9);

        // US-09: totalSpent is 1:1 with volume (10.0 L = 10.0 spent)
        assertEquals(10.0, session.totalSpent(snapshotAt), 1e-9);

        // US-09: totalPrice is volume * beerPrice (10.0 * 12.0 = 120.0)
        assertEquals(120.0, session.totalPrice(snapshotAt), 1e-9);

        // US-09: toDto now requires the snapshotAt timestamp
        PourSessionDto dto = session.toDto(snapshotAt);
        assertEquals(session, PourSession.fromDto(dto));
    }

    @Test
    void calculatesMetricsForOpenSessionAndValidatesSnapshot() {
        Instant openedAt = Instant.parse("2026-12-01T00:00:10Z");
        Instant snapshotAt = Instant.parse("2026-12-01T00:00:25Z");
        Instant beforeOpen = Instant.parse("2026-12-01T00:00:05Z");

        PourSession session = new PourSession("tap-1", 0.5, openedAt, null, 10.0);
        assertTrue(session.isOpen());
        assertNull(session.closedAt());

        // Assuming your durationMillis throws NPE when snapshotAt is null based on implicit .isBefore() call
        assertThrows(NullPointerException.class, () -> session.durationMillis(null));
        assertThrows(IllegalArgumentException.class, () -> session.durationMillis(beforeOpen));

        assertEquals(15_000L, session.durationMillis(snapshotAt));
        assertEquals(7.5, session.totalVolumeDispensed(snapshotAt), 1e-9);

        // US-09: totalSpent is 1:1 with volume (7.5 L = 7.5 spent)
        assertEquals(7.5, session.totalSpent(snapshotAt), 1e-9);

        // US-09: totalPrice is volume * beerPrice (7.5 * 10.0 = 75.0)
        assertEquals(75.0, session.totalPrice(snapshotAt), 1e-9);

        // US-09: toDto now requires the snapshotAt timestamp
        PourSessionDto dto = session.toDto(snapshotAt);
        assertEquals(session, PourSession.fromDto(dto));
    }
}