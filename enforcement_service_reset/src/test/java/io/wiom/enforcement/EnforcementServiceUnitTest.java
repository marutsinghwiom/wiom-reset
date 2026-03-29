package io.wiom.enforcement;

import io.wiom.enforcement.domain.model.*;
import io.wiom.enforcement.domain.repository.EnforcementPostureRepository;
import io.wiom.enforcement.domain.service.EnforcementPostureService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit Tests for Enforcement Service
 *
 * Tests ES Build Spec v1.1 state machine behavior without database dependency
 * Verifies state transitions and business logic
 */
@ExtendWith(MockitoExtension.class)
class EnforcementServiceUnitTest {

    @Mock
    private EnforcementPostureRepository repository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private EnforcementPostureService postureService;
    private UUID testCspId;

    @BeforeEach
    void setUp() {
        postureService = new EnforcementPostureService(repository, eventPublisher);
        testCspId = UUID.randomUUID();
    }

    @Test
    void shouldCreateDefaultPostureForNewCsp() {
        // Given: No existing posture
        when(repository.findById(testCspId)).thenReturn(Optional.empty());
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: CSP receives first quality event
        postureService.handleQualityAtRisk(testCspId);

        // Then: Default posture created and transitioned to PATTERN_WATCH
        verify(repository, times(2)).save(any(EnforcementPosture.class)); // Create + update
    }

    @Test
    void shouldTransitionFromClearToPatternWatch() {
        // Given: CSP in CLEAR state
        EnforcementPosture posture = new EnforcementPosture(testCspId);
        when(repository.findById(testCspId)).thenReturn(Optional.of(posture));
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: AT_RISK received
        postureService.handleQualityAtRisk(testCspId);

        // Then: Transitioned to PATTERN_WATCH
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH);
        assertThat(posture.getReasonCode()).isEqualTo("QUAL_AT_RISK_PATTERN_WATCH");
        verify(repository).save(posture);
    }

    @Test
    void shouldTransitionFromPatternWatchToRestricted() {
        // Given: CSP in PATTERN_WATCH state with counter at threshold
        EnforcementPosture posture = new EnforcementPosture(testCspId);
        posture.setPerformanceState(PerformanceState.PATTERN_WATCH);
        posture.setConsecutiveNonCompliantWindows(2); // Will become 3 -> threshold

        when(repository.findById(testCspId)).thenReturn(Optional.of(posture));
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: NON_COMPLIANT received
        postureService.handleQualityNonCompliant(testCspId);

        // Then: Transitioned to RESTRICTED
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.RESTRICTED);
        assertThat(posture.getConsecutiveNonCompliantWindows()).isEqualTo(3);
        assertThat(posture.getReasonCode()).isEqualTo("NON_COMPLIANT_E02_THRESHOLD");
        assertThat(posture.getCiInterventionActive()).isTrue();

        // Verify posture update emitted
        verify(eventPublisher, atLeastOnce()).publishEvent(any());
    }

    @Test
    void shouldAutoResetOnCompliant() {
        // Given: CSP in RESTRICTED state
        EnforcementPosture posture = new EnforcementPosture(testCspId);
        posture.setPerformanceState(PerformanceState.RESTRICTED);
        posture.setConsecutiveNonCompliantWindows(5);
        posture.setCiExitRecommended(true);

        when(repository.findById(testCspId)).thenReturn(Optional.of(posture));
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: COMPLIANT received
        postureService.handleQualityCompliant(testCspId);

        // Then: Auto-cleared to CLEAR
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.CLEAR);
        assertThat(posture.getConsecutiveNonCompliantWindows()).isEqualTo(0); // Counter reset
        assertThat(posture.getCiExitRecommended()).isFalse(); // CI flag cleared
        assertThat(posture.getReasonCode()).isEqualTo("COMPLIANT_AUTO_CLEAR");

        verify(eventPublisher, atLeastOnce()).publishEvent(any());
    }

    @Test
    void shouldHandleRecoveryHold() {
        // Given: CSP in PATTERN_WATCH state
        EnforcementPosture posture = new EnforcementPosture(testCspId);
        posture.setPerformanceState(PerformanceState.PATTERN_WATCH);

        when(repository.findById(testCspId)).thenReturn(Optional.of(posture));
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: RECOVERY received
        postureService.handleQualityRecovery(testCspId);

        // Then: Recovery hold activated
        assertThat(posture.getRecoveryHold()).isTrue();
        verify(repository).save(posture);

        // When: NON_COMPLIANT received during recovery (should be blocked)
        postureService.handleQualityNonCompliant(testCspId);

        // Then: No state change due to recovery hold
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH);
        assertThat(posture.getConsecutiveNonCompliantWindows()).isEqualTo(0); // Counter frozen
    }

    @Test
    void shouldHandleFpvFlagging() {
        // Given: CSP in FPV_CLEAR state
        EnforcementPosture posture = new EnforcementPosture(testCspId);
        UUID fpvEventId = UUID.randomUUID();

        when(repository.findById(testCspId)).thenReturn(Optional.of(posture));
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: FPV event detected
        postureService.handleFpvEventDetected(
                testCspId,
                FpvType.DEVICE_DAMAGE,
                FpvSeverity.SERIOUS,
                "TELEMETRY_RELIABILITY_BREACH",
                fpvEventId
        );

        // Then: Transitioned to FPV_FLAGGED
        assertThat(posture.getIntegrityState()).isEqualTo(IntegrityState.FPV_FLAGGED);
        assertThat(posture.getFpvType()).isEqualTo(FpvType.DEVICE_DAMAGE);
        assertThat(posture.getFpvSeverity()).isEqualTo(FpvSeverity.SERIOUS);
        assertThat(posture.getFpvEventId()).isEqualTo(fpvEventId);
        assertThat(posture.getReasonCode()).isEqualTo("FPV_FLAGGED_DEVICE_DAMAGE");

        // Verify internal and posture events emitted
        verify(eventPublisher, atLeastOnce()).publishEvent(any());
    }

    @Test
    void shouldResolvePrecedenceCorrectly() {
        // Test precedence resolution logic
        EnforcementPosture posture = new EnforcementPosture(testCspId);

        // Test: Performance RESTRICTED + Integrity FPV_CLEAR -> RESTRICTED (Performance)
        posture.setPerformanceState(PerformanceState.RESTRICTED);
        posture.setIntegrityState(IntegrityState.FPV_CLEAR);

        var resolution = posture.resolvePosture();
        assertThat(resolution.resolvedPosture()).isEqualTo(ResolvedPosture.RESTRICTED);
        assertThat(resolution.dominantTrack()).isEqualTo(DominantTrack.PERFORMANCE);

        // Test: Performance CLEAR + Integrity FPV_FLAGGED -> RESTRICTED (Integrity dominates)
        posture.setPerformanceState(PerformanceState.CLEAR);
        posture.setIntegrityState(IntegrityState.FPV_FLAGGED);

        resolution = posture.resolvePosture();
        assertThat(resolution.resolvedPosture()).isEqualTo(ResolvedPosture.RESTRICTED);
        assertThat(resolution.dominantTrack()).isEqualTo(DominantTrack.INTEGRITY);

        // Test: Any Performance + FPV_SUSPENDED -> SUSPENDED (Integrity overrides)
        posture.setPerformanceState(PerformanceState.RESTRICTED);
        posture.setIntegrityState(IntegrityState.FPV_SUSPENDED);

        resolution = posture.resolvePosture();
        assertThat(resolution.resolvedPosture()).isEqualTo(ResolvedPosture.SUSPENDED);
        assertThat(resolution.dominantTrack()).isEqualTo(DominantTrack.INTEGRITY);

        // Test: Any Performance + FPV_TERMINATED -> TERMINATED (Terminal state)
        posture.setIntegrityState(IntegrityState.FPV_TERMINATED);

        resolution = posture.resolvePosture();
        assertThat(resolution.resolvedPosture()).isEqualTo(ResolvedPosture.TERMINATED);
        assertThat(resolution.dominantTrack()).isEqualTo(DominantTrack.INTEGRITY);
    }

    @Test
    void shouldHandleCiIntegration() {
        // Given: CSP in CLEAR state
        EnforcementPosture posture = new EnforcementPosture(testCspId);
        UUID interventionId = UUID.randomUUID();

        when(repository.findById(testCspId)).thenReturn(Optional.of(posture));
        when(repository.save(any(EnforcementPosture.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // When: CI exit recommended
        postureService.handleCiExitRecommended(testCspId);

        // Then: Flag set
        assertThat(posture.getCiExitRecommended()).isTrue();

        // When: CI recovery confirmed
        postureService.handleCiRecoveryConfirmed(testCspId, interventionId);

        // Then: CI flags cleared
        assertThat(posture.getCiExitRecommended()).isFalse();
        assertThat(posture.getCiInterventionActive()).isFalse();

        // Verify RESET_CLEARED event emitted
        verify(eventPublisher, atLeastOnce()).publishEvent(any());
    }

    @Test
    void shouldHandleEvaluationCycleClosed() {
        // Given: Active service
        String cycleId = "cycle-123";
        when(repository.count()).thenReturn(42L);

        // When: Evaluation cycle closed
        postureService.handleEvaluationCycleClosed(cycleId);

        // Then: ES_HEALTHY_CYCLE_CONFIRMED emitted
        verify(eventPublisher).publishEvent(any());
    }
}