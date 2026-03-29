-- Enforcement Service Database Schema
-- From ES Build Spec v1.1 §3.3 State Store Schema + CLAUDE.md v2.0 Enum Storage Patterns
-- Exact fields as specified - no additions allowed per Agent Rule

-- Enum lookup tables per CLAUDE.md v2.0 § Enum Storage Patterns
-- Rule: Cross-service enums and complex enums (>3 values) must use lookup tables

-- Performance State Types (4 values - must use lookup table)
CREATE TABLE performance_state_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- Integrity State Types (4 values - must use lookup table)
CREATE TABLE integrity_state_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- Resolved Posture Types (4 values, cross-service - must use lookup table)
CREATE TABLE resolved_posture_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- Dominant Track Types (2 values, cross-service - must use lookup table)
CREATE TABLE dominant_track_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- FPV Type (5 values - must use lookup table)
CREATE TABLE fpv_type_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- FPV Severity Types (3 values - using lookup table for consistency)
CREATE TABLE fpv_severity_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- FPV Appeal Status Types (4 values - must use lookup table)
CREATE TABLE fpv_appeal_status_types (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    sort_order INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- Primary table: enforcement_postures (One row per CSP)
CREATE TABLE enforcement_postures (
    -- Primary key. One row per CSP. Required, immutable.
    csp_id UUID NOT NULL PRIMARY KEY,

    -- Current performance track state. Default: CLEAR. Required, mutable.
    performance_state_code VARCHAR(50) NOT NULL DEFAULT 'CLEAR',

    -- Current integrity track state. Default: FPV_CLEAR. Required, mutable.
    integrity_state_code VARCHAR(50) NOT NULL DEFAULT 'FPV_CLEAR',

    -- Derived outward posture after precedence resolution. Default: ACTIVE. Required, mutable.
    resolved_posture_code VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',

    -- Which track is driving the resolved posture. Default: PERFORMANCE. Required, mutable.
    dominant_track_code VARCHAR(50) NOT NULL DEFAULT 'PERFORMANCE',

    -- Counter for E02/E03 thresholds. Resets on COMPLIANT. Freezes on RECOVERY. Default: 0. Required, mutable.
    consecutive_non_compliant_windows INTEGER NOT NULL DEFAULT 0,

    -- The window count at which RESTRICTED was entered. Used to calculate E03 additional windows for PT-4. Optional, mutable.
    restricted_entry_window INTEGER,

    -- True when QUAL_STATE_RECOVERY is active. Blocks escalation. Default: false. Required, mutable.
    recovery_hold BOOLEAN NOT NULL DEFAULT FALSE,

    -- Advisory eligibility flag for PRE_EXIT. Set to true by CI_EXIT_RECOMMENDED. Default: false. Required, mutable.
    ci_exit_recommended BOOLEAN NOT NULL DEFAULT FALSE,

    -- True when CAPABILITY_RESET_TRIGGERED emitted and CI lifecycle not yet completed. Default: false. Required, mutable.
    ci_intervention_active BOOLEAN NOT NULL DEFAULT FALSE,

    -- Most recent EVALUATION_CYCLE_CLOSED cycle_id processed. For idempotency. Optional, mutable.
    last_evaluation_cycle_id VARCHAR(255),

    -- Current FPV investigation reference (set when FPV_FLAGGED entered). Optional, mutable.
    fpv_event_id UUID,

    -- FPV damage classification per OS §4.1. Optional, mutable.
    fpv_type_code VARCHAR(50),

    -- FPV severity level. Optional, mutable.
    fpv_severity_code VARCHAR(50),

    -- Timestamp when FPV_FLAGGED entered. For P08/P162 timer calculations. Optional, mutable.
    fpv_flagged_at TIMESTAMP WITH TIME ZONE,

    -- EVS audit package reference for confirmed violations. Optional, mutable.
    fpv_determination_id UUID,

    -- Appeal lifecycle state. Default: NONE. Optional, mutable.
    fpv_appeal_status_code VARCHAR(50) DEFAULT 'NONE',

    -- When appeal was submitted. For P163 timer calculation. Optional, mutable.
    fpv_appeal_submitted_at TIMESTAMP WITH TIME ZONE,

    -- Previous performance state for audit trail. Optional, mutable.
    previous_performance_state_code VARCHAR(50),

    -- Previous integrity state for audit trail. Optional, mutable.
    previous_integrity_state_code VARCHAR(50),

    -- Previous resolved posture for delta detection at emission time. Optional, mutable.
    previous_resolved_posture_code VARCHAR(50),

    -- Machine-readable reason for current posture. Optional, mutable.
    reason_code VARCHAR(255),

    -- Audit timestamps
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    -- Foreign key constraints per CLAUDE.md v2.0 enum pattern
    FOREIGN KEY (performance_state_code) REFERENCES performance_state_types(code),
    FOREIGN KEY (integrity_state_code) REFERENCES integrity_state_types(code),
    FOREIGN KEY (resolved_posture_code) REFERENCES resolved_posture_types(code),
    FOREIGN KEY (dominant_track_code) REFERENCES dominant_track_types(code),
    FOREIGN KEY (fpv_type_code) REFERENCES fpv_type_types(code),
    FOREIGN KEY (fpv_severity_code) REFERENCES fpv_severity_types(code),
    FOREIGN KEY (fpv_appeal_status_code) REFERENCES fpv_appeal_status_types(code),
    FOREIGN KEY (previous_performance_state_code) REFERENCES performance_state_types(code),
    FOREIGN KEY (previous_integrity_state_code) REFERENCES integrity_state_types(code),
    FOREIGN KEY (previous_resolved_posture_code) REFERENCES resolved_posture_types(code)
);

-- Indexes for timer queries (from repository methods)
CREATE INDEX idx_enforcement_postures_fpv_flagged_timeout
    ON enforcement_postures (integrity_state_code, fpv_flagged_at)
    WHERE integrity_state_code = 'FPV_FLAGGED';

CREATE INDEX idx_enforcement_postures_fpv_appeal_timeout
    ON enforcement_postures (fpv_appeal_status_code, fpv_appeal_submitted_at)
    WHERE fpv_appeal_status_code = 'PENDING';

CREATE INDEX idx_enforcement_postures_integrity_state
    ON enforcement_postures (integrity_state_code);

-- Additional table: enforcement_tracks (for evidence storage and audit)
-- Referenced in build spec for storing integrity evidence patterns
CREATE TABLE enforcement_tracks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL REFERENCES enforcement_postures(csp_id),
    evidence_type VARCHAR(100) NOT NULL,
    evidence_source VARCHAR(100) NOT NULL, -- e.g., 'TELEMETRY_RELIABILITY_BREACH', 'DECLINE_PATTERN'
    evidence_data JSONB NOT NULL,
    vio_type VARCHAR(20), -- VIO-01 through VIO-09 mapping
    tier VARCHAR(10), -- 'TIER_A' or 'TIER_B' per EVS
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_enforcement_tracks_csp_id ON enforcement_tracks (csp_id);
CREATE INDEX idx_enforcement_tracks_evidence_type ON enforcement_tracks (evidence_type);

-- Additional table: enforcement_audit (for comprehensive audit trail)
CREATE TABLE enforcement_audit (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    old_state JSONB,
    new_state JSONB,
    trigger_event VARCHAR(100),
    reason_code VARCHAR(255),
    metadata JSONB,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_enforcement_audit_csp_id ON enforcement_audit (csp_id);
CREATE INDEX idx_enforcement_audit_created_at ON enforcement_audit (created_at);

-- Event publication tables (Spring Modulith)
-- These are managed by Spring Modulith but we ensure they exist
CREATE TABLE IF NOT EXISTS event_publication (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(255) NOT NULL,
    listener_id VARCHAR(255) NOT NULL,
    publication_date TIMESTAMP WITH TIME ZONE NOT NULL,
    serialized_event TEXT NOT NULL,
    completion_date TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_event_publication_completion_date
    ON event_publication (completion_date);

CREATE INDEX IF NOT EXISTS idx_event_publication_publication_date
    ON event_publication (publication_date);

-- Processed events table (for idempotency)
CREATE TABLE processed_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL UNIQUE,
    event_type VARCHAR(255) NOT NULL,
    csp_id UUID,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    handler VARCHAR(255) NOT NULL,
    outcome VARCHAR(50) NOT NULL DEFAULT 'SUCCESS'
);

CREATE INDEX idx_processed_events_event_id ON processed_events (event_id);
CREATE INDEX idx_processed_events_csp_id ON processed_events (csp_id);

-- Update trigger for updated_at timestamp
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ language 'plpgsql';

CREATE TRIGGER update_enforcement_postures_updated_at
    BEFORE UPDATE ON enforcement_postures
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();