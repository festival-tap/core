package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.TapDto;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link Tap}, covering structural invariants, boundary DTO
 * conversions, and diagnostic formatting.
 *
 * <h2>Tested Methods on {@link Tap}</h2>
 * <ul>
 *   <li>{@link Tap#Tap(String, double)} &mdash; creates a validated tap dispenser configuration</li>
 *   <li>{@link Tap#fromDto(TapDto)} &mdash; reconstructs a {@link Tap} from a boundary {@link TapDto}</li>
 *   <li>{@link Tap#toDto()} &mdash; exports a {@link Tap} to a boundary {@link TapDto}</li>
 *   <li>{@link Tap#toString()} &mdash; produces a compact diagnostic string for logging</li>
 *   <li>{@link Tap#id()} &mdash; tap dispenser identifier</li>
 *   <li>{@link Tap#flowVolume()} &mdash; configured dispensing flow rate in litres per second</li>
 * </ul>
 */
class TapTest {

    @Test
    void rejectsNullOrBlankIdAndNonPositiveOrNonFiniteFlowVolume() {
        assertThrows(IllegalArgumentException.class, () -> new Tap(null, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Tap("", 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Tap("   ", 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Tap("tap-1", 0.0));
        assertThrows(IllegalArgumentException.class, () -> new Tap("tap-1", -0.25));
        assertThrows(IllegalArgumentException.class, () -> new Tap("tap-1", Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Tap("tap-1", Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new Tap("tap-1", Double.NEGATIVE_INFINITY));
    }

    @Test
    void convertsBetweenDomainAndDtoAndFormatsSummary() {
        Tap tap = new Tap("tap-123456789", 0.5);
        assertEquals("tap-123456789", tap.id());
        assertEquals(0.5, tap.flowVolume());

        TapDto dto = tap.toDto();
        assertEquals(new TapDto("tap-123456789", 0.5), dto);
        assertEquals(tap, Tap.fromDto(dto));
        assertThrows(IllegalArgumentException.class, () -> Tap.fromDto(null));
        assertTrue(tap.toString().contains("tap-1234"));
    }
}
