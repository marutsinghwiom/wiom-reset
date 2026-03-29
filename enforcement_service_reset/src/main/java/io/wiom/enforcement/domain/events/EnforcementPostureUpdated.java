package io.wiom.enforcement.domain.events;

import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import io.wiom.enforcement.domain.model.DominantTrack;
import io.wiom.enforcement.domain.model.ResolvedPosture;

import java.time.Instant;
import java.util.UUID;

/**
 * ENFORCEMENT_POSTURE_UPDATED Event
 *
 * From ES Build Spec v1.1 §4 - the sole outward posture signal consumed by CS and DAS
 * Maps to ESR registration and routing registry
 *
 * Pattern 4: Serialization Convention - camelCase in Java records, snake_case in JSON wire format
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EnforcementPostureUpdated(
        /**
         * CSP identifier whose posture changed
         */
        UUID cspId,

        /**
         * New resolved posture after precedence resolution
         */
        ResolvedPosture postureState,

        /**
         * Which track is driving the posture (PERFORMANCE or INTEGRITY)
         */
        DominantTrack dominantTrack,

        /**
         * Machine-readable reason for the posture change
         */
        String reasonCode,

        /**
         * Event timestamp
         */
        Instant effectiveAt,

        /**
         * Event correlation ID
         */
        UUID eventId
) {
    /**
     * Create event for posture change
     */
    public static EnforcementPostureUpdated create(
            UUID cspId,
            ResolvedPosture postureState,
            DominantTrack dominantTrack,
            String reasonCode) {
        return new EnforcementPostureUpdated(
                cspId,
                postureState,
                dominantTrack,
                reasonCode,
                Instant.now(),
                UUID.randomUUID()
        );
    }
}