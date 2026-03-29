package io.wiom.enforcement.domain.events.internal;

import java.time.Instant;
import java.util.UUID;

/**
 * ENFORCE_TRIGGER_RESTRICTION Event
 *
 * INTERNAL ONLY - not dispatched externally
 * From ES Build Spec v1.1 §2C - Internal record of PATTERN_WATCH -> RESTRICTED transition
 */
public record EnforceTriggerRestriction(
        UUID cspId,
        String transitionReason,
        Integer consecutiveNonCompliantWindows,
        Instant triggeredAt,
        UUID eventId
) {
    public static EnforceTriggerRestriction create(
            UUID cspId,
            String transitionReason,
            Integer consecutiveNonCompliantWindows) {
        return new EnforceTriggerRestriction(
                cspId,
                transitionReason,
                consecutiveNonCompliantWindows,
                Instant.now(),
                UUID.randomUUID()
        );
    }
}