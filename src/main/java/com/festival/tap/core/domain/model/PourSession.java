package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.PourSessionDto;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * <h2>Pour Session</h2>
 *
 * <p>Immutable domain representation of a single beer dispensing interval on a tap,
 * either completed ({@code closedAt != null}) or active ({@code closedAt == null}).</p>
 *
 * @param tapId         unique identifier of the tap dispenser (non-null, non-blank)
 * @param tapFlowVolume configured flow rate in litres per second
 * @param openedAt      UTC timestamp when the pour opened (non-null)
 * @param closedAt      UTC timestamp when the pour closed, or {@code null} if open
 * @param beerPrice     unit price per litre
 */
public record PourSession(
        String tapId,
        double tapFlowVolume,
        Instant openedAt,
        Instant closedAt,
        double beerPrice
) {

    /**
     * Enforces structural and temporal invariants for a pour session.
     *
     * @throws IllegalArgumentException if invariants are violated
     */
    public PourSession {
        if (tapId == null || tapId.isBlank()) {
            throw new IllegalArgumentException("tapId must not be null or blank");
        }
        Objects.requireNonNull(openedAt, "openedAt timestamp is mandatory for a pour session.");
        if (closedAt != null && closedAt.isBefore(openedAt)) {
            throw new IllegalArgumentException("closedAt cannot be before openedAt.");
        }
    }

    /**
     * Rehydrates a {@code PourSession} from a boundary {@link PourSessionDto}.
     *
     * @param dto boundary session DTO (non-null)
     * @return domain {@link PourSession} instance
     */
    public static PourSession fromDto(PourSessionDto dto) {
        if (dto == null) {
            throw new IllegalArgumentException("PourSessionDto must not be null");
        }
        return new PourSession(dto.tapId(), dto.tapFlowVolume(), dto.openedAt(), dto.closedAt(), dto.beerPrice());
    }

    /**
     * Converts this session into a boundary {@link PourSessionDto}.
     *
     * @return immutable {@link PourSessionDto}
     */
    public PourSessionDto toDto() {
        return new PourSessionDto(tapId, tapFlowVolume, openedAt, closedAt, beerPrice);
    }

    /**
     * Indicates whether this pour session is currently open.
     *
     * @return {@code true} if {@code closedAt == null}
     */
    public boolean isOpen() {
        return Objects.isNull(closedAt);
    }

    /**
     * Computes pour duration in milliseconds up to {@code snapshotAt} for open sessions
     * or up to {@code closedAt} for closed sessions.
     *
     * @param snapshotAt snapshot timestamp used when open
     * @return duration in milliseconds
     */
    public long durationMillis(Instant snapshotAt) {
        if (isOpen()) {
            Objects.requireNonNull(snapshotAt, "snapshotAt must not be null for an open session");
            if (snapshotAt.isBefore(openedAt)) {
                throw new IllegalArgumentException("snapshotAt cannot be before openedAt");
            }
        }
        Instant end = isOpen() ? snapshotAt : closedAt;
        return Duration.between(openedAt, end).toMillis();
    }

    /**
     * Computes dispensed volume in litres for this session.
     *
     * @param snapshotAt snapshot timestamp used when open
     * @return dispensed volume in litres
     */
    public double totalVolumeDispensed(Instant snapshotAt) {
        return (durationMillis(snapshotAt) / 1000.0) * tapFlowVolume;
    }

    /**
     * Computes total spend for this session based on dispensed volume and {@code beerPrice}.
     *
     * @param snapshotAt snapshot timestamp used when open
     * @return total spent amount
     */
    public double totalSpent(Instant snapshotAt) {
        return totalVolumeDispensed(snapshotAt) * beerPrice;
    }
}
