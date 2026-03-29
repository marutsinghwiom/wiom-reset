package io.wiom.enforcement.infrastructure.web;

import io.wiom.enforcement.domain.service.EnforcementPostureService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Enforcement Event HTTP Controller
 *
 * From ES Build Spec v1.1 §2C Approved Inputs
 * All endpoints use POST for event dispatch (internal HTTP events)
 * ServiceAuthorizationFilter validates caller service identity
 */
@RestController
@RequestMapping("/enforcement")
public class EnforcementEventController {

    private static final Logger logger = LoggerFactory.getLogger(EnforcementEventController.class);

    private final EnforcementPostureService postureService;

    public EnforcementEventController(EnforcementPostureService postureService) {
        this.postureService = postureService;
    }

    /**
     * QUAL_STATE_AT_RISK -> PT-1 transition
     * ServiceAuthorizationFilter: caller = quality-svc
     */
    @PostMapping("/quality-at-risk")
    public ResponseEntity<Void> handleQualityAtRisk(@RequestBody QualityAtRiskEvent event) {
        logger.info("Received QUAL_STATE_AT_RISK for CSP {}", event.cspId());

        try {
            postureService.handleQualityAtRisk(event.cspId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing QUAL_STATE_AT_RISK for CSP {}", event.cspId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * QUAL_STATE_NON_COMPLIANT -> PT-2/PT-4 transitions
     * ServiceAuthorizationFilter: caller = quality-svc
     */
    @PostMapping("/quality-non-compliant")
    public ResponseEntity<Void> handleQualityNonCompliant(@RequestBody QualityNonCompliantEvent event) {
        logger.info("Received QUAL_STATE_NON_COMPLIANT for CSP {}", event.cspId());

        try {
            postureService.handleQualityNonCompliant(event.cspId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing QUAL_STATE_NON_COMPLIANT for CSP {}", event.cspId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * QUAL_STATE_COMPLIANT -> PT-3/PT-5/PT-6 transitions
     * ServiceAuthorizationFilter: caller = quality-svc
     */
    @PostMapping("/quality-compliant")
    public ResponseEntity<Void> handleQualityCompliant(@RequestBody QualityCompliantEvent event) {
        logger.info("Received QUAL_STATE_COMPLIANT for CSP {}", event.cspId());

        try {
            postureService.handleQualityCompliant(event.cspId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing QUAL_STATE_COMPLIANT for CSP {}", event.cspId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * QUAL_STATE_RECOVERY -> PT-7 recovery hold
     * ServiceAuthorizationFilter: caller = quality-svc
     */
    @PostMapping("/qual-state-recovery")
    public ResponseEntity<Void> handleQualityRecovery(@RequestBody QualityRecoveryEvent event) {
        logger.info("Received QUAL_STATE_RECOVERY for CSP {}", event.cspId());

        try {
            postureService.handleQualityRecovery(event.cspId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing QUAL_STATE_RECOVERY for CSP {}", event.cspId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * EVALUATION_CYCLE_CLOSED -> ES_HEALTHY_CYCLE_CONFIRMED
     * ServiceAuthorizationFilter: caller = quality-svc
     */
    @PostMapping("/evaluation-cycle-closed")
    public ResponseEntity<Void> handleEvaluationCycleClosed(@RequestBody EvaluationCycleClosedEvent event) {
        logger.info("Received EVALUATION_CYCLE_CLOSED for cycle {}", event.cycleId());

        try {
            postureService.handleEvaluationCycleClosed(event.cycleId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing EVALUATION_CYCLE_CLOSED for cycle {}", event.cycleId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * CI_RECOVERY_CONFIRMED -> RESET_CLEARED emission
     * ServiceAuthorizationFilter: caller = intervention-svc
     */
    @PostMapping("/ci-recovery-confirmed")
    public ResponseEntity<Void> handleCiRecoveryConfirmed(@RequestBody CiRecoveryConfirmedEvent event) {
        logger.info("Received CI_RECOVERY_CONFIRMED for CSP {}", event.cspId());

        try {
            postureService.handleCiRecoveryConfirmed(event.cspId(), event.interventionId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing CI_RECOVERY_CONFIRMED for CSP {}", event.cspId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * CI_EXIT_RECOMMENDED -> set ciExitRecommended flag
     * ServiceAuthorizationFilter: caller = intervention-svc
     * PENDING ESR/SCAFFOLD AMENDMENT - handler exists, routing not yet active
     */
    @PostMapping("/ci-exit-recommended")
    public ResponseEntity<Void> handleCiExitRecommended(@RequestBody CiExitRecommendedEvent event) {
        logger.info("PENDING_AMENDMENT_FEATURE: Received CI_EXIT_RECOMMENDED for CSP {}", event.cspId());

        try {
            postureService.handleCiExitRecommended(event.cspId());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("Error processing CI_EXIT_RECOMMENDED for CSP {}", event.cspId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    // Event DTOs - these would normally be in shared libraries or generated from ESR schemas

    public record QualityAtRiskEvent(UUID cspId, String qualityState, String evaluationCycleId) {}

    public record QualityNonCompliantEvent(UUID cspId, String qualityState, String evaluationCycleId, String violationType) {}

    public record QualityCompliantEvent(UUID cspId, String qualityState, String evaluationCycleId) {}

    public record QualityRecoveryEvent(UUID cspId, String qualityState, String evaluationCycleId) {}

    public record EvaluationCycleClosedEvent(String cycleId, String cycleType, Integer cspsEvaluated) {}

    public record CiRecoveryConfirmedEvent(UUID cspId, UUID interventionId, String recoveryType) {}

    public record CiExitRecommendedEvent(UUID cspId, UUID interventionId, String recommendationReason) {}
}