package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.TapUsageReportDto;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * <h2>Tap Usage Report</h2>
 *
 * <p>Immutable analytical report for a tap as of {@code snapshotAt}.</p>
 *
 * <p><b>Invariant:</b> {@code pourSessionList} contains at most one open session,
 * and if present it must be the last element.</p>
 *
 * <h2>Methods &amp; Analytical Aggregations</h2>
 * <ul>
 *   <li>{@link #toDto()} &mdash; Exports this report to a boundary DTO, passing the {@code snapshotAt} time to evaluate open sessions.</li>
 *   <li>{@link #amount()} &mdash; Computes the total aggregated monetary billing amount across all sessions.</li>
 *   <li>{@link #isTapActive()} &mdash; Indicates whether the tap currently has an active (open) pour session.</li>
 * </ul>
 *
 * @param reportId        unique report identifier (non-null)
 * @param snapshotAt      snapshot timestamp used to evaluate open sessions (non-null)
 * @param tapId           tap identifier (non-null, non-blank)
 * @param pourSessionList ordered list of pour sessions (non-null)
 */
public record TapUsageReport(
        UUID reportId,
        Instant snapshotAt,
        String tapId,
        List<PourSession> pourSessionList
) {

    /**
     * Canonical constructor guard to enforce report invariants and defensively copy {@code pourSessionList}.
     *
     * @throws IllegalArgumentException if invariants are violated (e.g., blank tapId, multiple open sessions, or open session is not last).
     * @throws NullPointerException if required fields are null.
     */
    public TapUsageReport {
        Objects.requireNonNull(reportId, "Report ID cannot be null.");
        Objects.requireNonNull(snapshotAt, "Snapshot timestamp cannot be null.");
        if (tapId == null || tapId.isBlank()) {
            throw new IllegalArgumentException("Tap ID cannot be null or empty inside a usage report.");
        }
        Objects.requireNonNull(pourSessionList, "Pour session list cannot be null.");

        boolean openFound = false;
        for (int i = 0; i < pourSessionList.size(); i++) {
            PourSession session = pourSessionList.get(i);
            Objects.requireNonNull(session, "PourSession entries cannot be null.");
            if (session.isOpen()) {
                if (openFound) {
                    throw new IllegalArgumentException("Multiple open sessions found in report.");
                }
                if (i != pourSessionList.size() - 1) {
                    throw new IllegalArgumentException("Open session must be the last element in the list.");
                }
                openFound = true;
            }
        }

        pourSessionList = List.copyOf(pourSessionList);
    }

    /**
     * Converts this report into a boundary {@link TapUsageReportDto}.
     * Maps each internal {@link PourSession} into its boundary DTO equivalent,
     * passing the report's snapshot time to calculate open session metrics.
     *
     * @return immutable {@link TapUsageReportDto}
     */
    public TapUsageReportDto toDto() {
        return new TapUsageReportDto(
                reportId,
                snapshotAt,
                tapId,
                pourSessionList.stream().map(session -> session.toDto(snapshotAt)).toList()
        );
    }

    /**
     * Computes the total aggregated monetary billing amount across all sessions,
     * using {@code snapshotAt} for any open session.
     * <p>Per US-09, this aggregates the {@code totalPrice} (monetary cost).</p>
     *
     * @return total amount spent
     */
    public double amount() {
        return pourSessionList.stream()
                .mapToDouble(session -> session.totalPrice(snapshotAt))
                .sum();
    }

    /**
     * Indicates whether the tap currently has an active (open) pour session.
     *
     * @return {@code true} if an open session is present
     */
    public boolean isTapActive() {
        return pourSessionList.stream().anyMatch(PourSession::isOpen);
    }
}