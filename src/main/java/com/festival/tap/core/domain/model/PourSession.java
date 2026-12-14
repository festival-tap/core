package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.PourSessionDto;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * <h2>Pour Session</h2>
 * <p>An immutable representation of a single beer dispensing event.
 * Captures telemetry metrics and performs commercial calculations based on the
 * duration from the tap opening to its closure.</p>
 *
 * <h3>Methods &amp; Commercial Calculations</h3>
 * <ul>
 *   <li>{@link #fromDto(PourSessionDto)} &mdash; Rehydrates a domain session from a boundary DTO.</li>
 *   <li>{@link #toDto(Instant)} &mdash; Exports this session to a boundary DTO, including US-09 calculated metrics.</li>
 *   <li>{@link #isOpen()} &mdash; Indicates whether the tap is currently pouring (no close timestamp).</li>
 *   <li>{@link #durationMillis(Instant)} &mdash; Computes the exact pour duration in milliseconds.</li>
 *   <li>{@link #totalVolumeDispensed(Instant)} &mdash; Computes the total litres of beer dispensed.</li>
 *   <li>{@link #totalSpent(Instant)} &mdash; Computes the total spent amount (mapped 1:1 with volume).</li>
 *   <li>{@link #totalPrice(Instant)} &mdash; Computes the total monetary price (spent amount × beer price).</li>
 * </ul>
 *
 * @param tapId         The unique identifier for the specific beer dispenser.
 * @param tapFlowVolume The configured flow rate of the tap in liters per second (L/s).
 * @param openedAt      The exact moment the tap interaction commenced, in UTC.
 * @param closedAt      The exact moment the tap interaction concluded, in UTC (null if currently open).
 * @param beerPrice     The unit price of the beer per liter (currency/L).
 */
public record PourSession(
        String tapId, double tapFlowVolume,
        Instant openedAt,
        Instant closedAt,
        double beerPrice
) {

    /**
     * Canonical constructor guard to enforce domain sanity boundaries.
     *
     * @throws IllegalArgumentException if openedAt is null, or if closedAt is not null and closedAt is before openedAt.
     */
    public PourSession {
        if (tapId == null || tapId.isBlank()) {
            throw new IllegalArgumentException("tapId must not be null or blank");
        }
        if (openedAt == null) {
            throw new IllegalArgumentException("OpenedAt timestamp is mandatory for a pour session.");
        }
        if (closedAt != null && closedAt.isBefore(openedAt)) {
            throw new IllegalArgumentException("ClosedAt cannot be before OpenedAt.");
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
     * Converts this session into a boundary {@link PourSessionDto} containing
     * US-09 calculated metrics (volume, spent, and price).
     *
     * @param snapshotAt the snapshot time for open sessions (ignored for closed sessions)
     * @return immutable {@link PourSessionDto}
     */
    public PourSessionDto toDto(Instant snapshotAt) {
        return new PourSessionDto(
                tapId,
                tapFlowVolume,
                openedAt,
                closedAt,
                beerPrice,
                totalVolumeDispensed(snapshotAt),
                totalSpent(snapshotAt),
                totalPrice(snapshotAt)
        );
    }

    /**
     * Determines if the tap is currently pouring.
     *
     * @return true if the tap has not been closed.
     */
    public boolean isOpen() {
        return Objects.isNull(closedAt);
    }

    /**
     * Calculates the exact duration of the pour in milliseconds (as a long).
     * For closed sessions, the duration is fixed; for open sessions, it is calculated up to the provided snapshot time.
     *
     * @param snapshotAt the time up to which the duration is calculated (for open sessions)
     * @return the duration in milliseconds (non‑negative)
     * @throws IllegalArgumentException if the session is open and snapshotAt is before openedAt
     */
    public long durationMillis(Instant snapshotAt) {
        if (isOpen() && snapshotAt.isBefore(openedAt)) {
            throw new IllegalArgumentException("snapshotAt cannot be before openedAt");
        }
        Instant end = isOpen() ? snapshotAt : closedAt;
        return Duration.between(openedAt, end).toMillis();
    }

    /**
     * Calculates the total volume of beer dispensed in this session.
     *
     * @param snapshotAt the snapshot time for open sessions (ignored for closed sessions)
     * @return total litres dispensed (with millisecond precision)
     */
    public double totalVolumeDispensed(Instant snapshotAt) {
        return (durationMillis(snapshotAt) / 1000.0) * tapFlowVolume;
    }

    /**
     * Calculates the total amount spent for this session.
     * <p>Per US-09, {@code totalSpent} is mapped 1:1 to the dispensed volume.</p>
     *
     * @param snapshotAt the snapshot time for open sessions (ignored for closed sessions)
     * @return total spent amount
     */
    public double totalSpent(Instant snapshotAt) {
        return totalVolumeDispensed(snapshotAt);
    }

    /**
     * Calculates the total monetary price for this session based on volume and price.
     * <p>Per US-09, {@code totalPrice} is calculated as {@code totalSpent * beerPrice}.</p>
     *
     * @param snapshotAt the snapshot time for open sessions (ignored for closed sessions)
     * @return total calculated price (in euros)
     */
    public double totalPrice(Instant snapshotAt) {
        return totalSpent(snapshotAt) * beerPrice;
    }
}