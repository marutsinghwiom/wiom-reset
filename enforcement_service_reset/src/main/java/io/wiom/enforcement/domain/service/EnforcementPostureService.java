package io.wiom.enforcement.domain.service;

import io.wiom.enforcement.domain.events.*;
import io.wiom.enforcement.domain.events.internal.*;
import io.wiom.enforcement.domain.model.*;
import io.wiom.enforcement.domain.repository.EnforcementPostureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Enforcement Posture Domain Service
 *
 * Implements ES Build Spec v1.1 state machine logic
 * Handles both Performance Track and Integrity Track transitions
 * Emits events via Spring ApplicationEventPublisher (namastack-outbox pattern)
 */
@Service
@Transactional
public class EnforcementPostureService {

    private static final Logger logger = LoggerFactory.getLogger(EnforcementPostureService.class);

    private final EnforcementPostureRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    public EnforcementPostureService(
            EnforcementPostureRepository repository,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * PT-1: CLEAR -> PATTERN_WATCH on QUAL_STATE_AT_RISK
     * From ES Build Spec v1.1 §3.2 Performance Track Transitions
     */
    public void handleQualityAtRisk(UUID cspId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        // Guard condition: performance_state = CLEAR; recovery_hold = false
        if (posture.getPerformanceState() != PerformanceState.CLEAR) {
            logger.warn("LOG_UNEXPECTED_PERF_STATE: CSP {} not in CLEAR state for AT_RISK transition: {}",
                    cspId, posture.getPerformanceState());
            return;
        }

        if (posture.getRecoveryHold()) {
            logger.info("LOG_RECOVERY_HOLD_ACTIVE: CSP {} AT_RISK transition blocked by recovery hold", cspId);
            return;
        }

        // Execute transition
        posture.saveCurrentStateAsPrevious();
        posture.setPerformanceState(PerformanceState.PATTERN_WATCH);
        posture.setReasonCode("QUAL_AT_RISK_PATTERN_WATCH");

        repository.save(posture);

        // Posture doesn't change on PATTERN_WATCH entry - no ENFORCEMENT_POSTURE_UPDATED emitted
        logger.info("CSP {} transitioned to PATTERN_WATCH (PT-1)", cspId);
    }

    /**
     * PT-2: PATTERN_WATCH -> RESTRICTED on QUAL_STATE_NON_COMPLIANT (E02 threshold)
     * PT-4: RESTRICTED -> PRE_EXIT on QUAL_STATE_NON_COMPLIANT (E03 threshold + CI gate)
     */
    public void handleQualityNonCompliant(UUID cspId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        if (posture.getRecoveryHold()) {
            logger.info("LOG_RECOVERY_HOLD_ACTIVE: CSP {} NON_COMPLIANT transition blocked by recovery hold", cspId);
            return;
        }

        posture.saveCurrentStateAsPrevious();

        // Increment counter
        int newCount = posture.getConsecutiveNonCompliantWindows() + 1;
        posture.setConsecutiveNonCompliantWindows(newCount);

        PerformanceState currentState = posture.getPerformanceState();

        if (currentState == PerformanceState.PATTERN_WATCH) {
            // PT-2: Check E02 threshold (P06 parameter - would be injected)
            int p06Threshold = 3; // TODO: inject from parameter service

            if (newCount >= p06Threshold) {
                // Transition to RESTRICTED
                posture.setPerformanceState(PerformanceState.RESTRICTED);
                posture.setRestrictedEntryWindow(newCount);
                posture.setReasonCode("NON_COMPLIANT_E02_THRESHOLD");

                // Check if CI trigger needed
                if (!posture.getCiInterventionActive()) {
                    posture.setCiInterventionActive(true);

                    // Emit CAPABILITY_RESET_TRIGGERED
                    CapabilityResetTriggered ciEvent = CapabilityResetTriggered.create(
                            cspId, "E02_THRESHOLD_REACHED");
                    eventPublisher.publishEvent(ciEvent);
                    logger.info("Emitted CAPABILITY_RESET_TRIGGERED for CSP {}", cspId);
                } else {
                    logger.info("LOG_CI_ALREADY_ACTIVE: CSP {} CI intervention already active", cspId);
                }

                // Emit internal audit event
                EnforceTriggerRestriction internalEvent = EnforceTriggerRestriction.create(
                        cspId, "E02_THRESHOLD", newCount);
                eventPublisher.publishEvent(internalEvent);

                logger.info("CSP {} transitioned to RESTRICTED (PT-2), count: {}", cspId, newCount);
            } else {
                logger.info("CSP {} NON_COMPLIANT count incremented to {}, threshold not reached", cspId, newCount);
            }
        } else if (currentState == PerformanceState.RESTRICTED) {
            // PT-4: Check for PRE_EXIT transition
            int p07AdditionalWindows = 2; // TODO: inject from parameter service
            int restrictedEntryWindow = posture.getRestrictedEntryWindow() != null ?
                    posture.getRestrictedEntryWindow() : 0;

            if (posture.getCiExitRecommended() && newCount >= (restrictedEntryWindow + p07AdditionalWindows)) {
                // Transition to PRE_EXIT
                posture.setPerformanceState(PerformanceState.PRE_EXIT);
                posture.setReasonCode("NON_COMPLIANT_E03_THRESHOLD_CI_GATE");

                logger.info("CSP {} transitioned to PRE_EXIT (PT-4), count: {}", cspId, newCount);
            } else {
                if (!posture.getCiExitRecommended()) {
                    logger.info("LOG_CI_GATE_BLOCKED: CSP {} PRE_EXIT transition blocked - CI exit not recommended", cspId);
                } else {
                    logger.info("CSP {} NON_COMPLIANT count incremented to {}, PRE_EXIT threshold not reached",
                            cspId, newCount);
                }
            }
        }

        repository.save(posture);

        // Resolve posture and emit if changed
        var resolution = posture.resolvePosture();
        if (resolution.postureChanged()) {
            EmitPostureUpdate(posture, resolution);
        }
    }

    /**
     * PT-3/PT-5/PT-6: Auto-clear transitions on QUAL_STATE_COMPLIANT
     */
    public void handleQualityCompliant(UUID cspId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        PerformanceState currentState = posture.getPerformanceState();

        if (currentState == PerformanceState.PATTERN_WATCH ||
            currentState == PerformanceState.RESTRICTED ||
            currentState == PerformanceState.PRE_EXIT) {

            posture.saveCurrentStateAsPrevious();

            // Reset to CLEAR
            posture.setPerformanceState(PerformanceState.CLEAR);
            posture.setConsecutiveNonCompliantWindows(0); // Counter reset per spec
            posture.setRestrictedEntryWindow(null);
            posture.setReasonCode("COMPLIANT_AUTO_CLEAR");

            // Clear CI flags per spec
            posture.setCiExitRecommended(false);

            repository.save(posture);

            // Resolve posture and emit if changed
            var resolution = posture.resolvePosture();
            if (resolution.postureChanged()) {
                EmitPostureUpdate(posture, resolution);
            }

            logger.info("CSP {} auto-cleared to CLEAR (PT-3/5/6)", cspId);
        } else {
            logger.warn("LOG_UNEXPECTED_PERF_STATE: CSP {} not in clearable state: {}",
                    cspId, currentState);
        }
    }

    /**
     * PT-7: Recovery hold on QUAL_STATE_RECOVERY
     */
    public void handleQualityRecovery(UUID cspId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        posture.setRecoveryHold(true);
        // Counter frozen, no escalation, no rollback per spec
        // PRE_EXIT persists through RECOVERY

        repository.save(posture);

        logger.info("CSP {} entered recovery hold (PT-7)", cspId);
    }

    /**
     * Handle CI_RECOVERY_CONFIRMED - clears CI flags and emits RESET_CLEARED
     */
    public void handleCiRecoveryConfirmed(UUID cspId, UUID interventionId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        // Clear CI flags
        posture.setCiExitRecommended(false);
        posture.setCiInterventionActive(false);

        repository.save(posture);

        // Emit RESET_CLEARED
        ResetCleared event = ResetCleared.create(cspId, interventionId);
        eventPublisher.publishEvent(event);

        logger.info("CSP {} CI recovery confirmed, emitted RESET_CLEARED", cspId);
    }

    /**
     * Handle CI_EXIT_RECOMMENDED - sets advisory flag for PRE_EXIT eligibility
     */
    public void handleCiExitRecommended(UUID cspId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        posture.setCiExitRecommended(true);
        repository.save(posture);

        logger.info("CSP {} CI exit recommended flag set", cspId);
        // No posture change - flag only per spec
    }

    /**
     * Handle EVALUATION_CYCLE_CLOSED - emit ES_HEALTHY_CYCLE_CONFIRMED
     */
    public void handleEvaluationCycleClosed(String cycleId) {
        // For idempotency, could check if this cycle was already processed
        long cspCount = repository.count();

        EsHealthyCycleConfirmed event = EsHealthyCycleConfirmed.create(cycleId, (int) cspCount);
        eventPublisher.publishEvent(event);

        logger.info("Evaluation cycle {} completed, emitted ES_HEALTHY_CYCLE_CONFIRMED", cycleId);
    }

    /**
     * IT-1: FPV_CLEAR -> FPV_FLAGGED on FPV event detection per EVS
     */
    public void handleFpvEventDetected(UUID cspId, FpvType fpvType, FpvSeverity fpvSeverity,
                                       String evidenceSource, UUID fpvEventId) {
        EnforcementPosture posture = getOrCreatePosture(cspId);

        if (posture.getIntegrityState() != IntegrityState.FPV_CLEAR) {
            logger.warn("FPV event for CSP {} ignored - not in FPV_CLEAR state: {}",
                    cspId, posture.getIntegrityState());
            return;
        }

        posture.saveCurrentStateAsPrevious();
        posture.setIntegrityState(IntegrityState.FPV_FLAGGED);
        posture.setFpvType(fpvType);
        posture.setFpvSeverity(fpvSeverity);
        posture.setFpvEventId(fpvEventId);
        posture.setFpvFlaggedAt(Instant.now());
        posture.setReasonCode("FPV_FLAGGED_" + fpvType.name());

        repository.save(posture);

        // Emit internal event
        EnforceTriggerFpv internalEvent = EnforceTriggerFpv.create(
                cspId, fpvType, fpvSeverity, evidenceSource, fpvEventId);
        eventPublisher.publishEvent(internalEvent);

        // Resolve posture and emit if changed (FPV_FLAGGED -> RESTRICTED per spec)
        var resolution = posture.resolvePosture();
        if (resolution.postureChanged()) {
            EmitPostureUpdate(posture, resolution);
        }

        logger.info("CSP {} flagged for FPV investigation (IT-1): {} {}", cspId, fpvType, fpvSeverity);
    }

    /**
     * Get existing posture or create new one with defaults
     */
    private EnforcementPosture getOrCreatePosture(UUID cspId) {
        return repository.findById(cspId)
                .orElseGet(() -> {
                    EnforcementPosture newPosture = new EnforcementPosture(cspId);
                    return repository.save(newPosture);
                });
    }

    /**
     * Emit ENFORCEMENT_POSTURE_UPDATED if posture changed
     * Per INV-ENF-10: single posture_state after precedence resolution
     */
    private void EmitPostureUpdate(EnforcementPosture posture,
                                   EnforcementPosture.PostureResolution resolution) {
        EnforcementPostureUpdated event = EnforcementPostureUpdated.create(
                posture.getCspId(),
                resolution.resolvedPosture(),
                resolution.dominantTrack(),
                posture.getReasonCode()
        );

        eventPublisher.publishEvent(event);

        logger.info("Emitted ENFORCEMENT_POSTURE_UPDATED for CSP {}: {} ({})",
                posture.getCspId(),
                resolution.resolvedPosture(),
                resolution.dominantTrack());
    }
}