package io.wiom.enforcement.domain.model;

/**
 * FPV severity level
 *
 * From ES Build Spec v1.1 §3.3 State Store Schema
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Authority: Enum values defined upstream (ES Build Spec)
 */
public enum FpvSeverity {
    /**
     * Low severity integrity concern requiring monitoring
     */
    WARNING("WARNING", "Warning"),

    /**
     * Moderate severity requiring active investigation
     */
    SERIOUS("SERIOUS", "Serious"),

    /**
     * High severity requiring immediate action or termination per EVS §4
     */
    CRITICAL("CRITICAL", "Critical");

    private final String code;
    private final String displayName;

    FpvSeverity(String code, String displayName) {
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
    public static FpvSeverity fromCode(String code) {
        for (FpvSeverity severity : values()) {
            if (severity.code.equals(code)) {
                return severity;
            }
        }
        throw new IllegalArgumentException("Unknown FpvSeverity code: " + code);
    }
}