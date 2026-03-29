package io.wiom.enforcement.domain.model;

/**
 * Performance Track States (4)
 *
 * From ES Build Spec v1.1 §3.1 - States
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Authority: Enum values defined upstream (ES Build Spec), exact state names as specified
 */
public enum PerformanceState {
    /**
     * No enforcement posture. Good standing. Default state.
     */
    CLEAR("CLEAR", "Clear"),

    /**
     * Monitoring mode. No consequences. Internal only - not visible to CSP (P8 role-appropriate visibility).
     */
    PATTERN_WATCH("PATTERN_WATCH", "Pattern Watch"),

    /**
     * Active consequence posture. Triggers routing taper and bonus pause downstream. Visible to CSP.
     */
    RESTRICTED("RESTRICTED", "Restricted"),

    /**
     * Exit OS B1 viability assessment. Requires CI_EXIT_RECOMMENDED (INV-ENF-15).
     * Internal to Enforcement - Exit OS owns communication to CSP.
     */
    PRE_EXIT("PRE_EXIT", "Pre-Exit");

    private final String code;
    private final String displayName;

    PerformanceState(String code, String displayName) {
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
    public static PerformanceState fromCode(String code) {
        for (PerformanceState state : values()) {
            if (state.code.equals(code)) {
                return state;
            }
        }
        throw new IllegalArgumentException("Unknown PerformanceState code: " + code);
    }
}