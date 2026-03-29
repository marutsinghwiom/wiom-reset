-- Enum Lookup Table Data Seeding
-- Authority: ES Build Spec v1.1 §3.1 States + §3.3 State Store Schema
-- Pattern: CLAUDE.md v2.0 § Enum Storage Patterns
-- Rule: Enum values must exactly match upstream ESR/SPR/OS definitions

-- Performance State Types (From ES Build Spec v1.1 §3.1)
INSERT INTO performance_state_types (code, display_name, description, sort_order) VALUES
('CLEAR', 'Clear', 'No enforcement posture. Good standing. Default state.', 1),
('PATTERN_WATCH', 'Pattern Watch', 'Monitoring mode. No consequences. Internal only - not visible to CSP (P8 role-appropriate visibility).', 2),
('RESTRICTED', 'Restricted', 'Active consequence posture. Triggers routing taper and bonus pause downstream. Visible to CSP.', 3),
('PRE_EXIT', 'Pre-Exit', 'Exit OS B1 viability assessment. Requires CI_EXIT_RECOMMENDED (INV-ENF-15). Internal to Enforcement - Exit OS owns communication to CSP.', 4);

-- Integrity State Types (From ES Build Spec v1.1 §3.1)
INSERT INTO integrity_state_types (code, display_name, description, sort_order) VALUES
('FPV_CLEAR', 'FPV Clear', 'No active integrity investigation. Default state.', 1),
('FPV_FLAGGED', 'FPV Flagged', 'Integrity event detected per EVS. Investigation active. Immediate trigger (bypasses P15).', 2),
('FPV_SUSPENDED', 'FPV Suspended', 'Full operational suspension. CSP cannot receive new connections. Existing maintained.', 3),
('FPV_TERMINATED', 'FPV Terminated', 'Permanent exit from network. Irreversible (INV-ENF-08). Triggers B2 exit. TERMINAL STATE.', 4);

-- Resolved Posture Types (From ES Build Spec v1.1 §3.1 - Cross-service)
INSERT INTO resolved_posture_types (code, display_name, description, sort_order) VALUES
('ACTIVE', 'Active', 'performance_state = CLEAR or PATTERN_WATCH AND integrity_state = FPV_CLEAR', 1),
('RESTRICTED', 'Restricted', 'integrity_state = FPV_FLAGGED (any performance state) OR performance_state = RESTRICTED or PRE_EXIT AND integrity_state = FPV_CLEAR', 2),
('SUSPENDED', 'Suspended', 'integrity_state = FPV_SUSPENDED (overrides any performance state per INV-ENF-09)', 3),
('TERMINATED', 'Terminated', 'integrity_state = FPV_TERMINATED (overrides any performance state per INV-ENF-09)', 4);

-- Dominant Track Types (From ES Build Spec v1.1 §3.3 - Cross-service)
INSERT INTO dominant_track_types (code, display_name, description, sort_order) VALUES
('PERFORMANCE', 'Performance', 'Performance track is driving the resolved posture', 1),
('INTEGRITY', 'Integrity', 'Integrity track is driving the resolved posture', 2);

-- FPV Type (From ES Build Spec v1.1 §3.3 - matches OS §4.1)
INSERT INTO fpv_type_types (code, display_name, description, sort_order) VALUES
('DEVICE_DAMAGE', 'Device Damage', 'Physical damage to customer devices under CSP custody', 1),
('DISINTERMEDIATION', 'Disintermediation', 'Attempts to bypass platform controls or establish direct customer relationships', 2),
('FRAUD', 'Fraud', 'Fraudulent billing, identity theft, or misrepresentation of services', 3),
('SAFETY', 'Safety', 'Violation of safety protocols that could endanger customers or property', 4),
('DATA_MISUSE', 'Data Misuse', 'Unauthorized access, sharing, or misuse of customer data', 5);

-- FPV Severity Types (From ES Build Spec v1.1 §3.3)
INSERT INTO fpv_severity_types (code, display_name, description, sort_order) VALUES
('WARNING', 'Warning', 'Low severity integrity concern requiring monitoring', 1),
('SERIOUS', 'Serious', 'Moderate severity requiring active investigation', 2),
('CRITICAL', 'Critical', 'High severity requiring immediate action or termination per EVS §4', 3);

-- FPV Appeal Status Types (From ES Build Spec v1.1 §3.3)
INSERT INTO fpv_appeal_status_types (code, display_name, description, sort_order) VALUES
('NONE', 'None', 'No appeal submitted. Default state.', 1),
('PENDING', 'Pending', 'Appeal submitted and under review', 2),
('UPHELD', 'Upheld', 'Appeal denied, original determination stands', 3),
('REVERSED', 'Reversed', 'Appeal accepted, original determination reversed', 4);

-- Update trigger for enum lookup tables
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ language 'plpgsql';

-- Add update triggers to all enum lookup tables
CREATE TRIGGER update_performance_state_types_updated_at
    BEFORE UPDATE ON performance_state_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_integrity_state_types_updated_at
    BEFORE UPDATE ON integrity_state_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_resolved_posture_types_updated_at
    BEFORE UPDATE ON resolved_posture_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_dominant_track_types_updated_at
    BEFORE UPDATE ON dominant_track_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_fpv_type_types_updated_at
    BEFORE UPDATE ON fpv_type_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_fpv_severity_types_updated_at
    BEFORE UPDATE ON fpv_severity_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_fpv_appeal_status_types_updated_at
    BEFORE UPDATE ON fpv_appeal_status_types
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();