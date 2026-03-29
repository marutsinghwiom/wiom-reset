package io.wiom.enforcement.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * Enforcement Posture Entity
 *
 * From ES Build Spec v1.1 §3.3 State Store Schema
 * Exact fields as specified - no additions allowed per Agent Rule
 *
 * Primary table: enforcement_postures
 * One row per CSP
 */
@Entity
@Table(name = "enforcement_postures")
public class EnforcementPosture {

    /**
     * Primary key. One row per CSP.
     * Required, immutable.
     */
    @Id
    @Column(name = "csp_id", nullable = false)
    private UUID cspId;

    /**
     * Current performance track state. Default: CLEAR.
     * Required, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "performance_state_code", nullable = false)
    private String performanceStateCode = "CLEAR";

    /**
     * Current integrity track state. Default: FPV_CLEAR.
     * Required, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "integrity_state_code", nullable = false)
    private String integrityStateCode = "FPV_CLEAR";

    /**
     * Derived outward posture after precedence resolution. Default: ACTIVE.
     * Required, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "resolved_posture_code", nullable = false)
    private String resolvedPostureCode = "ACTIVE";

    /**
     * Which track is driving the resolved posture. Default: PERFORMANCE.
     * Required, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "dominant_track_code", nullable = false)
    private String dominantTrackCode = "PERFORMANCE";

    /**
     * Counter for E02/E03 thresholds. Resets on COMPLIANT. Freezes on RECOVERY. Default: 0.
     * Required, mutable.
     */
    @Column(name = "consecutive_non_compliant_windows", nullable = false)
    private Integer consecutiveNonCompliantWindows = 0;

    /**
     * The window count at which RESTRICTED was entered. Used to calculate E03 additional windows for PT-4.
     * Optional, mutable.
     */
    @Column(name = "restricted_entry_window")
    private Integer restrictedEntryWindow;

    /**
     * True when QUAL_STATE_RECOVERY is active. Blocks escalation. Default: false.
     * Required, mutable.
     */
    @Column(name = "recovery_hold", nullable = false)
    private Boolean recoveryHold = false;

    /**
     * Advisory eligibility flag for PRE_EXIT. Set to true by CI_EXIT_RECOMMENDED.
     * Set to false on CI_RECOVERY_CONFIRMED and COMPLIANT paths. Default: false.
     * Gate for RESTRICTED → PRE_EXIT transition (INV-ENF-15).
     * Required, mutable.
     */
    @Column(name = "ci_exit_recommended", nullable = false)
    private Boolean ciExitRecommended = false;

    /**
     * True when CAPABILITY_RESET_TRIGGERED emitted and CI lifecycle not yet completed.
     * Prevents duplicate triggers. Default: false.
     * Required, mutable.
     */
    @Column(name = "ci_intervention_active", nullable = false)
    private Boolean ciInterventionActive = false;

    /**
     * Most recent EVALUATION_CYCLE_CLOSED cycle_id processed. For idempotency.
     * Optional, mutable.
     */
    @Column(name = "last_evaluation_cycle_id")
    private String lastEvaluationCycleId;

    /**
     * Current FPV investigation reference (set when FPV_FLAGGED entered).
     * Optional, mutable.
     */
    @Column(name = "fpv_event_id")
    private UUID fpvEventId;

    /**
     * FPV damage classification per OS §4.1.
     * Optional, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "fpv_type_code")
    private String fpvTypeCode;

    /**
     * FPV severity level.
     * Optional, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "fpv_severity_code")
    private String fpvSeverityCode;

    /**
     * Timestamp when FPV_FLAGGED entered. For P08/P162 timer calculations.
     * Optional, mutable.
     */
    @Column(name = "fpv_flagged_at")
    private Instant fpvFlaggedAt;

    /**
     * EVS audit package reference for confirmed violations.
     * Optional, mutable.
     */
    @Column(name = "fpv_determination_id")
    private UUID fpvDeterminationId;

    /**
     * Appeal lifecycle state. Default: NONE.
     * Optional, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "fpv_appeal_status_code")
    private String fpvAppealStatusCode = "NONE";

    /**
     * When appeal was submitted. For P163 timer calculation.
     * Optional, mutable.
     */
    @Column(name = "fpv_appeal_submitted_at")
    private Instant fpvAppealSubmittedAt;

    /**
     * Previous performance state for audit trail.
     * Optional, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "previous_performance_state_code")
    private String previousPerformanceStateCode;

    /**
     * Previous integrity state for audit trail.
     * Optional, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "previous_integrity_state_code")
    private String previousIntegrityStateCode;

    /**
     * Previous resolved posture for delta detection at emission time.
     * Optional, mutable.
     * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - foreign key to lookup table
     */
    @Column(name = "previous_resolved_posture_code")
    private String previousResolvedPostureCode;

    /**
     * Machine-readable reason for current posture
     * (e.g., "NON_COMPLIANT_E02_THRESHOLD", "FPV_CONFIRMED_VIO_04", "COMPLIANT_AUTO_CLEAR").
     * Optional, mutable.
     */
    @Column(name = "reason_code")
    private String reasonCode;

    // Default constructor for JPA
    protected EnforcementPosture() {}

    /**
     * Constructor for new CSP registration
     */
    public EnforcementPosture(UUID cspId) {
        this.cspId = cspId;
        // All other fields use default values
    }

    // Getters and setters
    public UUID getCspId() { return cspId; }

    // Performance State - enum-aware accessors
    public PerformanceState getPerformanceState() {
        return performanceStateCode != null ? PerformanceState.fromCode(performanceStateCode) : null;
    }
    public void setPerformanceState(PerformanceState performanceState) {
        this.performanceStateCode = performanceState != null ? performanceState.getCode() : null;
    }
    public String getPerformanceStateCode() { return performanceStateCode; }
    public void setPerformanceStateCode(String performanceStateCode) { this.performanceStateCode = performanceStateCode; }

    // Integrity State - enum-aware accessors
    public IntegrityState getIntegrityState() {
        return integrityStateCode != null ? IntegrityState.fromCode(integrityStateCode) : null;
    }
    public void setIntegrityState(IntegrityState integrityState) {
        this.integrityStateCode = integrityState != null ? integrityState.getCode() : null;
    }
    public String getIntegrityStateCode() { return integrityStateCode; }
    public void setIntegrityStateCode(String integrityStateCode) { this.integrityStateCode = integrityStateCode; }

    // Resolved Posture - enum-aware accessors
    public ResolvedPosture getResolvedPosture() {
        return resolvedPostureCode != null ? ResolvedPosture.fromCode(resolvedPostureCode) : null;
    }
    public void setResolvedPosture(ResolvedPosture resolvedPosture) {
        this.resolvedPostureCode = resolvedPosture != null ? resolvedPosture.getCode() : null;
    }
    public String getResolvedPostureCode() { return resolvedPostureCode; }
    public void setResolvedPostureCode(String resolvedPostureCode) { this.resolvedPostureCode = resolvedPostureCode; }

    // Dominant Track - enum-aware accessors
    public DominantTrack getDominantTrack() {
        return dominantTrackCode != null ? DominantTrack.fromCode(dominantTrackCode) : null;
    }
    public void setDominantTrack(DominantTrack dominantTrack) {
        this.dominantTrackCode = dominantTrack != null ? dominantTrack.getCode() : null;
    }
    public String getDominantTrackCode() { return dominantTrackCode; }
    public void setDominantTrackCode(String dominantTrackCode) { this.dominantTrackCode = dominantTrackCode; }

    public Integer getConsecutiveNonCompliantWindows() { return consecutiveNonCompliantWindows; }
    public void setConsecutiveNonCompliantWindows(Integer consecutiveNonCompliantWindows) {
        this.consecutiveNonCompliantWindows = consecutiveNonCompliantWindows;
    }

    public Integer getRestrictedEntryWindow() { return restrictedEntryWindow; }
    public void setRestrictedEntryWindow(Integer restrictedEntryWindow) { this.restrictedEntryWindow = restrictedEntryWindow; }

    public Boolean getRecoveryHold() { return recoveryHold; }
    public void setRecoveryHold(Boolean recoveryHold) { this.recoveryHold = recoveryHold; }

    public Boolean getCiExitRecommended() { return ciExitRecommended; }
    public void setCiExitRecommended(Boolean ciExitRecommended) { this.ciExitRecommended = ciExitRecommended; }

    public Boolean getCiInterventionActive() { return ciInterventionActive; }
    public void setCiInterventionActive(Boolean ciInterventionActive) { this.ciInterventionActive = ciInterventionActive; }

    public String getLastEvaluationCycleId() { return lastEvaluationCycleId; }
    public void setLastEvaluationCycleId(String lastEvaluationCycleId) { this.lastEvaluationCycleId = lastEvaluationCycleId; }

    public UUID getFpvEventId() { return fpvEventId; }
    public void setFpvEventId(UUID fpvEventId) { this.fpvEventId = fpvEventId; }

    // FPV Type - enum-aware accessors
    public FpvType getFpvType() {
        return fpvTypeCode != null ? FpvType.fromCode(fpvTypeCode) : null;
    }
    public void setFpvType(FpvType fpvType) {
        this.fpvTypeCode = fpvType != null ? fpvType.getCode() : null;
    }
    public String getFpvTypeCode() { return fpvTypeCode; }
    public void setFpvTypeCode(String fpvTypeCode) { this.fpvTypeCode = fpvTypeCode; }

    // FPV Severity - enum-aware accessors
    public FpvSeverity getFpvSeverity() {
        return fpvSeverityCode != null ? FpvSeverity.fromCode(fpvSeverityCode) : null;
    }
    public void setFpvSeverity(FpvSeverity fpvSeverity) {
        this.fpvSeverityCode = fpvSeverity != null ? fpvSeverity.getCode() : null;
    }
    public String getFpvSeverityCode() { return fpvSeverityCode; }
    public void setFpvSeverityCode(String fpvSeverityCode) { this.fpvSeverityCode = fpvSeverityCode; }

    public Instant getFpvFlaggedAt() { return fpvFlaggedAt; }
    public void setFpvFlaggedAt(Instant fpvFlaggedAt) { this.fpvFlaggedAt = fpvFlaggedAt; }

    public UUID getFpvDeterminationId() { return fpvDeterminationId; }
    public void setFpvDeterminationId(UUID fpvDeterminationId) { this.fpvDeterminationId = fpvDeterminationId; }

    // FPV Appeal Status - enum-aware accessors
    public FpvAppealStatus getFpvAppealStatus() {
        return fpvAppealStatusCode != null ? FpvAppealStatus.fromCode(fpvAppealStatusCode) : null;
    }
    public void setFpvAppealStatus(FpvAppealStatus fpvAppealStatus) {
        this.fpvAppealStatusCode = fpvAppealStatus != null ? fpvAppealStatus.getCode() : null;
    }
    public String getFpvAppealStatusCode() { return fpvAppealStatusCode; }
    public void setFpvAppealStatusCode(String fpvAppealStatusCode) { this.fpvAppealStatusCode = fpvAppealStatusCode; }

    public Instant getFpvAppealSubmittedAt() { return fpvAppealSubmittedAt; }
    public void setFpvAppealSubmittedAt(Instant fpvAppealSubmittedAt) { this.fpvAppealSubmittedAt = fpvAppealSubmittedAt; }

    // Previous Performance State - enum-aware accessors
    public PerformanceState getPreviousPerformanceState() {
        return previousPerformanceStateCode != null ? PerformanceState.fromCode(previousPerformanceStateCode) : null;
    }
    public void setPreviousPerformanceState(PerformanceState previousPerformanceState) {
        this.previousPerformanceStateCode = previousPerformanceState != null ? previousPerformanceState.getCode() : null;
    }
    public String getPreviousPerformanceStateCode() { return previousPerformanceStateCode; }
    public void setPreviousPerformanceStateCode(String previousPerformanceStateCode) { this.previousPerformanceStateCode = previousPerformanceStateCode; }

    // Previous Integrity State - enum-aware accessors
    public IntegrityState getPreviousIntegrityState() {
        return previousIntegrityStateCode != null ? IntegrityState.fromCode(previousIntegrityStateCode) : null;
    }
    public void setPreviousIntegrityState(IntegrityState previousIntegrityState) {
        this.previousIntegrityStateCode = previousIntegrityState != null ? previousIntegrityState.getCode() : null;
    }
    public String getPreviousIntegrityStateCode() { return previousIntegrityStateCode; }
    public void setPreviousIntegrityStateCode(String previousIntegrityStateCode) { this.previousIntegrityStateCode = previousIntegrityStateCode; }

    // Previous Resolved Posture - enum-aware accessors
    public ResolvedPosture getPreviousResolvedPosture() {
        return previousResolvedPostureCode != null ? ResolvedPosture.fromCode(previousResolvedPostureCode) : null;
    }
    public void setPreviousResolvedPosture(ResolvedPosture previousResolvedPosture) {
        this.previousResolvedPostureCode = previousResolvedPosture != null ? previousResolvedPosture.getCode() : null;
    }
    public String getPreviousResolvedPostureCode() { return previousResolvedPostureCode; }
    public void setPreviousResolvedPostureCode(String previousResolvedPostureCode) { this.previousResolvedPostureCode = previousResolvedPostureCode; }

    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }

    /**
     * Save previous state for audit trail before making changes
     */
    public void saveCurrentStateAsPrevious() {
        this.previousPerformanceStateCode = this.performanceStateCode;
        this.previousIntegrityStateCode = this.integrityStateCode;
        this.previousResolvedPostureCode = this.resolvedPostureCode;
    }

    /**
     * Calculate resolved posture based on precedence rules
     * From ES Build Spec v1.1 §3.2 - Precedence Resolution Rule
     */
    public PostureResolution resolvePosture() {
        ResolvedPosture newPosture;
        DominantTrack newDominantTrack;

        // Get current states using enum-aware accessors
        IntegrityState currentIntegrityState = getIntegrityState();
        PerformanceState currentPerformanceState = getPerformanceState();
        ResolvedPosture currentResolvedPosture = getResolvedPosture();

        // 1. If integrity_state = FPV_TERMINATED -> posture = TERMINATED, dominant_track = INTEGRITY
        if (currentIntegrityState == IntegrityState.FPV_TERMINATED) {
            newPosture = ResolvedPosture.TERMINATED;
            newDominantTrack = DominantTrack.INTEGRITY;
        }
        // 2. If integrity_state = FPV_SUSPENDED -> posture = SUSPENDED, dominant_track = INTEGRITY
        else if (currentIntegrityState == IntegrityState.FPV_SUSPENDED) {
            newPosture = ResolvedPosture.SUSPENDED;
            newDominantTrack = DominantTrack.INTEGRITY;
        }
        // 3. If integrity_state = FPV_FLAGGED -> posture = RESTRICTED, dominant_track = INTEGRITY
        else if (currentIntegrityState == IntegrityState.FPV_FLAGGED) {
            newPosture = ResolvedPosture.RESTRICTED;
            newDominantTrack = DominantTrack.INTEGRITY;
        }
        // 4. If performance_state = RESTRICTED or PRE_EXIT and integrity_state = FPV_CLEAR -> posture = RESTRICTED, dominant_track = PERFORMANCE
        else if ((currentPerformanceState == PerformanceState.RESTRICTED || currentPerformanceState == PerformanceState.PRE_EXIT)
                && currentIntegrityState == IntegrityState.FPV_CLEAR) {
            newPosture = ResolvedPosture.RESTRICTED;
            newDominantTrack = DominantTrack.PERFORMANCE;
        }
        // 5. Otherwise -> posture = ACTIVE, dominant_track = PERFORMANCE
        else {
            newPosture = ResolvedPosture.ACTIVE;
            newDominantTrack = DominantTrack.PERFORMANCE;
        }

        boolean postureChanged = !newPosture.equals(currentResolvedPosture);

        // Update using enum-aware setters
        setResolvedPosture(newPosture);
        setDominantTrack(newDominantTrack);

        return new PostureResolution(newPosture, newDominantTrack, postureChanged);
    }

    /**
     * Result of posture resolution calculation
     */
    public record PostureResolution(
        ResolvedPosture resolvedPosture,
        DominantTrack dominantTrack,
        boolean postureChanged
    ) {}
}