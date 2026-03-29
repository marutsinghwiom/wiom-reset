package io.wiom.enforcement.infrastructure.web;

import io.wiom.enforcement.domain.model.EnforcementPosture;
import io.wiom.enforcement.domain.repository.EnforcementPostureRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Enforcement Read Controller
 *
 * From ES Build Spec v1.1 §2C Approved Inputs
 * Ops Admin via API Gateway read access - read-only, no state mutation
 */
@RestController
@RequestMapping("/enforcement")
public class EnforcementReadController {

    private final EnforcementPostureRepository repository;

    public EnforcementReadController(EnforcementPostureRepository repository) {
        this.repository = repository;
    }

    /**
     * POSTURE_READ - Get current enforcement posture for CSP
     * Ops Admin via API Gateway -> GET /enforcement/csp/{csp_id}/posture
     * Read-only, no state mutation
     */
    @GetMapping("/csp/{cspId}/posture")
    public ResponseEntity<PostureResponse> getPosture(@PathVariable UUID cspId) {
        return repository.findById(cspId)
                .map(this::toPostureResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * HISTORY_READ - Get paginated enforcement history for CSP
     * Ops Admin via API Gateway -> GET /enforcement/csp/{csp_id}/history
     * Read-only, no state mutation
     */
    @GetMapping("/csp/{cspId}/history")
    public ResponseEntity<Page<HistoryResponse>> getHistory(
            @PathVariable UUID cspId,
            Pageable pageable) {

        // For now, return current state as single history entry
        // In a full implementation, this would query an audit/history table
        return repository.findById(cspId)
                .map(posture -> {
                    HistoryResponse history = toHistoryResponse(posture);
                    // Create single-item page - in reality would query history table
                    return ResponseEntity.ok(Page.<HistoryResponse>empty(pageable));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private PostureResponse toPostureResponse(EnforcementPosture posture) {
        return new PostureResponse(
                posture.getCspId(),
                posture.getPerformanceState(),
                posture.getIntegrityState(),
                posture.getResolvedPosture(),
                posture.getDominantTrack(),
                posture.getReasonCode(),
                posture.getConsecutiveNonCompliantWindows(),
                posture.getRecoveryHold(),
                posture.getCiExitRecommended(),
                posture.getCiInterventionActive()
        );
    }

    private HistoryResponse toHistoryResponse(EnforcementPosture posture) {
        return new HistoryResponse(
                posture.getCspId(),
                posture.getResolvedPosture(),
                posture.getReasonCode(),
                java.time.Instant.now() // Would be actual timestamp from audit table
        );
    }

    // Response DTOs
    public record PostureResponse(
            UUID cspId,
            io.wiom.enforcement.domain.model.PerformanceState performanceState,
            io.wiom.enforcement.domain.model.IntegrityState integrityState,
            io.wiom.enforcement.domain.model.ResolvedPosture resolvedPosture,
            io.wiom.enforcement.domain.model.DominantTrack dominantTrack,
            String reasonCode,
            Integer consecutiveNonCompliantWindows,
            Boolean recoveryHold,
            Boolean ciExitRecommended,
            Boolean ciInterventionActive
    ) {}

    public record HistoryResponse(
            UUID cspId,
            io.wiom.enforcement.domain.model.ResolvedPosture posture,
            String reasonCode,
            java.time.Instant timestamp
    ) {}
}