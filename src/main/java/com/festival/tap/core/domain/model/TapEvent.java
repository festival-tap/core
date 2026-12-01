package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.TapEventDto;

import java.time.Instant;
import java.util.UUID;

/**
 * <h2>Immutable Domain Event – Tap Operational State Transition</h2>
 *
 * <p>Captures an immutable, point-in-time operational state transition within a
 * tap's event stream, ordered strictly by 1-based {@code sequenceNumber}.</p>
 *
 * @param sequenceNumber 1-based stream position (must be {@code >= 1})
 * @param eventId        globally unique identifier for idempotency and tracing
 * @param tapId          business identifier of the tap asset (non-null, non-blank)
 * @param status         operational state value (non-null, non-blank)
 * @param occurredAt     UTC timestamp of the state transition (non-null)
 */
public record TapEvent(
        long sequenceNumber,
        UUID eventId,
        String tapId,
        String status,
        Instant occurredAt
) {

    /**
     * Enforces structural integrity for a tap domain event.
     *
     * @throws IllegalArgumentException if any invariant is violated
     */
    public TapEvent {
        if (sequenceNumber < 1) {
            throw new IllegalArgumentException("sequenceNumber must be >= 1");
        }
        if (eventId == null) {
            throw new IllegalArgumentException("eventId must not be null");
        }
        if (tapId == null || tapId.isBlank()) {
            throw new IllegalArgumentException("tapId must not be null or blank");
        }
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("status must not be null or blank");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt must not be null");
        }
    }

    /**
     * Rehydrates a {@code TapEvent} from a boundary {@link TapEventDto}.
     *
     * @param dto boundary event DTO (non-null)
     * @return domain {@link TapEvent} instance
     */
    public static TapEvent fromDto(TapEventDto dto) {
        if (dto == null) {
            throw new IllegalArgumentException("TapEventDto must not be null");
        }
        return new TapEvent(dto.sequenceNumber(), dto.eventId(), dto.tapId(), dto.status(), dto.occurredAt());
    }

    /**
     * Converts this domain event into a boundary {@link TapEventDto}.
     *
     * @return immutable {@link TapEventDto}
     */
    public TapEventDto toDto() {
        return new TapEventDto(sequenceNumber, eventId, tapId, status, occurredAt);
    }

    /**
     * Returns a compact summary of this event.
     *
     * @return formatted event string
     */
    @Override
    public String toString() {
        return String.format("TapEvent{tapId=%s, status=%s, seq=%d, eventId=%s}",
                tapId, status, sequenceNumber, eventId.toString().substring(0, 8));
    }
}
