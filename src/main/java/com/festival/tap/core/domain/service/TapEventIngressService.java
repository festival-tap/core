package com.festival.tap.core.domain.service;

import com.festival.tap.core.domain.model.TapEvent;
import com.festival.tap.core.ports.dto.TapEventDto;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.exception.TapConflictException;
import com.festival.tap.core.ports.exception.TapNotFoundException;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.command.TapEventCommand;
import com.festival.tap.core.ports.out.TapEventFetchingPort;
import com.festival.tap.core.ports.out.TapEventPublishingPort;
import com.festival.tap.core.ports.out.TapRegistryPort;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Application write-side service implementing {@link TapEventIngressUseCase}.
 *
 * <p>Validates tap existence, derives current tap status from its event stream,
 * enforces state-transition rules, computes the next 1-based sequence number, and
 * appends the new {@link TapEvent} via {@link TapEventPublishingPort}.</p>
 */
public class TapEventIngressService implements TapEventIngressUseCase {

    private final TapRegistryPort tapRegistry;
    private final TapEventFetchingPort eventFetchingPort;
    private final TapEventPublishingPort eventPublishingPort;

    /**
     * Constructs a {@code TapEventIngressService} with its required outbound ports.
     *
     * @param tapRegistry         tap registry port (non-null)
     * @param eventFetchingPort   event stream reader port (non-null)
     * @param eventPublishingPort optimistic-concurrency event appender port (non-null)
     */
    public TapEventIngressService(
            TapRegistryPort tapRegistry,
            TapEventFetchingPort eventFetchingPort,
            TapEventPublishingPort eventPublishingPort
    ) {
        this.tapRegistry = Objects.requireNonNull(tapRegistry, "tapRegistry must not be null");
        this.eventFetchingPort = Objects.requireNonNull(eventFetchingPort, "eventFetchingPort must not be null");
        this.eventPublishingPort = Objects.requireNonNull(eventPublishingPort, "eventPublishingPort must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void registerTapState(TapEventCommand command) {
        if (command == null) {
            throw new InvalidTapCommandException("TapEventCommand must not be null");
        }

        String requestedStatus = normalizeStatus(command.status());

        if (!tapRegistry.exists(command.tapId())) {
            throw new TapNotFoundException("Tap not found: " + command.tapId());
        }

        List<TapEvent> events = eventFetchingPort.streamForTap(command.tapId())
                .stream()
                .map(TapEvent::fromDto)
                .toList();

        String currentStatus = deriveCurrentStatus(events);

        if ("open".equals(requestedStatus) && "open".equals(currentStatus)) {
            throw new TapConflictException(
                    "Tap " + command.tapId() + " is already open",
                    "TAP_ALREADY_OPEN"
            );
        }
        if ("close".equals(requestedStatus) && "close".equals(currentStatus)) {
            throw new TapConflictException(
                    "Tap " + command.tapId() + " is already closed",
                    "TAP_ALREADY_CLOSED"
            );
        }

        long currentSeq = eventFetchingPort.getCurrentSequenceNumber(command.tapId());
        long nextSeq = currentSeq + 1;

        TapEvent event = new TapEvent(
                nextSeq,
                UUID.randomUUID(),
                command.tapId(),
                requestedStatus,
                command.occurredAt()
        );

        TapEventDto dto = event.toDto();
        eventPublishingPort.append(dto, nextSeq);
    }

    private String normalizeStatus(String rawStatus) {
        String normalized = rawStatus.trim().toLowerCase(Locale.ROOT);
        if (!"open".equals(normalized) && !"close".equals(normalized)) {
            throw new InvalidTapCommandException("Unsupported tap status: " + rawStatus);
        }
        return normalized;
    }

    private String deriveCurrentStatus(List<TapEvent> events) {
        if (events.isEmpty()) {
            return "close";
        }
        return events.getLast().status().toLowerCase(Locale.ROOT);
    }
}
