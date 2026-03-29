package io.wiom.enforcement.domain.events;

import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;

import java.time.Instant;
import java.util.UUID;

/**
 * RESET_CLEARED Event
 *
 * From ES Build Spec v1.1 - emitted on CI recovery completion
 * Triggered by CI_RECOVERY_CONFIRMED event
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ResetCleared(
        /**
         * CSP identifier whose CI intervention completed
         */
        UUID cspId,

        /**
         * Reference to the original CI intervention that was cleared
         */
        UUID interventionId,

        /**
         * Event timestamp
         */
        Instant clearedAt,

        /**
         * Event correlation ID
         */
        UUID eventId
) {
    /**
     * Create event for CI recovery completion
     */
    public static ResetCleared create(UUID cspId, UUID interventionId) {
        return new ResetCleared(
                cspId,
                interventionId,
                Instant.now(),
                UUID.randomUUID()
        );
    }
}