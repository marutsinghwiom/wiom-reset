package io.wiom.enforcement.domain.events;

import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import io.wiom.enforcement.domain.model.PerformanceState;

import java.time.Instant;
import java.util.UUID;

/**
 * CAPABILITY_RESET_TRIGGERED Event
 *
 * From ES Build Spec v1.1 - emitted to CIS for intervention lifecycle
 * Triggered when CSP transitions to NON_COMPLIANT and CI intervention not already active
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CapabilityResetTriggered(
        /**
         * CSP identifier requiring intervention
         */
        UUID cspId,

        /**
         * Source state that triggered the CI request
         */
        String triggerSourceState,

        /**
         * Reason for triggering intervention
         */
        String triggerReason,

        /**
         * Event timestamp
         */
        Instant triggeredAt,

        /**
         * Event correlation ID
         */
        UUID eventId
) {
    /**
     * Create event for CI trigger on NON_COMPLIANT
     */
    public static CapabilityResetTriggered create(
            UUID cspId,
            String triggerReason) {
        return new CapabilityResetTriggered(
                cspId,
                "NON_COMPLIANT", // v1.1 only triggers on NON_COMPLIANT, not AT_RISK_PERSISTENT
                triggerReason,
                Instant.now(),
                UUID.randomUUID()
        );
    }
}