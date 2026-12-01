package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.TapEventDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link TapEvent}, covering sequence and field invariants,
 * boundary DTO conversions, and diagnostic formatting.
 *
 * <h2>Tested Methods on {@link TapEvent}</h2>
 * <ul>
 *   <li>{@link TapEvent#TapEvent(long, UUID, String, String, Instant)} &mdash; creates an immutable state-transition event in a tap stream</li>
 *   <li>{@link TapEvent#fromDto(TapEventDto)} &mdash; reconstructs a {@link TapEvent} from a boundary {@link TapEventDto}</li>
 *   <li>{@link TapEvent#toDto()} &mdash; exports a {@link TapEvent} to a boundary {@link TapEventDto}</li>
 *   <li>{@link TapEvent#toString()} &mdash; produces a compact diagnostic string for tracing</li>
 *   <li>{@link TapEvent#sequenceNumber()} &mdash; 1-based position of the event within the tap's stream</li>
 *   <li>{@link TapEvent#eventId()} &mdash; unique identifier of the event</li>
 *   <li>{@link TapEvent#tapId()} &mdash; identifier of the tap dispenser that emitted the event</li>
 *   <li>{@link TapEvent#status()} &mdash; operational state value recorded by the transition</li>
 *   <li>{@link TapEvent#occurredAt()} &mdash; timestamp when the state transition occurred</li>
 * </ul>
 */
class TapEventTest {

    @Test
    void rejectsInvalidSequenceNumbersAndMissingFields() {
        UUID eventId = UUID.randomUUID();
        Instant occurredAt = Instant.parse("2026-12-01T00:00:00Z");

        assertThrows(IllegalArgumentException.class, () -> new TapEvent(0L, eventId, "tap-1", "open", occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(-3L, eventId, "tap-1", "open", occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(1L, null, "tap-1", "open", occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(1L, eventId, null, "open", occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(1L, eventId, "  ", "open", occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(1L, eventId, "tap-1", null, occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(1L, eventId, "tap-1", " ", occurredAt));
        assertThrows(IllegalArgumentException.class, () -> new TapEvent(1L, eventId, "tap-1", "open", null));
    }

    @Test
    void convertsBetweenDomainAndDtoAndFormatsSummary() {
        UUID eventId = UUID.fromString("12345678-1234-1234-1234-1234567890ab");
        Instant occurredAt = Instant.parse("2026-12-01T00:00:00Z");

        TapEvent event = new TapEvent(1L, eventId, "tap-1", "open", occurredAt);
        assertEquals(1L, event.sequenceNumber());
        assertEquals(eventId, event.eventId());
        assertEquals("tap-1", event.tapId());
        assertEquals("open", event.status());
        assertEquals(occurredAt, event.occurredAt());

        TapEventDto dto = event.toDto();
        assertEquals(new TapEventDto(1L, eventId, "tap-1", "open", occurredAt), dto);
        assertEquals(event, TapEvent.fromDto(dto));
        assertThrows(IllegalArgumentException.class, () -> TapEvent.fromDto(null));
        assertTrue(event.toString().contains("12345678"));
    }
}
