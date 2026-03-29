package io.wiom.enforcement.domain.model;

/**
 * Resolved Posture (outward-facing, derived at emission time)
 *
 * From ES Build Spec v1.1 §3.1 - States
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Cross-service enum: Maps to postureState in ENFORCEMENT_POSTURE_UPDATED event
 * Authority: Enum values defined upstream (ES Build Spec)
 */
public enum ResolvedPosture {
    /**
     * performance_state = CLEAR or PATTERN_WATCH AND integrity_state = FPV_CLEAR
     */
    ACTIVE("ACTIVE", "Active"),

    /**
     * integrity_state = FPV_FLAGGED (any performance state) OR
     * performance_state = RESTRICTED or PRE_EXIT AND integrity_state = FPV_CLEAR
     */
    RESTRICTED("RESTRICTED", "Restricted"),

    /**
     * integrity_state = FPV_SUSPENDED (overrides any performance state per INV-ENF-09)
     */
    SUSPENDED("SUSPENDED", "Suspended"),

    /**
     * integrity_state = FPV_TERMINATED (overrides any performance state per INV-ENF-09)
     */
    TERMINATED("TERMINATED", "Terminated");

    private final String code;
    private final String displayName;

    ResolvedPosture(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Find enum by code - for database lookups
     */
    public static ResolvedPosture fromCode(String code) {
        for (ResolvedPosture posture : values()) {
            if (posture.code.equals(code)) {
                return posture;
            }
        }
        throw new IllegalArgumentException("Unknown ResolvedPosture code: " + code);
    }
}