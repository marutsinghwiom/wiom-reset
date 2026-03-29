# NEW OS TEMPLATE v1.0 - Minimal Definition

**Purpose:** Template for creating new OS systems with minimal documentation overhead
**Approach:** Single definition → Generated Enhanced Build Spec
**Status:** Template for new OS creation

---

## **§1 OS IDENTIFICATION**

### **Basic Information**
```
OS Name: [New OS Name]
Authority Level: [1-5] ([Regulatory/Truth/Resource/Business/Coordination])
Service Name: [Service Abbreviation]
Service Full Name: [Full Service Name]
Primary Entity Scope: [connection/csp/zone/system]
```

### **Core Authority Statement**
```
EXCLUSIVE AUTHORITY: [What this OS uniquely controls]
NEVER DOES: [What this OS must never touch - authority boundaries]
ONE-LINE AUTHORITY: [Single sentence describing authority]
```

**Example:**
```
OS Name: Notification OS
Authority Level: Level 4 (Business Logic Authority)
Service Name: NS
Service Full Name: Notification Service
Primary Entity Scope: notification

EXCLUSIVE AUTHORITY: Customer notification delivery and channel management
NEVER DOES: Message content determination (upstream responsibility), delivery confirmation tracking (downstream responsibility)
ONE-LINE AUTHORITY: Notification OS manages how messages reach customers, not what messages say.
```

---

## **§2 AUTHORITY INTERACTIONS**

### **Authority Consumed (Inputs)**
```
FROM [Source OS]: [What authority/truth this OS consumes]
HANDOFF CONTENT: [What information is received]
CONSUMPTION RULE: [How this OS must use the input]
BOUNDARY RESPECT: [What this OS cannot determine independently]
```

### **Authority Delegated (Outputs)**
```
TO [Target OS]: [What authority this OS provides]
HANDOFF CONTENT: [What information is provided]
LIMITATION: [What authority is NOT granted]
DEPENDENCY: [How target depends on this OS]
```

**Example:**
```
AUTHORITY CONSUMED:
FROM Quality OS: SLA state truth for notification priority determination
HANDOFF CONTENT: Quality composite states, service stability indicators
CONSUMPTION RULE: Notification priority based solely on Quality truth
BOUNDARY RESPECT: Never independently assess service quality

FROM Customer Profile OS: Customer contact preferences and channel availability
HANDOFF CONTENT: Contact preferences, channel opt-outs, delivery restrictions
CONSUMPTION RULE: Respect customer preferences without modification
BOUNDARY RESPECT: Never determine customer preferences independently

AUTHORITY DELEGATED:
TO Delivery Channel OS: Notification delivery execution requirements
HANDOFF CONTENT: Formatted notifications, channel selection, priority levels
LIMITATION: Delivery management only - no delivery execution authority
DEPENDENCY: Delivery Channel executes notifications determined by Notification OS

TO Audit OS: Notification attempt records and outcome tracking
HANDOFF CONTENT: Notification logs, delivery attempts, customer interaction records
LIMITATION: Audit trails only - no audit analysis authority
DEPENDENCY: Audit OS consumes notification history for compliance tracking
```

---

## **§3 CONFLICT RESOLUTION DESIGN**

### **Step 3 Embedded Resolutions**
```
CONFLICT: [Description of authority conflict with other systems]
RESOLUTION: [Precedence rule or coordination pattern]
IMPLEMENTATION: [How the resolution works in practice]
PRECEDENCE: [Authority level precedence explanation]
```

**Example:**
```
CONFLICT: Customer preference vs regulatory notification requirements
RESOLUTION: Regulatory precedence + customer preference accommodation
IMPLEMENTATION:
- Regulatory notifications always delivered regardless of opt-out preferences
- Non-regulatory notifications respect customer channel preferences
- Customer informed when regulatory override occurs
PRECEDENCE: Level 1 (Regulatory) overrides Level 4 (Customer preferences)

CONFLICT: Notification timing vs system maintenance windows
RESOLUTION: System availability precedence + notification queuing
IMPLEMENTATION:
- Critical notifications delivered during maintenance (bypass queuing)
- Non-critical notifications queued for post-maintenance delivery
- Queue capacity management prevents notification loss
PRECEDENCE: Level 3 (System availability) influences Level 4 (Notification timing)
```

---

## **§4 STATE MACHINE DEFINITION**

### **Core States**
```
STATES: {[State1], [State2], [State3], [State4]}
TRANSITIONS: [What triggers state changes]
BUSINESS RULES: [Constraints on state transitions]
```

**Example:**
```
STATES: {PENDING, PRIORITIZED, DELIVERED, FAILED}
TRANSITIONS:
- PENDING → PRIORITIZED (quality truth + customer preferences processed)
- PRIORITIZED → DELIVERED (delivery channel confirmation received)
- PRIORITIZED → FAILED (delivery channel rejection or timeout)
- FAILED → PENDING (retry logic for recoverable failures)

BUSINESS RULES:
- No notification bypasses prioritization (quality + preference processing mandatory)
- Regulatory notifications cannot transition to FAILED without escalation
- Customer opt-out only affects non-regulatory notification prioritization
```

---

## **§5 INTEGRATION PATTERNS**

### **Authority Consumption Patterns**
```python
# REQUIRED PATTERN: Authority-respecting consumption
def consume_[source]_authority(self, input_signals):
    # Validate authority source
    if not self.validate_authority_source(input_signals, expected_source="[SOURCE_OS]"):
        raise AuthorityViolation("[Authority validation message]")

    # Process within authority boundaries
    return self.process_within_boundaries(input_signals)
```

### **Authority Delegation Patterns**
```python
# REQUIRED PATTERN: Limited authority delegation
def delegate_to_[target](self, delegation_content):
    # Enforce delegation limitations
    if self.exceeds_delegation_authority(delegation_content):
        raise AuthorityViolation("[Delegation limitation message]")

    # Emit delegation with constraints
    return self.emit_constrained_delegation(delegation_content, target="[TARGET_OS]")
```

**Example:**
```python
# Authority consumption from Quality OS
def consume_quality_truth(self, quality_signals):
    if not self.validate_authority_source(quality_signals, expected_source="QUALITY_OS"):
        raise AuthorityViolation("Notification priority requires Quality OS truth only")

    return self.determine_notification_priority(quality_signals)

# Authority delegation to Delivery Channel OS
def delegate_to_delivery_channel(self, notification_request):
    if self.attempts_delivery_execution(notification_request):
        raise AuthorityViolation("Notification OS determines delivery requirements, cannot execute delivery")

    return self.emit_constrained_delegation(notification_request, target="DELIVERY_CHANNEL_OS")
```

---

## **§6 SUCCESS CRITERIA**

### **Authority Compliance Metrics**
```
- 100% of [input] based on [source OS] truth (no independent [determination type])
- 100% of [output] respects [authority boundary] (no [violation type])
- 100% of [conflict resolution] follows [precedence rule]
```

### **Integration Chain Verification**
```
- [Source] → [This OS] → [Target] chain integrity maintained
- All [conflict type] conflicts resolve per Step 3 protocols
- All [authority type] determinations traceable through proper chains
```

**Example:**
```
Authority Compliance Metrics:
- 100% of notification prioritization based on Quality OS truth (no independent quality assessment)
- 100% of delivery delegation respects channel authority boundaries (no delivery execution)
- 100% of regulatory vs preference conflicts follow regulatory precedence

Integration Chain Verification:
- Quality → Notification → Delivery Channel chain integrity maintained
- All regulatory vs preference conflicts resolve per precedence protocols
- All notification priority determinations traceable through Quality truth chain
```

---

## **GENERATION TARGETS**

When this definition is complete, it can generate:

### **Enhanced Build Spec Sections:**
- **§1 Service Overview** ← From §1 OS Identification
- **§2 Authority Compliance** ← From §1 Authority boundaries + §2 Interactions
- **§3 Business Logic** ← From §4 State Machine + §3 Conflict Resolutions
- **§4 API Specifications** ← From §5 Integration Patterns + §2 Authority handoffs
- **§5 Database Schema** ← From §4 State Machine + primary entity scope
- **§6 Event Definitions** ← From §2 Authority interactions (consumed/emitted events)
- **§7 Integration Requirements** ← From §5 Integration Patterns + §2 Interactions
- **§8 Testing & Verification** ← From §6 Success Criteria + authority compliance

### **RA Service Registry Entry:**
- Service name, abbreviation, authority description
- OS version reference and governing OS mapping

---

**This template enables single-document OS definition → complete Enhanced Build Spec generation.**