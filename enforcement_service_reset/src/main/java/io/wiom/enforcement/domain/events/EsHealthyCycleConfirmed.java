package io.wiom.enforcement.domain.events;

import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;

import java.time.Instant;
import java.util.UUID;

/**
 * ES_HEALTHY_CYCLE_CONFIRMED Event
 *
 * From ES Build Spec v1.1 - per-cycle health proof consumed by CS
 * Emitted when EVALUATION_CYCLE_CLOSED is processed successfully
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EsHealthyCycleConfirmed(
        /**
         * Evaluation cycle identifier that was processed
         */
        String cycleId,

        /**
         * Number of CSPs processed in this cycle
         */
        Integer cspsProcessed,

        /**
         * Cycle completion timestamp
         */
        Instant cycleCompletedAt,

        /**
         * Event timestamp
         */
        Instant confirmedAt,

        /**
         * Event correlation ID
         */
        UUID eventId
) {
    /**
     * Create event for successful cycle completion
     */
    public static EsHealthyCycleConfirmed create(String cycleId, Integer cspsProcessed) {
        return new EsHealthyCycleConfirmed(
                cycleId,
                cspsProcessed,
                Instant.now(),
                Instant.now(),
                UUID.randomUUID()
        );
    }
}