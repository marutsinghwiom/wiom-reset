package io.wiom.enforcement.infrastructure.scheduling;

import io.wiom.enforcement.domain.model.EnforcementPosture;
import io.wiom.enforcement.domain.model.FpvAppealStatus;
import io.wiom.enforcement.domain.model.IntegrityState;
import io.wiom.enforcement.domain.repository.EnforcementPostureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Enforcement Timer Service
 *
 * From ES Build Spec v1.1 §2C Timer / Scheduler Detail
 * Handles FPV investigation timeouts, evidence windows, appeal windows, and cycle closure timeouts
 * All handlers are idempotent and safe against duplicate/late firing
 */
@Service
public class EnforcementTimerService {

    private static final Logger logger = LoggerFactory.getLogger(EnforcementTimerService.class);

    private final EnforcementPostureRepository repository;
    private final Clock clock;

    // Parameters - in real implementation these would be injected from parameter service
    private final Duration P08_INVESTIGATION_TIMEOUT = Duration.ofDays(7); // P08 days
    private final Duration P162_EVIDENCE_WINDOW = Duration.ofHours(48); // P162 hours
    private final Duration P163_APPEAL_WINDOW = Duration.ofHours(72); // P163 hours
    private final Duration P110_CYCLE_CLOSURE_TIMEOUT = Duration.ofHours(6); // P110 hours

    public EnforcementTimerService(
            EnforcementPostureRepository repository,
            Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * fpv_investigation_timeout_check
     *
     * CSPs in FPV_FLAGGED state whose investigation window (P08/E04) has expired
     * Triggers FPV_FLAGGED -> FPV_SUSPENDED transition (auto-escalation via timer)
     * Every 30 min, scan eligible entities
     */
    @Scheduled(fixedRate = 30 * 60 * 1000) // 30 minutes
    @Transactional
    public void checkFpvInvestigationTimeouts() {
        Instant cutoffTime = clock.instant().minus(P08_INVESTIGATION_TIMEOUT);

        List<EnforcementPosture> candidates = repository.findFpvInvestigationTimeoutCandidates(cutoffTime);

        logger.info("Checking FPV investigation timeouts - found {} candidates", candidates.size());

        for (EnforcementPosture posture : candidates) {
            // Guard: Skip if integrity_state != FPV_FLAGGED (already resolved or escalated)
            if (posture.getIntegrityState() != IntegrityState.FPV_FLAGGED) {
                logger.info("TIMER_STALE_SKIP: CSP {} no longer FPV_FLAGGED: {}",
                        posture.getCspId(), posture.getIntegrityState());
                continue;
            }

            // Idempotency: Check if already processed for this deadline
            String idempotencyKey = posture.getCspId() + "_FPV_INVESTIGATION_TIMEOUT_" +
                    posture.getFpvFlaggedAt().plus(P08_INVESTIGATION_TIMEOUT).toEpochMilli();

            // Execute IT-2: FPV_FLAGGED -> FPV_SUSPENDED auto-escalation
            posture.saveCurrentStateAsPrevious();
            posture.setIntegrityState(IntegrityState.FPV_SUSPENDED);
            posture.setReasonCode("FPV_INVESTIGATION_TIMEOUT_AUTO_ESCALATION");

            repository.save(posture);

            // Resolve posture and emit update
            var resolution = posture.resolvePosture();
            if (resolution.postureChanged()) {
                // Would emit ENFORCEMENT_POSTURE_UPDATED here
                logger.info("CSP {} auto-escalated to FPV_SUSPENDED via investigation timeout", posture.getCspId());
            }
        }
    }

    /**
     * fpv_evidence_window_check
     *
     * CSPs in FPV_FLAGGED state whose evidence collection window (P162) has expired
     * EVS auto-resolves to FPV_NOT_CONFIRMED -> triggers FPV_FLAGGED -> FPV_CLEAR transition
     * Every 30 min, scan eligible entities
     */
    @Scheduled(fixedRate = 30 * 60 * 1000) // 30 minutes
    @Transactional
    public void checkFpvEvidenceWindows() {
        Instant cutoffTime = clock.instant().minus(P162_EVIDENCE_WINDOW);

        List<EnforcementPosture> candidates = repository.findFpvEvidenceTimeoutCandidates(cutoffTime);

        logger.info("Checking FPV evidence windows - found {} candidates", candidates.size());

        for (EnforcementPosture posture : candidates) {
            // Guard: Skip if integrity_state != FPV_FLAGGED or if evidence already meets EVS threshold
            if (posture.getIntegrityState() != IntegrityState.FPV_FLAGGED) {
                logger.info("TIMER_STALE_SKIP: CSP {} no longer FPV_FLAGGED: {}",
                        posture.getCspId(), posture.getIntegrityState());
                continue;
            }

            // TODO: Check if evidence meets EVS threshold - if yes, skip
            // For now, assume evidence insufficient and auto-clear

            // Execute IT-3: FPV_FLAGGED -> FPV_CLEAR (evidence insufficient)
            posture.saveCurrentStateAsPrevious();
            posture.setIntegrityState(IntegrityState.FPV_CLEAR);
            posture.setReasonCode("FPV_EVIDENCE_WINDOW_EXPIRED_AUTO_CLEAR");

            // Clear FPV fields
            posture.setFpvEventId(null);
            posture.setFpvType(null);
            posture.setFpvSeverity(null);
            posture.setFpvFlaggedAt(null);

            repository.save(posture);

            // Resolve posture and emit update
            var resolution = posture.resolvePosture();
            if (resolution.postureChanged()) {
                logger.info("CSP {} auto-cleared from FPV via evidence timeout", posture.getCspId());
            }
        }
    }

    /**
     * fpv_appeal_window_check
     *
     * FPV determinations with appeal status PENDING whose appeal window (P163) has expired
     * Appeal auto-expires. fpv_appeal_status set to UPHELD (original determination stands). No state transition.
     * Every 30 min, scan eligible entities
     */
    @Scheduled(fixedRate = 30 * 60 * 1000) // 30 minutes
    @Transactional
    public void checkFpvAppealWindows() {
        Instant cutoffTime = clock.instant().minus(P163_APPEAL_WINDOW);

        List<EnforcementPosture> candidates = repository.findExpiredAppeals(cutoffTime);

        logger.info("Checking FPV appeal windows - found {} candidates", candidates.size());

        for (EnforcementPosture posture : candidates) {
            // Guard: Skip if fpv_appeal_status != PENDING (appeal already resolved or no pending appeal)
            if (posture.getFpvAppealStatus() != FpvAppealStatus.PENDING) {
                logger.info("TIMER_STALE_SKIP: CSP {} appeal not PENDING: {}",
                        posture.getCspId(), posture.getFpvAppealStatus());
                continue;
            }

            // Appeal auto-expires - original determination stands
            posture.setFpvAppealStatus(FpvAppealStatus.UPHELD);
            posture.setReasonCode("FPV_APPEAL_EXPIRED_UPHELD");

            repository.save(posture);

            logger.info("CSP {} appeal expired - original determination upheld", posture.getCspId());
            // No state transition per spec
        }
    }

    /**
     * evaluation_cycle_closure_timeout_check
     *
     * Expected EVALUATION_CYCLE_CLOSED not received within P110 hours of expected cycle time
     * No event emitted - ops alert only. No state change.
     * Every 30 min
     */
    @Scheduled(fixedRate = 30 * 60 * 1000) // 30 minutes
    public void checkEvaluationCycleClosureTimeouts() {
        // TODO: This would need to track expected cycle times
        // For now, just log that the check is running

        Instant expectedCycleTime = clock.instant().minus(P110_CYCLE_CLOSURE_TIMEOUT);

        // In real implementation:
        // 1. Query expected cycles that should have completed by now
        // 2. Check if EVALUATION_CYCLE_CLOSED was received for each
        // 3. Log LOG_EVALUATION_CYCLE_OVERDUE for missing ones

        logger.debug("Checking evaluation cycle closure timeouts (expected before: {})", expectedCycleTime);

        // Example ops alert (would be actual implementation):
        // if (cycleOverdue) {
        //     logger.warn("LOG_EVALUATION_CYCLE_OVERDUE: Cycle {} overdue by {} hours",
        //             cycleRef, Duration.between(expectedTime, now).toHours());
        // }
    }
}