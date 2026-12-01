package com.festival.tap.core.domain.model;

import com.festival.tap.core.ports.dto.TapDto;

/**
 * <h2>Tap – Immutable Dispenser Aggregate / Entity</h2>
 *
 * <p>Represents the immutable configuration of a physical beer tap dispenser:
 * a non-blank identifier and a positive finite flow rate in litres per second.</p>
 *
 * <p>Operational state ({@code open} / {@code close}) is derived from
 * {@link TapEvent} streams rather than stored on {@code Tap}.</p>
 *
 * @param id         unique identifier of the tap dispenser (non-null, non-blank)
 * @param flowVolume fixed flow rate in litres per second (must be finite and &gt; 0)
 */
public record Tap(String id, double flowVolume) {

    /**
     * Enforces structural and domain invariants for a tap.
     *
     * @throws IllegalArgumentException if {@code id} is null/blank or {@code flowVolume} is invalid
     */
    public Tap {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Tap id must not be null or blank");
        }
        if (!Double.isFinite(flowVolume) || flowVolume <= 0.0) {
            throw new IllegalArgumentException("Flow volume must be a positive finite number");
        }
    }

    /**
     * Rehydrates a {@code Tap} domain model from a boundary {@link TapDto}.
     *
     * @param dto boundary tap DTO (non-null)
     * @return domain {@link Tap} instance
     */
    public static Tap fromDto(TapDto dto) {
        if (dto == null) {
            throw new IllegalArgumentException("TapDto must not be null");
        }
        return new Tap(dto.id(), dto.flowVolume());
    }

    /**
     * Converts this domain model into a boundary {@link TapDto}.
     *
     * @return immutable {@link TapDto}
     */
    public TapDto toDto() {
        return new TapDto(id, flowVolume);
    }

    /**
     * Returns a compact representation for diagnostics.
     *
     * @return truncated ID and flow volume
     */
    @Override
    public String toString() {
        return String.format("Tap{id=%s, flowVolume=%s}",
                id.substring(0, Math.min(8, id.length())), flowVolume);
    }
}
