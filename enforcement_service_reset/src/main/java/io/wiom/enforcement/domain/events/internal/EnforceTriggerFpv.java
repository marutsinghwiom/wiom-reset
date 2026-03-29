package io.wiom.enforcement.domain.events.internal;

import io.wiom.enforcement.domain.model.FpvType;
import io.wiom.enforcement.domain.model.FpvSeverity;

import java.time.Instant;
import java.util.UUID;

/**
 * ENFORCE_TRIGGER_FPV Event
 *
 * INTERNAL ONLY - not dispatched externally
 * From ES Build Spec v1.1 §2C - Internal record of FPV_CLEAR -> FPV_FLAGGED transition
 */
public record EnforceTriggerFpv(
        UUID cspId,
        FpvType fpvType,
        FpvSeverity fpvSeverity,
        String evidenceSource,
        UUID fpvEventId,
        Instant triggeredAt,
        UUID eventId
) {
    public static EnforceTriggerFpv create(
            UUID cspId,
            FpvType fpvType,
            FpvSeverity fpvSeverity,
            String evidenceSource,
            UUID fpvEventId) {
        return new EnforceTriggerFpv(
                cspId,
                fpvType,
                fpvSeverity,
                evidenceSource,
                fpvEventId,
                Instant.now(),
                UUID.randomUUID()
        );
    }
}