package io.wiom.enforcement.domain.model;

/**
 * Dominant Track - Which track is driving the resolved posture
 *
 * From ES Build Spec v1.1 §3.3 State Store Schema
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Cross-service enum: Used in ENFORCEMENT_POSTURE_UPDATED event
 * Authority: Enum values defined upstream (ES Build Spec)
 */
public enum DominantTrack {
    /**
     * Performance track is driving the resolved posture
     */
    PERFORMANCE("PERFORMANCE", "Performance"),

    /**
     * Integrity track is driving the resolved posture
     */
    INTEGRITY("INTEGRITY", "Integrity");

    private final String code;
    private final String displayName;

    DominantTrack(String code, String displayName) {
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
    public static DominantTrack fromCode(String code) {
        for (DominantTrack track : values()) {
            if (track.code.equals(code)) {
                return track;
            }
        }
        throw new IllegalArgumentException("Unknown DominantTrack code: " + code);
    }
}