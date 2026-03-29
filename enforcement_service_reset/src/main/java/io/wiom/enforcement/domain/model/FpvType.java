package io.wiom.enforcement.domain.model;

/**
 * FPV damage classification per OS §4.1
 *
 * From ES Build Spec v1.1 §3.3 State Store Schema
 * Pattern: CLAUDE.md v2.0 § Enum Storage Patterns - mirrors lookup table structure
 * Authority: Enum values defined upstream (ES Build Spec, matches OS §4.1)
 */
public enum FpvType {
    /**
     * Physical damage to customer devices under CSP custody
     */
    DEVICE_DAMAGE("DEVICE_DAMAGE", "Device Damage"),

    /**
     * Attempts to bypass platform controls or establish direct customer relationships
     */
    DISINTERMEDIATION("DISINTERMEDIATION", "Disintermediation"),

    /**
     * Fraudulent billing, identity theft, or misrepresentation of services
     */
    FRAUD("FRAUD", "Fraud"),

    /**
     * Violation of safety protocols that could endanger customers or property
     */
    SAFETY("SAFETY", "Safety"),

    /**
     * Unauthorized access, sharing, or misuse of customer data
     */
    DATA_MISUSE("DATA_MISUSE", "Data Misuse");

    private final String code;
    private final String displayName;

    FpvType(String code, String displayName) {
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
    public static FpvType fromCode(String code) {
        for (FpvType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown FpvType code: " + code);
    }
}