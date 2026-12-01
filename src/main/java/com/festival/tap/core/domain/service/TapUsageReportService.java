package com.festival.tap.core.domain.service;

import com.festival.tap.core.domain.exception.CorruptedEventStreamException;
import com.festival.tap.core.domain.model.PourSession;
import com.festival.tap.core.domain.model.Tap;
import com.festival.tap.core.domain.model.TapEvent;
import com.festival.tap.core.domain.model.TapUsageReport;
import com.festival.tap.core.ports.dto.TapUsageReportDto;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.exception.TapNotFoundException;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;
import com.festival.tap.core.ports.in.command.FetchUsageReportCommand;
import com.festival.tap.core.ports.out.PricingPort;
import com.festival.tap.core.ports.out.TapEventFetchingPort;
import com.festival.tap.core.ports.out.TapRegistryPort;
import com.festival.tap.core.ports.out.TimeProviderPort;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Application read-side service implementing {@link TapUsageReportFetchingUseCase}.
 *
 * <p>Replays a tap's event stream into {@link PourSession} intervals, validates that
 * {@code "open"} and {@code "close"} transitions alternate cleanly, preserves any
 * trailing open session with {@code closedAt = null}, and builds a {@link TapUsageReportDto}
 * evaluated against {@link TimeProviderPort#now()}.</p>
 */
public class TapUsageReportService implements TapUsageReportFetchingUseCase {

    private final TapRegistryPort tapRegistry;
    private final TapEventFetchingPort eventFetchingPort;
    private final PricingPort pricingPort;
    private final TimeProviderPort timeProvider;

    /**
     * Constructs a {@code TapUsageReportService} with its required outbound ports.
     *
     * @param tapRegistry       tap registry port (non-null)
     * @param eventFetchingPort event stream reader port (non-null)
     * @param pricingPort       beverage pricing SPI (non-null)
     * @param timeProvider      clock provider SPI (non-null)
     */
    public TapUsageReportService(
            TapRegistryPort tapRegistry,
            TapEventFetchingPort eventFetchingPort,
            PricingPort pricingPort,
            TimeProviderPort timeProvider
    ) {
        this.tapRegistry = Objects.requireNonNull(tapRegistry, "tapRegistry must not be null");
        this.eventFetchingPort = Objects.requireNonNull(eventFetchingPort, "eventFetchingPort must not be null");
        this.pricingPort = Objects.requireNonNull(pricingPort, "pricingPort must not be null");
        this.timeProvider = Objects.requireNonNull(timeProvider, "timeProvider must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TapUsageReportDto fetchReportFor(FetchUsageReportCommand command) {
        if (command == null) {
            throw new InvalidTapCommandException("FetchUsageReportCommand must not be null");
        }

        String tapId = command.tapId();
        Tap tap = tapRegistry.findById(tapId)
                .map(Tap::fromDto)
                .orElseThrow(() -> new TapNotFoundException("Tap not found: " + tapId));

        List<TapEvent> events = eventFetchingPort.streamForTap(tapId)
                .stream()
                .map(TapEvent::fromDto)
                .toList();

        List<PourSession> sessions = buildPourSessions(events, tap);
        Instant snapshotAt = timeProvider.now();

        TapUsageReport report = new TapUsageReport(
                UUID.randomUUID(),
                snapshotAt,
                tapId,
                sessions
        );

        return report.toDto();
    }

    private List<PourSession> buildPourSessions(List<TapEvent> events, Tap tap) {
        List<PourSession> sessions = new ArrayList<>();
        Instant openTime = null;

        for (TapEvent event : events) {
            String status = event.status().toLowerCase(Locale.ROOT);
            if ("open".equals(status)) {
                if (openTime != null) {
                    throw new CorruptedEventStreamException(
                            "Corrupted event stream for tap " + tap.id()
                                    + ": duplicate OPEN at " + event.occurredAt()
                                    + " (previous OPEN at " + openTime + ")"
                    );
                }
                openTime = event.occurredAt();
            } else if ("close".equals(status)) {
                if (openTime == null) {
                    throw new CorruptedEventStreamException(
                            "Corrupted event stream for tap " + tap.id()
                                    + ": CLOSE without OPEN at " + event.occurredAt()
                    );
                }
                sessions.add(createSession(tap, openTime, event.occurredAt()));
                openTime = null;
            } else {
                throw new CorruptedEventStreamException(
                        "Corrupted event stream for tap " + tap.id()
                                + ": unexpected status '" + event.status() + "' at seq " + event.sequenceNumber()
                );
            }
        }

        if (openTime != null) {
            sessions.add(createSession(tap, openTime, null));
        }

        return sessions;
    }

    private PourSession createSession(Tap tap, Instant openedAt, Instant closedAt) {
        double pricePerLiter = pricingPort.getPricePerLiter();
        return new PourSession(tap.id(), tap.flowVolume(), openedAt, closedAt, pricePerLiter);
    }
}
