package com.festival.tap.core.domain.service;

import com.festival.tap.core.domain.model.Tap;
import com.festival.tap.core.ports.dto.TapDto;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.command.CreateTapCommand;
import com.festival.tap.core.ports.out.TapRegistryPort;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service implementing {@link TapCreationUseCase} and {@link TapListUseCase}.
 *
 * <p>Orchestrates tap registration and listing through {@link TapRegistryPort} while
 * translating between boundary DTOs/commands and immutable {@link Tap} domain models.</p>
 */
public class TapService implements TapCreationUseCase, TapListUseCase {

    private final TapRegistryPort tapRegistry;

    /**
     * Constructs a {@code TapService} backed by the given registry port.
     *
     * @param tapRegistry outbound tap registry port (non-null)
     */
    public TapService(TapRegistryPort tapRegistry) {
        this.tapRegistry = Objects.requireNonNull(tapRegistry, "tapRegistry must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TapDto create(CreateTapCommand command) {
        if (command == null) {
            throw new InvalidTapCommandException("CreateTapCommand must not be null");
        }
        String id = UUID.randomUUID().toString();
        Tap tap = new Tap(id, command.flowVolume());
        TapDto dto = tap.toDto();
        tapRegistry.save(dto);
        return dto;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<TapDto> findAll() {
        return List.copyOf(tapRegistry.findAll());
    }
}
