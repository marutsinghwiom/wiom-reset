package io.wiom.enforcement.domain.repository;

import io.wiom.enforcement.domain.model.EnforcementPosture;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Repository for EnforcementPosture entities
 *
 * Supports queries needed for timer-based processing per build spec §2C
 */
@Repository
public interface EnforcementPostureRepository extends JpaRepository<EnforcementPosture, UUID> {

    /**
     * Find CSPs in FPV_FLAGGED state whose investigation window (P08/E04) has expired
     * Used by fpv_investigation_timeout_check timer
     *
     * @param cutoffTime The time before which fpvFlaggedAt indicates expiry
     * @return List of CSPs eligible for auto-escalation
     */
    @Query("SELECT ep FROM EnforcementPosture ep WHERE " +
           "ep.integrityStateCode = 'FPV_FLAGGED' AND " +
           "ep.fpvFlaggedAt < :cutoffTime")
    List<EnforcementPosture> findFpvInvestigationTimeoutCandidates(
            @Param("cutoffTime") Instant cutoffTime);

    /**
     * Find CSPs in FPV_FLAGGED state whose evidence collection window (P162) has expired
     * Used by fpv_evidence_window_check timer
     *
     * @param cutoffTime The time before which fpvFlaggedAt indicates expiry
     * @return List of CSPs eligible for evidence window expiry processing
     */
    @Query("SELECT ep FROM EnforcementPosture ep WHERE " +
           "ep.integrityStateCode = 'FPV_FLAGGED' AND " +
           "ep.fpvFlaggedAt < :cutoffTime")
    List<EnforcementPosture> findFpvEvidenceTimeoutCandidates(
            @Param("cutoffTime") Instant cutoffTime);

    /**
     * Find FPV determinations with appeal status PENDING whose appeal window (P163) has expired
     * Used by fpv_appeal_window_check timer
     *
     * @param cutoffTime The time before which fpvAppealSubmittedAt indicates expiry
     * @return List of CSPs with expired appeals
     */
    @Query("SELECT ep FROM EnforcementPosture ep WHERE " +
           "ep.fpvAppealStatusCode = 'PENDING' AND " +
           "ep.fpvAppealSubmittedAt < :cutoffTime")
    List<EnforcementPosture> findExpiredAppeals(
            @Param("cutoffTime") Instant cutoffTime);

    /**
     * Find all CSPs in FPV_FLAGGED state for evidence evaluation
     * Used by evidence collection and EVS evaluation logic
     */
    List<EnforcementPosture> findByIntegrityStateCode(String integrityStateCode);
}