# WIOM v2.0 Naming Convention Standards

**Purpose:** Ensure consistent naming across all generated build specs
**Status:** Binding for all v2.0 OS systems
**Enforcement:** Auto-generation templates use these standards

---

## **§1 STATE NAMING STANDARDS**

### **Common State Categories**
| **Category** | **Standard States** | **Usage** |
|--------------|-------------------|-----------|
| **Quality/Compliance** | `COMPLIANT`, `AT_RISK`, `NON_COMPLIANT`, `RECOVERING` | Quality assessment states |
| **Lifecycle** | `PENDING`, `ACTIVE`, `PAUSED`, `TERMINATED` | Entity lifecycle states |
| **Processing** | `QUEUED`, `PROCESSING`, `COMPLETED`, `FAILED` | Operation states |
| **Authorization** | `AUTHORIZED`, `RESTRICTED`, `SUSPENDED`, `BLOCKED` | Access control states |
| **Financial** | `PENDING`, `AUTHORIZED`, `SETTLED`, `FAILED`, `REVERSED` | Financial transaction states |

### **State Naming Rules**
```
1. Use SCREAMING_SNAKE_CASE
2. Use present participle for temporary states: PROCESSING, RECOVERING
3. Use past participle for completed states: COMPLETED, TERMINATED
4. Use adjectives for status states: COMPLIANT, ACTIVE, RESTRICTED
5. Maximum 3 words per state name
6. Common prefixes: NON_ (negation), PRE_ (preliminary), POST_ (after)
```

### **Standard State Machines by Domain**
```
QUALITY_ASSESSMENT: COMPLIANT → AT_RISK → NON_COMPLIANT → RECOVERING → COMPLIANT
ENTITY_LIFECYCLE: PENDING → ACTIVE → PAUSED → TERMINATED
FINANCIAL_TRANSACTION: PENDING → AUTHORIZED → SETTLED → COMPLETED
ENFORCEMENT_POSTURE: COMPLIANT → RESTRICTED → SUSPENDED → TERMINATED
PROCESSING_WORKFLOW: QUEUED → PROCESSING → COMPLETED → FAILED
```

---

## **§2 EVENT NAMING STANDARDS**

### **Event Type Suffixes**
| **Suffix** | **Purpose** | **Example** |
|------------|-------------|-------------|
| `_CREATED` | Entity creation | `CSP_PROFILE_CREATED` |
| `_UPDATED` | State/attribute change | `ENFORCEMENT_POSTURE_UPDATED` |
| `_TRIGGERED` | Action initiation | `CONSEQUENCE_TRIGGERED` |
| `_COMPLETED` | Process completion | `SETTLEMENT_COMPLETED` |
| `_FAILED` | Process failure | `PAYMENT_AUTHORIZATION_FAILED` |
| `_REQUESTED` | Request/demand | `CAPABILITY_RESET_REQUESTED` |
| `_CONFIRMED` | Confirmation/acknowledgment | `DELIVERY_CONFIRMED` |

### **Event Naming Rules**
```
1. Format: {ENTITY}_{ACTION}_{SUFFIX}
2. Use SCREAMING_SNAKE_CASE
3. Entity first, then action, then suffix
4. Maximum 4 words total
5. No abbreviations except standard: CSP, SLA, P36, FPV
```

### **Standard Event Categories**
```
AUTHORITY_DELEGATION: {SOURCE}_AUTHORITY_DELEGATED_TO_{TARGET}
TRUTH_SIGNALS: {ENTITY}_{TRUTH_TYPE}_UPDATED
CONSEQUENCE_TRIGGERS: {CONSEQUENCE_TYPE}_TRIGGERED
BOUNDARY_VIOLATIONS: {BOUNDARY_TYPE}_VIOLATION_DETECTED
COORDINATION_SIGNALS: {PROCESS}_COORDINATION_REQUESTED
```

---

## **§3 API NAMING STANDARDS**

### **Endpoint Patterns**
```
Authority Consumption: POST /{service}/consume/{authority-type}
Authority Delegation: POST /{service}/emit/{delegation-type}
State Management: GET/PUT /{service}/state/{entity-id}
Truth Provision: GET /{service}/truth/{truth-type}
Coordination: POST /{service}/coordinate/{coordination-type}
```

### **Parameter Naming**
```
Entity IDs: {entity}_id (csp_id, connection_id, zone_id)
Authority Sources: authority_source, source_system
Timestamps: {action}_timestamp (created_timestamp, updated_timestamp)
States: {domain}_state (quality_state, lifecycle_state)
Constraints: {constraint}_boundary (authority_boundary, resource_boundary)
```

---

## **§4 DATABASE NAMING STANDARDS**

### **Table Naming**
```
Pattern: {domain}_{purpose}
Examples: enforcement_posture, quality_assessments, payment_transactions
Rules:
- Singular domain, plural for data collections
- Snake_case only
- Maximum 3 words
```

### **Column Naming**
```
Primary Keys: id (BIGINT AUTO_INCREMENT)
Foreign Keys: {table}_id (csp_id, connection_id)
Timestamps: created_at, updated_at, {action}_at
States: {domain}_state (enforcement_state, payment_state)
JSON Fields: {purpose}_data (metadata, configuration_data)
Constraints: {constraint}_check (authority_check, boundary_check)
```

---

## **§5 CLASS/METHOD NAMING STANDARDS**

### **Class Naming (PascalCase)**
```
Authority Consumers: {Source}TruthConsumer (QualityTruthConsumer)
Authority Delegators: {Target}DelegationEmitter (CompensationTriggerEmitter)
State Machines: {Domain}StateMachine (EnforcementPostureStateMachine)
Coordinators: {Process}Coordinator (ConsequenceCoordinator)
Verifiers: {Domain}BoundaryVerifier (AuthorityBoundaryVerifier)
```

### **Method Naming (snake_case)**
```
Authority Consumption: consume_{source}_truth (consume_quality_truth)
Authority Delegation: emit_{target}_signal (emit_compensation_trigger)
Boundary Verification: verify_{boundary}_compliance (verify_authority_compliance)
State Transitions: transition_to_{state} (transition_to_suspended)
Coordination: coordinate_{process} (coordinate_multi_system_consequences)
```

---

## **§6 AUTHORITY-SPECIFIC NAMING**

### **Authority Level Prefixes**
```
Level 1 (Regulatory): REGULATORY_, COMPLIANCE_, SAFETY_
Level 2 (Truth): TRUTH_, CANONICAL_, AUTHORITATIVE_
Level 3 (Resource): RESOURCE_, CAPACITY_, CONSTRAINT_
Level 4 (Business): BUSINESS_, OPERATIONAL_, TRANSACTIONAL_
Level 5 (Coordination): COORDINATION_, ORCHESTRATION_, LIFECYCLE_
```

### **Authority Boundary Indicators**
```
Authority Consumption: CONSUMES_{AUTHORITY}_FROM_{SOURCE}
Authority Delegation: DELEGATES_{AUTHORITY}_TO_{TARGET}
Authority Violations: {BOUNDARY}_AUTHORITY_VIOLATION
Precedence Rules: {HIGHER_LEVEL}_OVERRIDES_{LOWER_LEVEL}
```

---

## **§7 STEP 3 CONFLICT RESOLUTION NAMING**

### **Conflict Types**
```
TIMING_CONFLICT: {PROCESS}_TIMING_VS_{PROCESS}_TIMING
AUTHORITY_CONFLICT: {SOURCE}_AUTHORITY_VS_{TARGET}_AUTHORITY
PRECEDENCE_CONFLICT: {LEVEL}_PRECEDENCE_VS_{LEVEL}_PRECEDENCE
RESOURCE_CONFLICT: {RESOURCE}_CONSTRAINT_VS_{DEMAND}_REQUIREMENT
```

### **Resolution Patterns**
```
PRECEDENCE_RESOLUTION: {HIGHER}_PRECEDENCE_OVER_{LOWER}
COORDINATION_RESOLUTION: {PROCESS}_COORDINATION_WITH_{STAKEHOLDER}
CONSTRAINT_RESOLUTION: {CONSTRAINT}_BOUNDARY_ENFORCEMENT
TIMING_RESOLUTION: {DEADLINE}_FORCES_{PROCESS}_COMPLETION
```

---

## **§8 GENERATION ENFORCEMENT**

### **Template Variables**
```python
# Standard naming enforced in generation templates
STATE_PATTERN = "{DOMAIN}_{STATUS}"  # ENFORCEMENT_RESTRICTED
EVENT_PATTERN = "{ENTITY}_{ACTION}_{SUFFIX}"  # CSP_POSTURE_UPDATED
API_PATTERN = "/{service}/{action}/{target}"  # /enforcement/emit/consequence-triggers
TABLE_PATTERN = "{domain}_{purpose}"  # enforcement_posture
COLUMN_PATTERN = "{purpose}_{type}"  # authority_source
```

### **Validation Rules**
```python
# Auto-generation validation
def validate_naming_compliance(generated_spec):
    violations = []

    # Validate state names
    for state in generated_spec.states:
        if not matches_state_pattern(state):
            violations.append(f"State {state} violates naming standard")

    # Validate event names
    for event in generated_spec.events:
        if not matches_event_pattern(event):
            violations.append(f"Event {event} violates naming standard")

    return violations
```

---

## **ENFORCEMENT IN BUILD SPEC GENERATION**

This standard will be **automatically enforced** when generating Enhanced Build Specs from OS Definitions. Any OS Definition that uses non-standard naming will be automatically converted to standard naming during generation.

**Example Conversion:**
```
OS Definition Input: "quality_degraded" state
Build Spec Output: "NON_COMPLIANT" state (standardized)

OS Definition Input: "qualitySignal" event
Build Spec Output: "QUALITY_ASSESSMENT_UPDATED" event (standardized)
```

**Cross-service consistency guaranteed through generation-time standardization.**