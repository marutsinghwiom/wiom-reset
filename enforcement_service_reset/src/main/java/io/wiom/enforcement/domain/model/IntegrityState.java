package io.wiom.enforcement.domain.model;

/**
 * Integrity Track States (4, FPV)
 *
 * From ES Build Spec v1.1 §3.1 - States
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Authority: Enum values defined upstream (ES Build Spec), exact state names as specified
 */
public enum IntegrityState {
    /**
     * No active integrity investigation. Default state.
     */
    FPV_CLEAR("FPV_CLEAR", "FPV Clear"),

    /**
     * Integrity event detected per EVS. Investigation active. Immediate trigger (bypasses P15).
     */
    FPV_FLAGGED("FPV_FLAGGED", "FPV Flagged"),

    /**
     * Full operational suspension. CSP cannot receive new connections. Existing maintained.
     */
    FPV_SUSPENDED("FPV_SUSPENDED", "FPV Suspended"),

    /**
     * Permanent exit from network. Irreversible (INV-ENF-08). Triggers B2 exit.
     * TERMINAL STATE.
     */
    FPV_TERMINATED("FPV_TERMINATED", "FPV Terminated");

    private final String code;
    private final String displayName;

    IntegrityState(String code, String displayName) {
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
    public static IntegrityState fromCode(String code) {
        for (IntegrityState state : values()) {
            if (state.code.equals(code)) {
                return state;
            }
        }
        throw new IllegalArgumentException("Unknown IntegrityState code: " + code);
    }
}