package io.wiom.enforcement.domain.model;

/**
 * Appeal lifecycle state
 *
 * From ES Build Spec v1.1 §3.3 State Store Schema
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Authority: Enum values defined upstream (ES Build Spec)
 */
public enum FpvAppealStatus {
    /**
     * No appeal submitted. Default state.
     */
    NONE("NONE", "None"),

    /**
     * Appeal submitted and under review
     */
    PENDING("PENDING", "Pending"),

    /**
     * Appeal denied, original determination stands
     */
    UPHELD("UPHELD", "Upheld"),

    /**
     * Appeal accepted, original determination reversed
     */
    REVERSED("REVERSED", "Reversed");

    private final String code;
    private final String displayName;

    FpvAppealStatus(String code, String displayName) {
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
    public static FpvAppealStatus fromCode(String code) {
        for (FpvAppealStatus status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown FpvAppealStatus code: " + code);
    }
}