package com.festival.tap.core.domain.exception;

import com.festival.tap.core.ports.exception.FestivalException;
import com.festival.tap.core.ports.exception.PortErrorCategory;

/**
 * Domain integrity exception thrown when replaying a tap's event stream encounters
 * an invalid operational state sequence (such as consecutive {@code "open"} events
 * or a {@code "close"} event without an active {@code "open"} session).
 *
 * <p>Extends {@link FestivalException} with {@link PortErrorCategory#INTERNAL_ERROR}
 * and error code {@value #ERROR_CODE} so boundary adapters can map stream
 * corruption consistently without importing internal core types.</p>
 */
public class CorruptedEventStreamException extends FestivalException {

    /** Error code identifier for corrupted event streams. */
    public static final String ERROR_CODE = "CORRUPTED_EVENT_STREAM";

    /**
     * Creates a stream-corruption exception with a descriptive message.
     *
     * @param message explanation of the malformed event sequence
     */
    public CorruptedEventStreamException(String message) {
        super(message, PortErrorCategory.INTERNAL_ERROR, ERROR_CODE);
    }

    /**
     * Creates a stream-corruption exception with a descriptive message and root cause.
     *
     * @param message explanation of the malformed event sequence
     * @param cause   underlying cause, if any
     */
    public CorruptedEventStreamException(String message, Throwable cause) {
        super(message, PortErrorCategory.INTERNAL_ERROR, ERROR_CODE, cause);
    }
}
