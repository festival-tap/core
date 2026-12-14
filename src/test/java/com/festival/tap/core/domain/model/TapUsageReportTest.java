package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.TapUsageReportDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link TapUsageReport}, covering active/closed session ordering
 * invariants, defensive list copying, total monetary price aggregation, and DTO export.
 *
 * <h2>Tested Methods on {@link TapUsageReport}</h2>
 * <ul>
 *   <li>{@link TapUsageReport#TapUsageReport(UUID, Instant, String, List)} &mdash; creates an immutable usage report snapshot for a tap</li>
 *   <li>{@link TapUsageReport#toDto()} &mdash; exports the report to a boundary {@link TapUsageReportDto}</li>
 *   <li>{@link TapUsageReport#amount()} &mdash; total aggregated monetary price across all sessions in the report</li>
 *   <li>{@link TapUsageReport#isTapActive()} &mdash; whether the tap has an open pour session in the report</li>
 *   <li>{@link TapUsageReport#reportId()} &mdash; unique identifier of the usage report</li>
 *   <li>{@link TapUsageReport#snapshotAt()} &mdash; reference point-in-time used to evaluate open sessions</li>
 *   <li>{@link TapUsageReport#tapId()} &mdash; identifier of the reported tap dispenser</li>
 *   <li>{@link TapUsageReport#pourSessionList()} &mdash; ordered collection of pour sessions for the tap</li>
 * </ul>
 */
class TapUsageReportTest {

    @Test
    void enforcesNonNullFieldsAndTrailingOpenSessionInvariant() {
        UUID reportId = UUID.randomUUID();
        Instant t0 = Instant.parse("2026-12-01T00:00:00Z");
        Instant t1 = Instant.parse("2026-12-01T00:00:10Z");
        Instant t2 = Instant.parse("2026-12-01T00:00:20Z");
        Instant snapshot = Instant.parse("2026-12-01T00:00:30Z");

        PourSession closed = new PourSession("tap-1", 0.5, t0, t1, 10.0);
        PourSession open = new PourSession("tap-1", 0.5, t2, null, 10.0);

        assertThrows(NullPointerException.class, () -> new TapUsageReport(null, snapshot, "tap-1", List.of()));
        assertThrows(NullPointerException.class, () -> new TapUsageReport(reportId, null, "tap-1", List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TapUsageReport(reportId, snapshot, null, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TapUsageReport(reportId, snapshot, "  ", List.of()));
        assertThrows(NullPointerException.class, () -> new TapUsageReport(reportId, snapshot, "tap-1", null));
        assertThrows(NullPointerException.class, () -> new TapUsageReport(reportId, snapshot, "tap-1", singleNullList()));

        // Invariant: an open session cannot precede a closed session
        assertThrows(IllegalArgumentException.class, () -> new TapUsageReport(reportId, snapshot, "tap-1", List.of(open, closed)));

        // Invariant: there cannot be multiple open sessions
        assertThrows(IllegalArgumentException.class, () -> new TapUsageReport(reportId, snapshot, "tap-1", List.of(open, open)));
    }

    @Test
    void copiesListDefensivelyAggregatesAmountAndMapsToDto() {
        UUID reportId = UUID.randomUUID();
        Instant t0 = Instant.parse("2026-12-01T00:00:00Z");
        Instant t1 = Instant.parse("2026-12-01T00:00:10Z");
        Instant t2 = Instant.parse("2026-12-01T00:00:20Z");
        Instant snapshot = Instant.parse("2026-12-01T00:00:30Z");

        // Closed session: 10s * 0.5 L/s = 5.0L volume. Price = 5.0 * 10.0 = 50.0
        PourSession closed = new PourSession("tap-1", 0.5, t0, t1, 10.0);

        // Open session (evaluated at snapshot): 10s * 0.5 L/s = 5.0L volume. Price = 5.0 * 10.0 = 50.0
        PourSession open = new PourSession("tap-1", 0.5, t2, null, 10.0);

        List<PourSession> mutableSessions = new ArrayList<>(List.of(closed, open));
        TapUsageReport report = new TapUsageReport(reportId, snapshot, "tap-1", mutableSessions);

        // Mutate original list to ensure defensive copy
        mutableSessions.clear();

        assertEquals(reportId, report.reportId());
        assertEquals(snapshot, report.snapshotAt());
        assertEquals("tap-1", report.tapId());
        assertEquals(2, report.pourSessionList().size());
        assertTrue(report.isTapActive());

        // Total price = 50.0 (closed) + 50.0 (open) = 100.0
        assertEquals(100.0, report.amount(), 1e-9);

        assertThrows(UnsupportedOperationException.class, () -> report.pourSessionList().add(closed));

        TapUsageReportDto dto = report.toDto();
        assertEquals(reportId, dto.reportId());
        assertEquals(snapshot, dto.snapshotAt());
        assertEquals("tap-1", dto.tapId());
        assertEquals(2, dto.pourSessionList().size());
        assertNull(dto.pourSessionList().get(1).closedAt());
    }

    private static List<PourSession> singleNullList() {
        List<PourSession> list = new ArrayList<>();
        list.add(null);
        return list;
    }
}