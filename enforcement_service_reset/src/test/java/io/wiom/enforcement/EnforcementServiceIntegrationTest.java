package io.wiom.enforcement;

import io.wiom.enforcement.domain.events.EnforcementPostureUpdated;
import io.wiom.enforcement.domain.model.*;
import io.wiom.enforcement.domain.repository.EnforcementPostureRepository;
import io.wiom.enforcement.domain.service.EnforcementPostureService;
import io.wiom.enforcement.infrastructure.web.EnforcementEventController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration Test for Enforcement Service
 *
 * Tests ES Build Spec v1.1 state machine behavior and event emission
 * Uses Testcontainers for PostgreSQL and Spring Modulith for event testing
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Transactional
class EnforcementServiceIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15")
            .withDatabaseName("enforcement_service_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private EnforcementPostureService postureService;

    @Autowired
    private EnforcementPostureRepository repository;

    private UUID testCspId;

    @BeforeEach
    void setUp() {
        testCspId = UUID.randomUUID();
        repository.deleteAll(); // Clean state for each test
    }

    @Test
    void shouldCreateDefaultPostureForNewCsp() {
        // When: CSP receives first quality event
        postureService.handleQualityAtRisk(testCspId);

        // Then: Default posture created
        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH);
        assertThat(posture.getIntegrityState()).isEqualTo(IntegrityState.FPV_CLEAR);
        assertThat(posture.getResolvedPosture()).isEqualTo(ResolvedPosture.ACTIVE);
        assertThat(posture.getDominantTrack()).isEqualTo(DominantTrack.PERFORMANCE);
    }

    @Test
    void shouldTransitionThroughPerformanceTrack() {
        // PT-1: CLEAR -> PATTERN_WATCH
        postureService.handleQualityAtRisk(testCspId);

        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH);

        // PT-2: PATTERN_WATCH -> RESTRICTED (after P06 threshold)
        // Need to send NON_COMPLIANT events to increment counter
        postureService.handleQualityNonCompliant(testCspId); // Count = 1
        postureService.handleQualityNonCompliant(testCspId); // Count = 2
        postureService.handleQualityNonCompliant(testCspId); // Count = 3 -> RESTRICTED

        posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.RESTRICTED);
        assertThat(posture.getConsecutiveNonCompliantWindows()).isEqualTo(3);
        assertThat(posture.getResolvedPosture()).isEqualTo(ResolvedPosture.RESTRICTED);

        // TODO: Verify ENFORCEMENT_POSTURE_UPDATED event emitted
        // Would use Spring Modulith test scenario for event verification

        // PT-5: RESTRICTED -> CLEAR on COMPLIANT
        postureService.handleQualityCompliant(testCspId);

        posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.CLEAR);
        assertThat(posture.getConsecutiveNonCompliantWindows()).isEqualTo(0); // Counter reset
        assertThat(posture.getResolvedPosture()).isEqualTo(ResolvedPosture.ACTIVE);
    }

    @Test
    void shouldHandleFpvIntegrityTrack() {
        // IT-1: FPV_CLEAR -> FPV_FLAGGED on FPV event
        postureService.handleFpvEventDetected(
                testCspId,
                FpvType.DEVICE_DAMAGE,
                FpvSeverity.SERIOUS,
                "TELEMETRY_RELIABILITY_BREACH",
                UUID.randomUUID()
        );

        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getIntegrityState()).isEqualTo(IntegrityState.FPV_FLAGGED);
        assertThat(posture.getFpvType()).isEqualTo(FpvType.DEVICE_DAMAGE);
        assertThat(posture.getFpvSeverity()).isEqualTo(FpvSeverity.SERIOUS);
        assertThat(posture.getResolvedPosture()).isEqualTo(ResolvedPosture.RESTRICTED); // FPV_FLAGGED -> RESTRICTED

        // TODO: Verify ENFORCEMENT_POSTURE_UPDATED event emitted
        // Would use Spring Modulith test scenario for event verification
    }

    @Test
    void shouldHandlePosturePrecedenceResolution() {
        // Set up both tracks in active states
        postureService.handleQualityAtRisk(testCspId); // PATTERN_WATCH
        postureService.handleFpvEventDetected(testCspId, FpvType.FRAUD, FpvSeverity.CRITICAL,
                "DECLINE_PATTERN", UUID.randomUUID()); // FPV_FLAGGED

        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();

        // Integrity track should dominate (FPV_FLAGGED -> RESTRICTED)
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH);
        assertThat(posture.getIntegrityState()).isEqualTo(IntegrityState.FPV_FLAGGED);
        assertThat(posture.getResolvedPosture()).isEqualTo(ResolvedPosture.RESTRICTED);
        assertThat(posture.getDominantTrack()).isEqualTo(DominantTrack.INTEGRITY);
    }

    @Test
    void shouldHandleRecoveryHold() {
        // Set up PATTERN_WATCH state
        postureService.handleQualityAtRisk(testCspId);

        // Send RECOVERY - should freeze counter and block escalation
        postureService.handleQualityRecovery(testCspId);

        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getRecoveryHold()).isTrue();

        // Send NON_COMPLIANT during recovery - should not escalate
        postureService.handleQualityNonCompliant(testCspId);

        posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH); // No escalation
        assertThat(posture.getConsecutiveNonCompliantWindows()).isEqualTo(0); // Counter frozen at previous value
    }

    @Test
    void shouldHandleCiIntegration() {
        // Trigger CI intervention
        postureService.handleQualityAtRisk(testCspId);
        for (int i = 0; i < 3; i++) {
            postureService.handleQualityNonCompliant(testCspId);
        }

        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getCiInterventionActive()).isTrue();

        // Handle CI exit recommendation
        postureService.handleCiExitRecommended(testCspId);
        posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getCiExitRecommended()).isTrue();

        // Handle CI recovery
        UUID interventionId = UUID.randomUUID();
        postureService.handleCiRecoveryConfirmed(testCspId, interventionId);

        posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getCiExitRecommended()).isFalse();
        assertThat(posture.getCiInterventionActive()).isFalse();
    }

    @Test
    void shouldExposeReadEndpoints() {
        // Set up test data
        postureService.handleQualityAtRisk(testCspId);

        // Test posture read endpoint
        ResponseEntity<String> response = restTemplate.getForEntity(
                "http://localhost:" + port + "/enforcement/csp/" + testCspId + "/posture",
                String.class);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).contains("PATTERN_WATCH");
        assertThat(response.getBody()).contains("FPV_CLEAR");
        assertThat(response.getBody()).contains("ACTIVE");
    }

    @Test
    void shouldHandleEventEndpoints() {
        // Test quality at risk endpoint
        EnforcementEventController.QualityAtRiskEvent event =
                new EnforcementEventController.QualityAtRiskEvent(
                        testCspId, "AT_RISK", "cycle-123");

        ResponseEntity<Void> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/enforcement/quality-at-risk",
                event,
                Void.class);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();

        // Verify state change
        EnforcementPosture posture = repository.findById(testCspId).orElseThrow();
        assertThat(posture.getPerformanceState()).isEqualTo(PerformanceState.PATTERN_WATCH);
    }
}