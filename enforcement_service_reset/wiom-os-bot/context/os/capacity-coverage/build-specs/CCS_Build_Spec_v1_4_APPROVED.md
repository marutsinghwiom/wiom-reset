# Service Build Spec — Capacity & Coverage Service (CCS)
**Version:** v1.4
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Capacity & Coverage Service (CCS) |
| OS document + version | CC OS v1.4 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| RR version | RR v1.10 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `capacity-svc` |
| System designer | Mukul (author) |
| Open issue IDs referenced | OI-CCS-01, OI-CCS-02, OI-CCS-06 (OI-CCS-03 RESOLVED v1.1, OI-CCS-04 RESOLVED v1.2, OI-CCS-05 RESOLVED v1.2, OI-CCS-07 RESOLVED v1.3, OI-CCS-08 RESOLVED v1.4) |
| Approved by (architecture gate) | Satyam -- approved March 24, 2026 |

> **BUILD SEQUENCING:** CCS is Tier 2 (consumes CLS events). CLS ESR contracts are locked. CCS also consumes DAS, QS, and XS events -- all ESR contracts are locked. CCS can start build immediately.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag -- not invent behavior to fill the gap.

> **PENDING AMENDMENT STOP RULE:** If any OS amendment referenced in this spec has status PENDING or DRAFT, the agent must treat the affected section as blocked. Do not generate code for blocked sections. Flag the amendment ID and wait for lock confirmation.

---

## S0 -- Single Responsibility Statement

**This service is responsible for:**

The authoritative supply topology of the Wiom platform across two structural domains: (1) **Topology** -- zone definitions, boundaries, zone classification (ZC-A/B/C), CSP-zone eligibility authorization/suspension/revocation, and cross-zone routing directives; (2) **Calibration** -- dynamic P46 capacity cap expansion/contraction per CSP per zone, effective coverage computation (declared vs outcome-derived), redundancy assessment, over-cap breach tracking with forced stop, alternate availability computation for Exit OS, and structural supply pressure signaling. CCS manages zone state (PROPOSED/ACTIVE/RESTRUCTURING/RETIRING/RETIRED/SUPPLY_CONSTRAINED/ZONE_INACTIVE), CSP-zone eligibility state (PENDING/AUTHORIZED/SUSPENDED/REVOKED), capacity cap state (initial/expansion/contraction/freeze/reset), and redundancy state (REDUNDANT/CONCENTRATED/SINGLE_CSP/NO_SUPPLY). CCS emits 20 canonical events consumed primarily by DAS and XS.

**This service is NOT responsible for:**

- Routing or allocating connections (DAS sole authority)
- Redistributing demand across CSPs (DAS sole authority)
- Evaluating service quality or SLA thresholds (Quality OS)
- Executing enforcement actions (Enforcement OS)
- Determining compensation (Compensation OS)
- Owning connection lifecycle states (CLS)
- Determining exit state or risk overlay (Exit OS)
- Deciding whether to enter new markets or recruit new CSPs (Strategy layer)
- Prioritizing commercial expansion (Strategy layer)
- Managing devices or device custody (ACS)
- Customer recharge entitlement (CAES/CAEO)
- Executing supply actions (CCS signals supply need via ZONE_SUPPLY_ACTION_REQUIRED; execution is outside CCS boundary)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it -- do not expand scope.

---

## S1 -- Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform -- follow the exact pattern specified per invariant row.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-CCO-01 | Every serviceable address maps to exactly one active zone. No overlap. No orphan addresses. | `guardZoneUniqueness()` | Called before every zone creation/modification. Validates no polygon overlap with existing ACTIVE zones. | (A) reject locally -- return 400 + LOG_ZONE_OVERLAP_VIOLATION. |
| INV-CCO-02 | Zone definitions are versioned. Every version change logged. | `guardZoneVersioning()` | Called on every zone definition write. zone_version must increment. Audit row created atomically. | (A) reject locally -- return 422 + LOG_VERSION_SEQUENCE_VIOLATION. |
| INV-CCO-03 | P46 capacity cap is performance-derived and system-set. No self-declaration. No negotiation. No manual override. | `guardCapSystemDerived()` | No external endpoint for cap override. Cap writes only from internal calibration logic. No admin cap-set endpoint exists. | (A) reject locally -- throw `IllegalCapOverrideException`. |
| INV-CCO-04 | Cap expansion requires sustained COMPLIANT performance at >=80% of current cap. No exceptions. | `guardExpansionQualification()` | Called before cap expansion write. Validates P60 consecutive COMPLIANT cycles AND load ratio >= 80%. | (A) reject locally -- LOG_EXPANSION_CRITERIA_NOT_MET. Cap unchanged. |
| INV-CCO-05 | Cap contraction follows pattern-based evaluation (P6). Single bad cycle does not contract. | `guardContractionPattern()` | Called before cap contraction write. Validates P62 consecutive degradation cycles AND load ratio >= P63. | (A) reject locally -- LOG_CONTRACTION_CRITERIA_NOT_MET. Cap unchanged. |
| INV-CCO-06 | Zone Classification governs escalation timing only. Does NOT alter allocation hierarchy, quality precedence, or routing logic. | Structural -- classification writes update P59 multiplier only. No allocation routing fields modified. | Code review gate (S11.5 S-01 through S-06). | Flag during review. |
| INV-CCO-07 | Tier 3 (growth throttle) must exist for ALL zone classifications. ZC-C zones get more time, not exemption. | `guardTier3Universal()` | Tier 3 application logic does not branch on classification. P59 multiplier adjusts timing. | (A) reject locally if Tier 3 path skipped for any classification. |
| INV-CCO-08 | Tier 2 requires structural remediation plan within P66 cycles. Acknowledgment without action is non-compliant. STRUCTURAL_NON_COMPLIANCE emitted if deadline exceeded. Submission of a valid plan constitutes acceptance -- no separate acceptance step. | `guardRemediationDeadline()` | Scheduled job checks all ZONE_REDUNDANCY_CRITICAL entries. If current_cycle - tier2_trigger_cycle > P66 AND remediation_plan_accepted = false AND redundancy_state is NOT REDUNDANT, emit STRUCTURAL_NON_COMPLIANCE. If redundancy_state = REDUNDANT (condition resolved by new CSP onboarding), skip with LOG_TIMER_STALE_SKIP. | (B) publish STRUCTURAL_NON_COMPLIANCE event + LOG_REMEDIATION_DEADLINE_EXCEEDED. |
| INV-CCO-09 | CSP-zone eligibility is structural and revocable. No entitlement through tenure. | `guardEligibilityRevocable()` | Eligibility writes check structural criteria (custody, quality, geographic reach, zone ACTIVE). No tenure check. | (A) reject locally -- LOG_ELIGIBILITY_CRITERIA_NOT_MET. |
| INV-CCO-10 | Zone retirement requires ACTIVE_CONNECTION_COUNT = 0 before RETIRED. | `guardRetirementCount()` | Called before RETIRING -> RETIRED transition. Validates active_connection_count = 0 for zone. | (A) reject locally -- LOG_ZONE_HAS_ACTIVE_CONNECTIONS. Zone stays RETIRING. |
| INV-CCO-11 | Cross-zone directives have explicit validity not exceeding P70. No auto-renewal. Renewal requires new structural assessment ID. | `guardDirectiveValidity()` | Called on directive creation. Validates validity_period <= P70. Validates assessment_id is unique (not reused from prior directive). | (A) reject locally -- return 422 + LOG_DIRECTIVE_VALIDITY_EXCEEDED. |
| INV-CCO-12 | Cap contraction does not trigger reallocation of existing connections. Forward-effective only. | Structural -- contraction writes update cap value only. No reallocation event emitted. | Code review gate. | Flag during review. |
| INV-CCO-13 | This OS does not determine, influence, or optimize allocation decisions. D&A OS is sole allocation authority. | Structural -- no allocation endpoints, no allocation events emitted. | Code review gate (S11.5 S-02, S-03). | Flag during review. |
| INV-CCO-14 | COVERAGE_STATE_ALTERNATE_AVAILABLE is computed from system-verifiable data. No estimation. | `guardCoverageComputation()` | Computation uses only: eligible CSPs (excluding exiting + S1-S5), their P46 caps, and their active connection counts. No estimation, no projection. | (A) reject locally -- throw `CoverageComputationException` if required data missing. |
| INV-CCO-15 | All cap, eligibility, and zone changes logged with full audit trail. | `guardAuditTrail()` | Row-level audit trigger on zones, csp_zone_eligibility, csp_zone_caps tables. Every mutation logged. | Infrastructure -- DB trigger enforces. If audit write fails, transaction rolls back. |
| INV-CCO-16 | Cap contraction cannot push below P65. Two floor-hits in P73 cycles triggers eligibility review. Single hit logged, not actioned. | `guardContractionFloor()` | Called before cap contraction write. If new_cap <= P65, set cap to P65. Check floor_hit_history for second hit within P73. | (B) on second floor-hit: initiate eligibility review + LOG_ELIGIBILITY_REVIEW_INITIATED. Single hit: LOG_CAP_FLOOR_HIT (no action). |
| INV-CCO-17 | No Mutual Alternate Counting. CSPs in exit-active states (S1-S5) must not be counted as alternate supply. | `guardNoMutualAlternate()` | Called in COVERAGE_STATE computation and redundancy assessment. Filters out CSPs with exit_stage IN (S1, S2, S3, S4, S5). | (A) reject computation if filter not applied -- throw `MutualAlternateViolation`. |
| INV-CCO-18 | RETIRING Is Bounded. No zone may remain in RETIRING beyond P_ZONE_RETIRING_MAX. At expiry, state is recomputed. | `guardRetiringDuration()` | Scheduled job checks all RETIRING zones. If duration > P146, trigger full recomputation of effective coverage state. | (B) publish zone state recomputation result + LOG_RETIRING_MAX_EXCEEDED. |
| INV-CCO-19 | Effective Coverage Is Outcome-Derived. D&A must route using effective_coverage, not declared_coverage. Install outcomes are the correction. | `guardEffectiveCoverage()` | Coverage writes come only from outcome-based computation. No declared_coverage write path for effective_coverage field. | Structural -- no admin override for effective_coverage. |

---

## S2 -- Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Write to another service's state store | Domain ownership is absolute. |
| Override or influence allocation decisions | INV-CCO-13. D&A OS is sole allocation authority. CCS emits supply topology facts; DAS consumes them. |
| Emit allocation recommendations or routing preferences | Boundary rule. CCS surfaces structural gaps. Strategy decides how to fill them. |
| Accept manual cap override requests from external callers | INV-CCO-03. P46 is performance-derived and system-set. No negotiation. |
| Set cap based on CSP self-declaration or commercial agreement | INV-CCO-03. All capacity truth is system-derived. |
| Count CSPs in exit-active states (S1-S5) as alternate supply | INV-CCO-17. No mutual alternate counting. |

---

## S2B -- Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly -- it is triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. Every incoming HTTP request verified against Permit.io PDP before controller handles it. |
| Own PostgreSQL instance | Infrastructure | State store (`zones`, `csp_zone_eligibility`, `csp_zone_caps`, `zone_redundancy`, `effective_coverage`, `cross_zone_directives` tables), audit log tables, `event_publication` table, `event_publication_archive` table, `processed_events` table. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. HttpRoutingPublisher validates event payloads at runtime before dispatch. Automatic -- business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. Sub-millisecond against local PDP. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based jobs: remediation_deadline_check (INV-CCO-08), retiring_duration_check (INV-CCO-18), breach_duration_check (over-cap P145), directive_expiry_check (P70), coverage_eval_check (effective coverage computation). |

**Kubernetes name:** `capacity-svc`

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. Spring Modulith outbox + HTTP. |
| Quality OS database or API | CCS receives quality state via consumed events (QUAL_STATE_NON_COMPLIANT, QUAL_STATE_AT_RISK, QUAL_STATE_COMPLIANT). No direct reads. |
| D&A OS database or API | CCS receives DAS signals via consumed events. No direct reads. |
| CLS database or API | CCS receives connection state via consumed events. No direct reads. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## S2C -- Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | ZONE_CREATE | Ops Admin via API Gateway -> POST /capacity/zones | JWT/OAuth. Creates new zone in PROPOSED state. |
| HTTP command (external) | ZONE_ACTIVATE | Ops Admin via API Gateway -> POST /capacity/zones/{id}/activate | JWT/OAuth. PROPOSED -> ACTIVE. |
| HTTP command (external) | ZONE_RETIRE | Ops Admin via API Gateway -> POST /capacity/zones/{id}/retire | JWT/OAuth. ACTIVE -> RETIRING. |
| HTTP command (external) | ZONE_RESTRUCTURE | Ops Admin via API Gateway -> POST /capacity/zones/{id}/restructure | JWT/OAuth. Initiates boundary change. |
| HTTP command (external) | CSP_ZONE_AUTHORIZE | Ops Admin via API Gateway -> POST /capacity/eligibility | JWT/OAuth. Authorizes CSP for zone. |
| HTTP command (external) | CROSS_ZONE_DIRECTIVE_CREATE | Ops Admin via API Gateway -> POST /capacity/directives | JWT/OAuth. Issues cross-zone routing directive. |
| HTTP command (external) | REMEDIATION_PLAN_SUBMIT | Ops Admin via API Gateway -> POST /capacity/remediation-plans | JWT/OAuth. Submits Tier 2 remediation plan. |
| HTTP event dispatch (internal) | CL_CONNECTION_ACTIVATED | CLS -> POST /capacity/connection-activated | ServiceAuthorizationFilter: caller = connection-svc. |
| HTTP event dispatch (internal) | CL_CONNECTION_PAUSED | CLS -> POST /capacity/connection-paused | ServiceAuthorizationFilter: caller = connection-svc. |
| HTTP event dispatch (internal) | CL_DEACTIVATION_INITIATED | CLS -> POST /capacity/deactivation-initiated | ServiceAuthorizationFilter: caller = connection-svc. |
| HTTP event dispatch (internal) | ALLOC_STATE_ROUTING_FAILURE | DAS -> POST /capacity/routing-failure | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | ALLOC_STATE_ZONE_SUPPLY | DAS -> POST /capacity/zone-supply | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | QUAL_STATE_NON_COMPLIANT | QS -> POST /capacity/quality-non-compliant | ServiceAuthorizationFilter: caller = quality-svc. |
| HTTP event dispatch (internal) | QUAL_STATE_AT_RISK | QS -> POST /capacity/quality-at-risk | ServiceAuthorizationFilter: caller = quality-svc. |
| HTTP event dispatch (internal) | QUAL_STATE_COMPLIANT | QS -> POST /capacity/quality-compliant | ServiceAuthorizationFilter: caller = quality-svc. |
| HTTP event dispatch (internal) | EXIT_ABORTED | XS -> POST /capacity/exit-aborted | ServiceAuthorizationFilter: caller = exit-svc. |
| HTTP event dispatch (internal) | EXIT_INITIATED | XS -> POST /capacity/exit-initiated | ServiceAuthorizationFilter: caller = exit-svc. |
| HTTP event dispatch (internal) | EXIT_COMPLETED | XS -> POST /capacity/exit-completed | ServiceAuthorizationFilter: caller = exit-svc. |
| HTTP event dispatch (internal) | SINGLE_PROVIDER_CONTINUITY_ACTIVE | DAS -> POST /capacity/single-provider-continuity-active | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | ZONE_SUPPLY_DEFICIT_SIGNAL | DAS -> POST /capacity/zone-supply-deficit-signal | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | P46_BREACH_BY_CONTINUITY | DAS -> POST /capacity/p46-breach-by-continuity | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | ZONE_PIPELINE_STATUS | NS5 -> POST /capacity/zone-pipeline-status | ServiceAuthorizationFilter: caller = network-svc. Pipeline presence signal for ZONE_INACTIVE guard. |
| Timer | remediation_deadline_check | Internal scheduler | Checks Tier 2 remediation deadlines. |
| Timer | retiring_duration_check | Internal scheduler | Checks RETIRING zone duration limits. |
| Timer | breach_duration_check | Internal scheduler | Checks P46 over-cap breach duration. |
| Timer | directive_expiry_check | Internal scheduler | Checks cross-zone directive expiry. |
| Timer | coverage_eval_check | Internal scheduler | Evaluates effective coverage from install outcomes. |
| Timer | zone_reclass_check | Internal scheduler | Evaluates zone reclassification candidates. |
| Timer | cap_calibration_check | Internal scheduler | Evaluates cap expansion/contraction at cycle boundary. |
| Timer | zone_inactive_check | Internal scheduler | Evaluates ZONE_INACTIVE entry criteria. |
| Timer | supply_deficit_persisting_check | Internal scheduler | Checks P_CAP_SECOND_CSP_TARGET SLO. |
| HTTP read (Ops) | ZONE_STATUS_READ | Ops Admin via API Gateway -> GET /capacity/zone/{zone_id}/status | Ops-only. Read-only. Returns zone capacity status. No state mutation. |
| HTTP read (Ops) | ZONE_LIST_READ | Ops Admin via API Gateway -> GET /capacity/zones?status={status} | Ops-only. Read-only. Returns paginated zone list filtered by status. No state mutation. |
| HTTP read (Ops) | ZONE_CSPS_READ | Ops Admin via API Gateway -> GET /capacity/zone/{zone_id}/csps | Ops-only. Read-only. Returns paginated CSPs in zone. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

**Timer / Scheduler Detail:**

> **AGENT RULE:** Timer handlers must be idempotent and safe against both duplicate firing and late firing. Guard conditions must check current entity state before emitting events -- if entity has already transitioned, the timer is a no-op.

| Timer name | Trigger condition | Interval | Event emitted | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| remediation_deadline_check | Evaluates zone_redundancy.tier2_trigger_cycle: if current_cycle > tier2_trigger_cycle + P66 AND remediation_plan_accepted = false, deadline exceeded. No in-memory timer -- scheduler reads database state each run. | Every 30 min | STRUCTURAL_NON_COMPLIANCE | zone_id + REMEDIATION_DEADLINE + trigger_cycle | Skip if remediation_plan_accepted = true or STRUCTURAL_NON_COMPLIANCE already emitted for this trigger (structural_non_compliance_emitted = true) |
| retiring_duration_check | Zone in RETIRING state beyond P146 cycles | Every 30 min | Zone state recomputation (internal) | zone_id + RETIRING_MAX + entry_cycle | Skip if zone no longer RETIRING |
| breach_duration_check | P46_BREACH_BY_CONTINUITY tracked, breach_duration > P145 | Every 30 min | CAPACITY_BREACH_CRITICAL (does not directly change zone state — signals DAS to stop allocation; zone state changes to SUPPLY_CONSTRAINED only via ZONE_SUPPLY_DEFICIT_SIGNAL TZ-06) | zone_id + csp_id + BREACH_CRITICAL + breach_start_date | Skip if breach already resolved or CAPACITY_BREACH_CRITICAL already emitted |
| directive_expiry_check | Cross-zone directive validity_period expired | Every 30 min | Directive marked EXPIRED (internal state change) | directive_id + EXPIRY + expiry_date | Skip if directive already expired or withdrawn |
| coverage_eval_check | Install outcome data accumulated per (csp, subzone) window | Every 30 min | COVERAGE_SHRUNK or COVERAGE_RESTORED | csp_id + subzone_id + COVERAGE_EVAL + eval_window | Skip if insufficient sample (< P147) or eval already completed for this window |
| zone_reclass_check | Candidate classification stable for P144 cycles | Every 30 min | ZONE_CLASSIFICATION (if change) | zone_id + RECLASS + candidate_cycle | Skip if zone connections < P72 or last reclass within P71 cycles |
| cap_calibration_check | Cycle boundary reached; per-CSP per-zone evaluation. Also triggers redundancy state recomputation. | Every 30 min | CAPACITY_CAP_UPDATED (if change) | csp_id + zone_id + CAP_CALIBRATION + cycle_id | Skip if cap_freeze_active = true (set by QUAL_STATE_AT_RISK or QUAL_STATE_NON_COMPLIANT, cleared by QUAL_STATE_COMPLIANT) |
| zone_inactive_check | Zone with zero CSPs for P135 consecutive cycles, active_connections = 0 AND pipeline_present = false | Every 30 min | ZONE_INACTIVE_DECLARED, ZONE_DEFINITION (zoneStatus=ZONE_INACTIVE) | zone_id + INACTIVE_CHECK + eval_cycle | Skip if zone not SUPPLY_CONSTRAINED or already ZONE_INACTIVE or pipeline_present = true or active_connections > 0 |
| supply_deficit_persisting_check | Single-provider zone, P_CAP_SECOND_CSP_TARGET SLO missed | Every 30 min | ZONE_SUPPLY_DEFICIT_PERSISTING | zone_id + DEFICIT_PERSISTING + eval_window | Skip if zone no longer single-provider or SLO met |

---

## S3 -- State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied.

### 3.1 -- Zone States

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| PROPOSED | Zone defined but not yet serviceable. No routing. | No |
| ACTIVE | Zone is live. D&A OS routes within it. | No |
| RESTRUCTURING | Zone boundaries or classification being modified. Existing allocations maintained under prior version. | No |
| RETIRING | Zone being deactivated. No new allocations. Existing connections being migrated. Bounded by P146. | No |
| RETIRED | Zone deactivated. No connections. No routing. Archive only. | Yes |
| SUPPLY_CONSTRAINED | Zone has supply deficit. CCS signals supply need via ZONE_SUPPLY_ACTION_REQUIRED. | No |
| ZONE_INACTIVE | Terminal no-supply state. Zero CSPs for sustained period. | Yes (until reversed) |

### 3.1B -- CSP-Zone Eligibility States

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| PENDING | CSP application under evaluation. Not yet eligible. | No |
| AUTHORIZED | CSP eligible to receive allocations in this zone. | No |
| SUSPENDED | CSP temporarily ineligible. Existing connections unaffected. | No |
| REVOKED | CSP permanently removed from zone eligibility for current authorization cycle. | Yes (for current cycle) |

### 3.1C -- Redundancy States (Per Zone, Derived)

| State name (exact) | Meaning | Criteria |
|---|---|---|
| REDUNDANT | Multiple eligible CSPs with meaningful capacity | >=2 eligible CSPs AND no single CSP holds >P56 of zone connections |
| CONCENTRATED | Multiple CSPs exist but one dominates | >=2 eligible CSPs BUT one CSP holds >P56 of zone connections |
| SINGLE_CSP | Only one eligible CSP in zone | Eligible CSP count = 1 |
| NO_SUPPLY | Zero eligible CSPs | Eligible CSP count = 0. ZONE_SUPPLY_PRESSURE emitted. |

### 3.2 -- Allowed Transitions (Zone State)

| ID | From | To | Trigger event / command | Guard condition | Guard failure behavior | OS Reference |
|---|---|---|---|---|---|---|
| TZ-01 | PROPOSED | ACTIVE | ZONE_ACTIVATE command | Zone has valid boundary polygon. At least one CSP authorized OR zone created to capture demand. | Return 422 + LOG_ZONE_ACTIVATION_GUARD_FAILED | CC OS v1.4 §4.1 |
| TZ-02 | ACTIVE | RESTRUCTURING | ZONE_RESTRUCTURE command | Zone is ACTIVE. New boundary polygon provided. | Return 422 + LOG_ZONE_RESTRUCTURE_GUARD_FAILED | CC OS v1.4 §4.1 |
| TZ-03 | RESTRUCTURING | ACTIVE | Restructure completes (all existing connections mapped to new zone version) | INV-CCO-01 satisfied for new boundaries. | Return 422 + LOG_RESTRUCTURE_INCOMPLETE | CC OS v1.4 §4.1 |
| TZ-04 | ACTIVE | RETIRING | ZONE_RETIRE command | Zone is ACTIVE. | Return 422 + LOG_ZONE_RETIRE_GUARD_FAILED | CC OS v1.4 §4.1 |
| TZ-05 | RETIRING | RETIRED | active_connection_count = 0 | INV-CCO-10: active_connection_count = 0 for zone. | Return 422 + LOG_ZONE_HAS_ACTIVE_CONNECTIONS | CC OS v1.4 §4.1 |
| TZ-06 | ACTIVE | SUPPLY_CONSTRAINED | ZONE_SUPPLY_DEFICIT_SIGNAL received from DAS | Zone is ACTIVE. Signal is valid. | Return 422 + LOG_SUPPLY_DEFICIT_GUARD_FAILED | CC OS v1.4 §4.3 |
| TZ-07 | SUPPLY_CONSTRAINED | ACTIVE | Supply recovery detected (new CSP onboarded or condition resolves) | Zone is SUPPLY_CONSTRAINED. Recovery criteria met. | Return 422 + LOG_RECOVERY_GUARD_FAILED | CC OS v1.4 §4.3 |
| TZ-08 | SUPPLY_CONSTRAINED | ZONE_INACTIVE | active_connection_count = 0 AND pipeline_present = false (from ZONE_PIPELINE_STATUS) AND zone_inactive_persistence_cycles >= P135 | Zone is SUPPLY_CONSTRAINED. All three entry criteria must be satisfied. | Return 422 + LOG_INACTIVE_ENTRY_GUARD_FAILED | CC OS v1.4 §4.3 |
| TZ-09 | ZONE_INACTIVE | ACTIVE | ZONE_INACTIVE conditions reversed (CSP onboarded or pipeline detected) | Zone is ZONE_INACTIVE. Reversal criteria met. | Return 422 + LOG_INACTIVE_REVERSAL_GUARD_FAILED | CC OS v1.4 §4.3 |
| TZ-10 | RETIRING | ACTIVE | P146 timeout -- recomputation determines zone still viable | retiring_duration > P146. Recomputation shows supply exists. | Internal recomputation -- no external guard failure. | CC OS v1.4 §4.1 |

**TZ-06 action clarification:** On SUPPLY_CONSTRAINED entry, CCS emits: (1) ZONE_SUPPLY_ACTION_REQUIRED to NS5 (supply need signal — CCS responsibility ends at emission; CCS does not execute supply actions), (2) ZONE_CAPACITY_DEFICIT_CONFIRMED to DAS (structural supply deficit fact). Both emissions occur atomically within the same @Transactional block as the zone state transition.

**Zone state precedence rule:** ZONE_INACTIVE supersedes SUPPLY_CONSTRAINED once entry criteria are met. A zone cannot be both. ZONE_INACTIVE is terminal until reversed.

### 3.2B -- Allowed Transitions (CSP-Zone Eligibility)

| ID | From | To | Trigger | Guard condition | Guard failure behavior |
|---|---|---|---|---|---|
| TE-01 | PENDING | AUTHORIZED | Authorization criteria met (custody confirmed, quality COMPLIANT or ELIGIBLE_BASELINE, geographic reach verified, zone ACTIVE) | All 4 authorization criteria pass. | Return 422 + LOG_AUTHORIZATION_CRITERIA_NOT_MET |
| TE-02 | AUTHORIZED | SUSPENDED | Pattern-based evaluation triggers suspension (P6). OR: cap hits P65 floor twice within P73 cycles -> eligibility review initiated. | Pattern criteria met per P62/P73. | Return 422 + LOG_SUSPENSION_GUARD_FAILED |
| TE-03 | SUSPENDED | AUTHORIZED | Demonstrated recovery over P68 consecutive COMPLIANT cycles | P68 cycles of COMPLIANT performance. | Return 422 + LOG_RECOVERY_CRITERIA_NOT_MET |
| TE-04 | AUTHORIZED | REVOKED | Structural criteria no longer met (zone RETIRING, or sustained failure) | Criteria permanently unmet. | Return 422 + LOG_REVOCATION_GUARD_FAILED |
| TE-05 | SUSPENDED | REVOKED | Review concludes eligibility cannot be restored | Explicit review outcome = REVOKED. | Return 422 + LOG_REVOCATION_GUARD_FAILED |

### 3.2C -- Cap State Events

| Event | Trigger | Effect | Guard |
|---|---|---|---|
| Initial cap set | CSP authorized for zone (TE-01) | P65 applied | CSP newly AUTHORIZED |
| Cap expansion | P60 consecutive COMPLIANT cycles at >=80% cap | Cap increases by P61% (min +5 connections). Forward-effective. | INV-CCO-04: guardExpansionQualification() |
| Cap contraction | P62 consecutive degradation cycles at load >= P63 | Cap decreases by P64% (min -5 connections). Floor P65. Forward-effective. | INV-CCO-05: guardContractionPattern(). INV-CCO-16: guardContractionFloor(). |
| Cap freeze | CSP in AT_RISK or NON_COMPLIANT | No expansion. No contraction. Both evaluation paths suspended. Qualifying cycles preserved, not reset. cap_freeze_active = true. | QUAL_STATE_NON_COMPLIANT or QUAL_STATE_AT_RISK received. Cleared by QUAL_STATE_COMPLIANT. |
| Cap reset | CSP re-authorized after revocation | Returns to P65 initial cap. | TE-01 after prior REVOKED. |

**Cap calibration rules:**
- Cap is per-CSP per-zone. Cap changes take effect at cycle boundary. No mid-cycle changes.
- Load ratio = active_connections / current_P46_cap, computed against cap in effect during that cycle (pre-change).
- Expansion increment: proportional to current cap (P61, e.g., +10%), rounded up, minimum increment of 5 connections.
- Contraction decrement: proportional to current cap (P64, e.g., -5%), rounded up, minimum decrement of 5 connections.
- Minimum cap = P65 during normal operation. Cap = 1 only as absolute system minimum.
- Capacity expansion may continue even if D&A has applied Tier 3 growth throttle; throttle affects allocation eligibility, not P46 calibration.
- Cap freeze pauses both expansion and contraction evaluation counters; qualifying cycles preserved, not reset. Only non-degraded, non-frozen cycles count toward qualification.

### 3.3 -- State Store Schema

**Table: `zones`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| zone_id | VARCHAR | Yes | No (immutable) | Primary key. |
| zone_version | INTEGER | Yes | Yes | Increments on each zone definition change. |
| zone_status | VARCHAR (ENUM) | Yes | Yes | PROPOSED / ACTIVE / RESTRUCTURING / RETIRING / RETIRED / SUPPLY_CONSTRAINED / ZONE_INACTIVE |
| previous_status | VARCHAR (ENUM) | No | Yes | Status before current transition. |
| zone_classification | VARCHAR (ENUM) | Yes | Yes | ZC-A / ZC-B / ZC-C |
| predicted_zone_class | VARCHAR (ENUM) | No | Yes | Detection output (three-layer reclassification). |
| candidate_zone_class | VARCHAR (ENUM) | No | Yes | System proposal after persistence check. |
| candidate_stable_since_cycle | VARCHAR | No | Yes | Cycle from which candidate has been stable. |
| effective_zone_class | VARCHAR (ENUM) | Yes | Yes | Governed truth. The ONLY value DAS reads. |
| boundary_polygon | JSONB | Yes | Yes | Geographic boundary (coordinate set). |
| active_connection_count | INTEGER | Yes | Yes | Active connections in zone (derived from CL events). |
| eligible_csp_count | INTEGER | Yes | Yes | Count of AUTHORIZED CSPs. |
| redundancy_state | VARCHAR (ENUM) | Yes | Yes | REDUNDANT / CONCENTRATED / SINGLE_CSP / NO_SUPPLY |
| supply_constrained_since | TIMESTAMP WITH TIME ZONE | No | Yes | When SUPPLY_CONSTRAINED entered. Null otherwise. |
| retiring_since | TIMESTAMP WITH TIME ZONE | No | Yes | When RETIRING entered. For P146 check. |
| inactive_since | TIMESTAMP WITH TIME ZONE | No | Yes | When ZONE_INACTIVE entered. |
| zone_inactive_persistence_cycles | INTEGER | No | Yes | Consecutive zero-CSP-zero-pipeline cycles. |
| pipeline_present | BOOLEAN | No | Yes | Whether an active CSP pipeline exists for this zone. Default false. Updated by ZONE_PIPELINE_STATUS events. |
| candidate_count | INTEGER | No | Yes | Number of CSP candidates in pipeline for this zone. Default 0. Updated by ZONE_PIPELINE_STATUS events. |
| effective_cycle | VARCHAR | No | Yes | Cycle from which current definition takes effect. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Zone creation time. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last state change. |

**Table: `csp_zone_eligibility`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | CSP reference. |
| zone_id | VARCHAR | Yes | No | Zone reference. Composite unique: (csp_id, zone_id). |
| eligibility_state | VARCHAR (ENUM) | Yes | Yes | PENDING / AUTHORIZED / SUSPENDED / REVOKED |
| previous_eligibility_state | VARCHAR (ENUM) | No | Yes | State before current transition. |
| authorized_at | TIMESTAMP WITH TIME ZONE | No | Yes | When AUTHORIZED entered. |
| suspended_at | TIMESTAMP WITH TIME ZONE | No | Yes | When SUSPENDED entered. |
| revoked_at | TIMESTAMP WITH TIME ZONE | No | Yes | When REVOKED entered. |
| suspension_reason | VARCHAR | No | Yes | Reason for suspension. |
| compliant_cycles_since_suspension | INTEGER | No | Yes | P68 counter. Reset on new suspension. |
| is_exit_active | BOOLEAN | No | Yes | True when CSP is in exit-active state (S1-S5). Default false. Set true on EXIT_INITIATED, cleared on EXIT_ABORTED. Used by INV-CCO-17 to exclude from alternate supply computation. |
| effective_cycle | VARCHAR | No | Yes | Cycle from which eligibility takes effect. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Record creation. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last change. |

**Table: `csp_zone_caps`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | CSP reference. |
| zone_id | VARCHAR | Yes | No | Zone reference. Composite unique: (csp_id, zone_id). |
| current_cap | INTEGER | Yes | Yes | Current P46 capacity cap. |
| previous_cap | INTEGER | No | Yes | Cap before last change. |
| cap_state | VARCHAR (ENUM) | Yes | Yes | NORMAL / FROZEN |
| cap_freeze_active | BOOLEAN | Yes | Yes | True when cap calibration is frozen (AT_RISK or NON_COMPLIANT). Default false. Set true on QUAL_STATE_AT_RISK or QUAL_STATE_NON_COMPLIANT. Cleared on QUAL_STATE_COMPLIANT. Referenced by cap_calibration_check to skip evaluation. |
| freeze_reason | VARCHAR | No | Yes | AT_RISK / NON_COMPLIANT. Null when NORMAL. |
| expansion_qualifying_cycles | INTEGER | Yes | Yes | P60 counter. Reset on non-qualifying cycle. |
| contraction_qualifying_cycles | INTEGER | Yes | Yes | P62 counter. Reset on non-qualifying cycle. |
| floor_hit_count | INTEGER | Yes | Yes | Default 0. Floor hits within P73 window. |
| floor_hit_first_cycle | VARCHAR | No | Yes | Cycle of first floor hit in rolling window. |
| active_connection_count | INTEGER | Yes | Yes | Active connections for this CSP in this zone. |
| load_ratio | DECIMAL | No | Yes | active_connection_count / current_cap. |
| last_calibration_cycle | VARCHAR | No | Yes | Last cycle in which calibration ran. |
| trigger_reason | VARCHAR | No | Yes | EXPANSION / CONTRACTION / INITIAL / FREEZE / RESET |
| effective_cycle | VARCHAR | No | Yes | Cycle from which current cap takes effect. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Record creation. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last change. |

**Table: `zone_redundancy`** (derived -- rebuildable)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| zone_id | VARCHAR | Yes | No | Primary key. FK to zones. |
| redundancy_state | VARCHAR (ENUM) | Yes | Yes | REDUNDANT / CONCENTRATED / SINGLE_CSP / NO_SUPPLY |
| dominant_csp_id | UUID | No | Yes | CSP holding disproportionate share. Null if REDUNDANT. |
| dominant_share_pct | DECIMAL | No | Yes | Dominant CSP share %. |
| tier1_triggered_at | TIMESTAMP WITH TIME ZONE | No | Yes | When ZONE_REDUNDANCY_PRESSURE first received. |
| tier2_triggered_at | TIMESTAMP WITH TIME ZONE | No | Yes | When ZONE_REDUNDANCY_CRITICAL received. |
| tier2_trigger_cycle | VARCHAR | No | Yes | Cycle of Tier 2 trigger. For P66 deadline check. |
| remediation_plan_accepted | BOOLEAN | No | Yes | True after first valid plan submission (submission = acceptance per INV-CCO-08). |
| structural_non_compliance_emitted | BOOLEAN | No | Yes | True after STRUCTURAL_NON_COMPLIANCE emitted for this Tier 2 trigger. |
| assessed_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last assessment timestamp. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last change. |

**Table: `effective_coverage`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | CSP reference. |
| zone_id | VARCHAR | Yes | No | Zone reference. |
| subzone_id | VARCHAR | Yes | No | Subzone/cluster reference. Composite unique: (csp_id, zone_id, subzone_id). |
| declared_coverage | BOOLEAN | Yes | Yes | CSP claim. Initial truth. |
| effective_coverage | BOOLEAN | Yes | Yes | System truth. D&A uses this ONLY. |
| install_attempts | INTEGER | Yes | Yes | Accumulated per eval window. |
| install_successes | INTEGER | Yes | Yes | Accumulated per eval window. |
| coverage_success_rate | DECIMAL | No | Yes | install_successes / install_attempts. |
| shrink_persistence_count | INTEGER | Yes | Yes | Consecutive windows below P148. |
| restore_persistence_count | INTEGER | Yes | Yes | Consecutive windows above P148. |
| coverage_state | VARCHAR (ENUM) | Yes | Yes | DECLARED / EFFECTIVE / SHRUNK |
| last_eval_window | VARCHAR | No | Yes | Last evaluated window. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last change. |

**Table: `cross_zone_directives`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| directive_id | UUID | Yes | No | Primary key. |
| source_zone_id | VARCHAR | Yes | No | Zone with supply gap. |
| target_zone_id | VARCHAR | Yes | No | Zone providing supply. |
| eligible_csps | JSONB | Yes | No | CSP IDs eligible for cross-zone routing. |
| directive_reason | VARCHAR | Yes | No | Reason for directive. |
| validity_start | TIMESTAMP WITH TIME ZONE | Yes | No | Start of validity. |
| validity_end | TIMESTAMP WITH TIME ZONE | Yes | No | End of validity. Must be <= validity_start + P70. |
| assessment_id | UUID | Yes | No | Unique structural assessment ID. No reuse. |
| directive_status | VARCHAR (ENUM) | Yes | Yes | ACTIVE / EXPIRED / WITHDRAWN |
| directive_version | INTEGER | Yes | No | Version of this directive. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Creation time. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last change. |

**Table: `breach_tracking`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key. |
| zone_id | VARCHAR | Yes | No | Zone reference. |
| csp_id | UUID | Yes | No | CSP in breach. |
| breach_amount | INTEGER | Yes | Yes | Current connections above cap. |
| cap_value | INTEGER | Yes | No | P46 cap at time of breach. |
| current_count | INTEGER | Yes | Yes | Connection count at last update. |
| breach_reason | VARCHAR | Yes | No | CONTINUITY_EXCEPTION. |
| breach_started_at | TIMESTAMP WITH TIME ZONE | Yes | No | When breach began. |
| breach_resolved_at | TIMESTAMP WITH TIME ZONE | No | Yes | When breach resolved. Null if ongoing. |
| critical_emitted | BOOLEAN | Yes | Yes | True after CAPACITY_BREACH_CRITICAL emitted. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last change. |

**Row-level audit trigger:** Yes -- `zones`, `csp_zone_eligibility`, `csp_zone_caps` are state machine root entities. All mutations logged to audit tables.

### 3.4 -- Parameter Bindings

**Owned parameters (this OS defines them):**

| P-number | Name | Type | Default | Owner | Used in | Description |
|---|---|---|---|---|---|---|
| P55 | CCO_N_ZONE_REDUNDANCY_CRITICAL | Decimal (%) | Symbolic | Capacity OS | S4 (ZONE_REDUNDANCY_CRITICAL guard — Tier 2 binding threshold) | CSP share % above which ZONE_REDUNDANCY_CRITICAL emitted. Higher than P56. Does NOT govern S3.1C state boundary (P56 does). |
| P56 | CCO_N_ZONE_REDUNDANCY_PRESSURE | Decimal (%) | Symbolic | Capacity OS | S4 (ZONE_REDUNDANCY_PRESSURE threshold) | CSP share % above which advisory emitted |
| P57 | CCO_N_ZONE_SUPPLY_PRESSURE | Decimal (%) | Symbolic | Capacity OS | S4 (ZONE_SUPPLY_PRESSURE threshold) | Utilization % above which supply pressure emitted |
| P58 | CCO_N_ZONE_MIN_CSP_COVERAGE | Integer | Symbolic | Capacity OS | S3.1C (coverage minimum) | **CONSTITUTIONAL.** Minimum CSPs required for adequate coverage |
| P59 | CCO_ZONE_CLASSIFICATION_MULTIPLIER | Decimal | Symbolic | Capacity OS | S3.2 (escalation timing) | Multiplier by ZC-A/B/C: 1x/1.5x/2x |
| P60 | CCO_N_EXPANSION_QUALIFYING_CYCLES | Integer | 3 | Capacity OS | S3.2C (expansion guard) | Consecutive COMPLIANT cycles at >=80% cap for expansion |
| P61 | CCO_N_EXPANSION_INCREMENT | Decimal (%) | 10% | Capacity OS | S3.2C (expansion amount) | Cap expansion increment as % of current cap (min +5) |
| P62 | CCO_N_CONTRACTION_QUALIFYING_CYCLES | Integer | 4 | Capacity OS | S3.2C (contraction guard) | Consecutive degradation cycles under load before contraction |
| P63 | CCO_M_CONTRACTION_LOAD_THRESHOLD | Decimal (%) | 60% | Capacity OS | S3.2C (contraction load qualifier) | Minimum load ratio for contraction to apply |
| P64 | CCO_N_CONTRACTION_DECREMENT | Decimal (%) | 5% | Capacity OS | S3.2C (contraction amount) | Cap contraction decrement as % of current cap (min -5) |
| P65 | CCO_N_INITIAL_CAP | Integer | 50 | Capacity OS | S3.2C (initial cap, contraction floor) | Starting cap for newly authorized CSP; contraction floor |
| P66 | CCO_N_REMEDIATION_PLAN_DEADLINE | Integer (cycles) | 2 | Capacity OS | S1 (INV-CCO-08), S2C (timer) | **CONSTITUTIONAL.** Max cycles after Tier 2 for remediation plan |
| P67 | CCO_M_ALTERNATE_COVERAGE_THRESHOLD | Decimal (%) | 30% | Capacity OS | S4 (COVERAGE_STATE computation) | Min alternate headroom for COVERAGE_STATE = TRUE |
| P68 | CCO_N_ELIGIBILITY_RECOVERY_CYCLES | Integer (cycles) | 2 | Capacity OS | S3.2B (TE-03 guard) | Consecutive COMPLIANT cycles to restore SUSPENDED eligibility |
| P69 | CCO_N_ZONE_VERSION_PROPAGATION_DELAY | Integer (cycles) | 1 | Capacity OS | S4 (ZONE_DEFINITION effective_cycle) | Cycles between zone version change and DAS adoption |
| P70 | CCO_T_CROSS_ZONE_DIRECTIVE_MAX_VALIDITY | Integer (days) | 30 | Capacity OS | S1 (INV-CCO-11), S2C (timer) | Max validity for cross-zone directives |
| P71 | CCO_N_ZONE_CLASSIFICATION_REVIEW_CADENCE | Integer (cycles) | 12 | Capacity OS | S2C (zone_reclass_check timer) | Cycles between scheduled ZC reviews |
| P72 | CCO_N_MIN_ZONE_CONNECTIONS | Integer | 20 | Capacity OS | S2C (zone_reclass_check guard) | Min active connections for classification to be meaningful |
| P73 | CCO_N_CSP_ELIGIBILITY_SUSPENSION_THRESHOLD | Integer (cycles) | Symbolic | Capacity OS | S1 (INV-CCO-16), S3.2C (floor-hit window) | Rolling window for two floor-hits triggering eligibility review |
| P135 | CAP_ZONE_INACTIVE_PERSISTENCE | Integer (cycles) | TBD | Capacity OS | S3.2 (TZ-08 guard) | Min consecutive zero-CSP-zero-pipeline cycles for ZONE_INACTIVE. OS cross-ref: CC OS v1.4 §4.3 (ZONE_INACTIVE entry criteria). |
| P144 | CAP_ZONE_RECLASS_PERSISTENCE | Integer (cycles) | TBD | Capacity OS | S2C (zone_reclass_check), S3.3 (candidate_stable_since) | Min consecutive cycles candidate class must remain stable |
| P145 | CAP_BREACH_MAX_DURATION | Integer (days) | TBD (30-60) | Capacity OS | S2C (breach_duration_check timer) | Max days P46 over-cap before forced stop |
| P146 | CAP_ZONE_RETIRING_MAX | Integer (cycles) | TBD | Capacity OS | S1 (INV-CCO-18), S2C (retiring_duration_check) | Max duration in RETIRING before recomputation. OS name: P_ZONE_RETIRING_MAX (INV-CCO-18). |
| P147 | CAP_MIN_SAMPLE | Integer | TBD | Capacity OS | S2C (coverage_eval_check guard) | Min install attempts for coverage rate to be meaningful |
| P148 | CAP_MIN_SUCCESS_RATE | Decimal (%) | TBD (70-80%) | Capacity OS | S2C (coverage_eval_check), S3.3 (effective_coverage) | Min success rate for effective coverage to hold |
| P149 | CAP_SHRINK_PERSISTENCE | Integer (windows) | TBD | Capacity OS | S3.3 (shrink_persistence_count) | Consecutive windows below P148 before coverage shrinks |
| P150 | CAP_RESTORE_PERSISTENCE | Integer (windows) | TBD (2-3) | Capacity OS | S3.3 (restore_persistence_count) | Consecutive windows above P148 before coverage restores |
| P151 | CAP_SECOND_CSP_TARGET | Duration | TBD (2-4 weeks urban) | Capacity OS | S2C (supply_deficit_persisting_check) | Target time to onboard second CSP in single-provider zone |
| P152 | CAP_CONTINUITY_MAX_DURATION | Duration | TBD | Capacity OS | S2C (monitoring) | Max duration of single-provider continuity before escalation |

**External reads (parameters owned by other OSes but consumed by this service):** NONE -- all parameters listed above are owned by Capacity OS. CCS does not read parameters owned by other OSes. Quality state and enforcement state arrive via consumed events, not parameter lookups.

---

## S4 -- Event Emission Rules

> **CANONICAL vs INTERNAL:** All 20 CCS events are CANONICAL (ESR-registered, cross-service). CCS has no INTERNAL-only events. (v1.2: ZONE_REDUNDANCY_PRESSURE and ZONE_REDUNDANCY_CRITICAL moved to consumed events; ZONE_SUPPLY_ACTION_REQUIRED added.)

> **Aggregate type for all CCS events:** CCS operates on zone and csp aggregates. Zone-scoped events use `aggregateType = "Zone"`. CSP-scoped events use `aggregateType = "CspZone"`.

**How emission works:** per template -- publishEvent() inside @Transactional, Spring Modulith persists atomically, HttpRoutingPublisher dispatches after commit.

---

### Event: ZONE_SUPPLY_PRESSURE

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneSupplyPressure |
| Trigger condition | Zone utilization exceeds P57 threshold, or zone has zero eligible CSPs, or all CSPs at cap with unmet demand |
| Idempotency key | zoneId + severity + gapType + assessedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (non-required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated at publication |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Must exist in zones table |
| severity | Enum | Yes | ADVISORY / CRITICAL. ADVISORY = thinning supply. CRITICAL = zero supply or all CSPs at cap. |
| gapType | Enum | Yes | DEMAND_EXCEEDS_SUPPLY / ALL_CSP_AT_CAP / NO_ELIGIBLE_CSP |
| remediationAttempted | Boolean | Yes | Whether CCS attempted remediation before emitting |
| failureReason | String | Conditional | Required when remediationAttempted = true |
| assessedAt | Instant | Yes | Timestamp of supply pressure assessment |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** severity not in enum -> reject. gapType not in enum -> reject. remediationAttempted = true with absent failureReason -> reject.

---

---

### Event: CSP_ZONE_ELIGIBILITY

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CspZoneEligibility |
| Trigger condition | CSP eligibility state changes (TE-01 through TE-05) |
| Idempotency key | cspId + zoneId + eligibilityState + effectiveCycle |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "CspZone" |
| cspId | UUID | Yes | CSP reference |
| zoneId | String | Yes | Zone reference -- also partition key |
| eligibilityState | Enum | Yes | AUTHORIZED / SUSPENDED / REVOKED |
| previousEligibilityState | Enum | Yes | Prior state |
| effectiveCycle | String | Yes | Cycle from which eligibility takes effect |
| changedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** eligibilityState = previousEligibilityState -> reject. eligibilityState not in enum -> reject.

---

### Event: ZONE_DEFINITION

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneDefinition |
| Trigger condition | Any zone state change (TZ-01 through TZ-10) |
| Idempotency key | zoneId + zoneVersion |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), XS (non-required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone being defined/updated |
| zoneVersion | Integer | Yes | Must be >= 1. Must increment. |
| zoneStatus | Enum | Yes | PROPOSED / ACTIVE / RESTRUCTURING / RETIRING / RETIRED / SUPPLY_CONSTRAINED / ZONE_INACTIVE |
| effectiveCycle | String | Yes | Cycle from which definition takes effect |
| definedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** zoneVersion < 1 -> reject. zoneStatus not in enum -> reject.

---

### Event: ZONE_CLASSIFICATION

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneClassification |
| Trigger condition | Zone reclassification after P144 persistence check passes |
| Idempotency key | zoneId + classification + effectiveCycle |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone being classified |
| classification | Enum | Yes | ZC-A / ZC-B / ZC-C |
| previousClassification | Enum | Yes | Prior classification |
| effectiveCycle | String | Yes | Cycle from which classification applies |
| classifiedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** classification = previousClassification -> reject. classification not in enum -> reject.

---

### Event: COVERAGE_STATE_ALTERNATE_AVAILABLE

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CoverageStateAlternateAvailable |
| Trigger condition | EXIT_INITIATED received. On-demand computation of alternate supply availability for the exiting CSP's zone. |
| Idempotency key | zoneId + exitingCspId + assessedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | XS (non-required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone being assessed |
| exitingCspId | UUID | Yes | CSP whose exit triggered assessment |
| coverageState | Boolean | Yes | TRUE = alternate supply meets P67 threshold |
| aggregateHeadroom | Integer | Yes | Sum(P46 - active) across eligible CSPs excl. exiting + S1-S5 |
| eligibleCspCount | Integer | Yes | Count excl. exiting + S1-S5 |
| assessedAt | Instant | Yes | Timestamp of computation |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of EXIT_INITIATED |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** coverageState absent -> reject. aggregateHeadroom < 0 -> reject.

---

### Event: ZONE_INACTIVE_DECLARED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneInactiveDeclared |
| Trigger condition | TZ-08: SUPPLY_CONSTRAINED -> ZONE_INACTIVE. Zero CSPs for P135 consecutive cycles, no pipeline, no candidates. |
| Idempotency key | zoneId + declaredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone declared inactive |
| declaredAt | Instant | Yes | Timestamp |
| reason | String | Yes | ZERO_CSP_ZERO_PIPELINE |
| persistenceCycles | Integer | Yes | Number of consecutive zero-supply cycles (>= P135) |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: ZONE_INACTIVE_REVERSED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneInactiveReversed |
| Trigger condition | TZ-09: ZONE_INACTIVE -> ACTIVE. CSP onboarded or pipeline detected. |
| Idempotency key | zoneId + reversedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone reversed |
| reversedAt | Instant | Yes | Timestamp |
| reversalReason | Enum | Yes | CSP_ONBOARDED / PIPELINE_DETECTED |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: CAPACITY_BREACH_CRITICAL

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CapacityBreachCritical |
| Trigger condition | Over-cap breach persists beyond P145 days. Forced allocation stop. |
| Idempotency key | zoneId + cspId + breachStartDate |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone of breach |
| cspId | UUID | Yes | Over-cap CSP |
| breachDurationDays | Integer | Yes | Days since breach started |
| capValue | Integer | Yes | P46 cap at time of breach |
| currentCount | Integer | Yes | Current connection count |
| forcedStopAt | Instant | Yes | Timestamp of forced stop |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** On emission, DAS must stop ALL allocation to the over-cap CSP in that zone including continuity. System accepts service vacuum.

> **F-10 CLARIFICATION:** CAPACITY_BREACH_CRITICAL does not directly change zone state — it signals DAS to stop allocation. Zone state changes to SUPPLY_CONSTRAINED only via ZONE_SUPPLY_DEFICIT_SIGNAL (TZ-06).

---

### Event: ZONE_CAPACITY_DEFICIT_CONFIRMED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneCapacityDeficitConfirmed |
| Trigger condition | TZ-06: Zone enters SUPPLY_CONSTRAINED on receipt of ZONE_SUPPLY_DEFICIT_SIGNAL. CCS signals supply need via ZONE_SUPPLY_ACTION_REQUIRED. |
| Idempotency key | zoneId + confirmedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone with deficit |
| deficitSeverity | Enum: SINGLE_PROVIDER / NO_SUPPLY / CONCENTRATED | Yes | CCS-owned classification of the supply deficit type |
| confirmedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of ZONE_SUPPLY_DEFICIT_SIGNAL |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: ZONE_SUPPLY_RECOVERY_DETECTED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneSupplyRecoveryDetected |
| Trigger condition | TZ-07: SUPPLY_CONSTRAINED -> ACTIVE. New CSP onboarded or condition resolves. |
| Idempotency key | zoneId + detectedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone recovered |
| newEligibleCount | Integer | Yes | Updated eligible CSP count |
| recoverySource | Enum | Yes | CSP_ONBOARDED / CSP_RECOVERED |
| detectedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COVERAGE_SHRUNK

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CoverageShrunk |
| Trigger condition | Effective coverage shrunk due to persistent install failures (P148, P149). |
| Idempotency key | zoneId + cspId + subzoneId + shrunkAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone reference |
| cspId | UUID | Yes | CSP whose coverage shrunk |
| subzoneId | String | Yes | Subzone/cluster reference |
| previousCoverage | Boolean | Yes | Prior effective_coverage |
| newCoverage | Boolean | Yes | New effective_coverage (false) |
| shrinkReason | String | Yes | Coverage failure pattern description |
| shrunkAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COVERAGE_RESTORED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CoverageRestored |
| Trigger condition | Effective coverage restored after success rate recovers for P150 windows. |
| Idempotency key | zoneId + cspId + subzoneId + restoredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone reference |
| cspId | UUID | Yes | CSP whose coverage restored |
| subzoneId | String | Yes | Subzone/cluster |
| previousCoverage | Boolean | Yes | Prior effective_coverage (false) |
| restoredCoverage | Boolean | Yes | New effective_coverage (true) |
| restoredAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: ZONE_SUPPLY_DEFICIT_PERSISTING

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneSupplyDeficitPersisting |
| Trigger condition | Single-provider zone, P151 SLO missed for second CSP onboarding. |
| Idempotency key | zoneId + evalWindow |
| Emit timing | TRANSACTIONAL |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone with persisting deficit |
| deficitDuration | String | Yes | Duration of deficit |
| targetSlo | String | Yes | P151 value |
| persistingAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: CROSS_ZONE_DIRECTIVE

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CrossZoneDirective |
| Trigger condition | CROSS_ZONE_DIRECTIVE_CREATE command processed. Cross-zone routing needed. |
| Idempotency key | sourceZoneId + targetZoneId + assessmentId |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| sourceZoneId | String | Yes | Zone with supply gap |
| targetZoneId | String | Yes | Zone providing supply |
| eligibleCsps | JSON Array | Yes | List of eligible CSP UUIDs |
| validityPeriod | Integer (days) | Yes | Must be <= P70 |
| directiveReason | String | Yes | Reason for directive |
| issuedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** validityPeriod > P70 -> reject. eligibleCsps empty -> reject.

---

### Event: ZONE_VIABILITY

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneViability |
| Trigger condition | Periodic zone viability assessment. B1 economic viability input for Exit OS. |
| Idempotency key | zoneId + assessedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | XS (non-required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone assessed |
| demandSupplyRatio | Decimal | Yes | Demand/supply ratio indicator |
| cspHealth | String | Yes | Aggregate CSP health indicator |
| coverageRatio | Decimal | Yes | Coverage ratio |
| assessedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: ZONE_CAPACITY_SATURATION

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneCapacitySaturation |
| Trigger condition | Zone capacity utilization assessed. Dashboard/strategy signal. |
| Idempotency key | zoneId + cycleId |
| Emit timing | TRANSACTIONAL |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone assessed |
| saturationLevel | Decimal | Yes | Saturation percentage |
| currentUtilization | Integer | Yes | Total active connections |
| capHeadroom | Integer | Yes | Total remaining cap across all CSPs |
| saturatedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: STRUCTURAL_NON_COMPLIANCE

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | StructuralNonCompliance |
| Trigger condition | INV-CCO-08: Tier 2 remediation deadline (P66) exceeded without submitted plan (submission = acceptance). |
| Idempotency key | zoneId + tier2TriggerCycle |
| Emit timing | TRANSACTIONAL |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone with governance failure |
| escalationTier | Integer | Yes | 2 (Tier 2 deadline exceeded) |
| cyclesOverdue | Integer | Yes | Cycles past P66 deadline |
| remediationDeadlineRef | String | Yes | P66 value reference |
| emittedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** INV-CCO-08 enforcement. Governance failure signal.

---

### Event: ZONE_SUPPLY_ACTION_REQUIRED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | ZoneSupplyActionRequired |
| Trigger condition | TZ-06: Zone enters SUPPLY_CONSTRAINED. CCS signals supply need; CCS does not execute supply actions. |
| Idempotency key | zoneId + triggeredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | NS5 (required: false) |

**Payload fields (per ESR v2.19):**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated at publication |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Must exist in zones table |
| deficitType | Enum | Yes | SINGLE_PROVIDER / NO_SUPPLY / CONCENTRATED |
| eligibleCspCount | Integer | Yes | >= 0 |
| activeConnectionCount | Integer | Yes | >= 0 |
| triggeredAt | Instant | Yes | Timestamp of SUPPLY_CONSTRAINED entry |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of ZONE_SUPPLY_DEFICIT_SIGNAL |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:** deficitType not in enum -> reject. eligibleCspCount < 0 -> reject.

---

### Event: ELIGIBILITY_INCONSISTENCY

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | EligibilityInconsistency |
| Trigger condition | CSP authorized for zone but has no device custody (FM-CCO-05). Detected during eligibility audit. |
| Idempotency key | cspId + zoneId + inconsistencyType + detectedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "CspZone" |
| cspId | UUID | Yes | CSP with inconsistency |
| zoneId | String | Yes | Zone reference |
| inconsistencyType | String | Yes | AUTHORIZED_NO_DEVICES |
| detectedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: CAPACITY_CAP_UPDATED

| Field | Value |
|---|---|
| Classification | CANONICAL (FACT class) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CCS (this service) |
| Java record name | CapacityCapUpdated |
| Trigger condition | Cap calibration: expansion, contraction, initial set, or reset. |
| Idempotency key | cspId + zoneId + triggerReason + effectiveCycle |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "CspZone" |
| cspId | UUID | Yes | CSP whose cap changed |
| zoneId | String | Yes | Zone reference |
| newCap | Integer | Yes | New P46 cap value |
| previousCap | Integer | Yes | Prior cap value |
| triggerReason | Enum | Yes | EXPANSION / CONTRACTION / INITIAL / RESET |
| effectiveCycle | String | Yes | Cycle from which new cap applies |
| updatedAt | Instant | Yes | Timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

## S5 -- Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404.

---

### Consumed event: CL_CONNECTION_ACTIVATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /capacity/connection-activated |
| State derivation | TRUTH-DERIVED -- CCS recomputes active_connection_count from current store + incoming event. Out-of-order is resolved from current truth. |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connectionId must be UUID. cspId must correspond to an AUTHORIZED CSP in a known zone. zoneId must exist in zones table. activationSource must be in enum. |
| Action on receipt | Increment active_connection_count for (cspId, zoneId) in csp_zone_caps. Increment active_connection_count in zones. Recompute load_ratio. |
| Guard condition | zoneId exists. cspId has eligibility record for zoneId. |
| Guard failure behavior | zoneId not found: return 422 + LOG_UNKNOWN_ZONE. cspId not found for zone: return 422 + LOG_UNKNOWN_CSP_ZONE. |
| Idempotency check | processed_events check using eventId before any state write. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries on non-2xx. This service must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Activated connection |
| customerId | UUID | Yes | Customer |
| cspId | UUID | Yes | Assigned CSP at activation |
| zoneId | String | Yes | Connection's zone |
| activationSource | Enum | Yes | INITIAL / RESUME (per CLS-B4 canonical enum) |
| activatedAt | Instant | Yes | Timestamp of ACTIVE state entry |

---

### Consumed event: CL_CONNECTION_PAUSED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /capacity/connection-paused |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. Unauthorized -> 403. |
| Semantic validation | connectionId must be UUID. cspId must have eligibility for zoneId. zoneId must exist. |
| Action on receipt | Decrement active_connection_count for (cspId, zoneId) in csp_zone_caps. Decrement in zones. Recompute load_ratio. |
| Guard condition | zoneId exists. cspId has eligibility record. active_connection_count > 0 for decrement. |
| Guard failure behavior | active_connection_count already 0: log LOG_COUNT_UNDERFLOW_PAUSED, return 200 (idempotent -- already decremented). |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Paused connection |
| cspId | UUID | Yes | Assigned CSP |
| zoneId | String | Yes | Connection's zone |
| pauseTrigger | Enum | Yes | RECHARGE_EXPIRED |
| pausedAt | Instant | Yes | Timestamp |
| pauseEpisodeCount | Integer | Yes | Episode count |

---

### Consumed event: CL_DEACTIVATION_INITIATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /capacity/deactivation-initiated |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. Unauthorized -> 403. |
| Semantic validation | connectionId must be UUID. cspId must have eligibility for zoneId. zoneId must exist. deactivationReason must be in enum. |
| Action on receipt | Consume `previous_state` field from payload. Decrement active_connection_count for (cspId, zoneId) ONLY if previous_state = ACTIVE. If previous_state = PAUSED, connection was already decremented on CL_CONNECTION_PAUSED -- no further decrement. Recompute load_ratio after decrement (if applied). Semantic validation: previous_state must be in (ACTIVE, PAUSED). Unknown values -> LOG_UNKNOWN_PREVIOUS_STATE, skip decrement (conservative). |
| Guard condition | zoneId exists. cspId has eligibility record. |
| Guard failure behavior | Unknown zone/CSP: return 422 + LOG_UNKNOWN_ZONE or LOG_UNKNOWN_CSP_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Connection entering PENDING_DEACTIVATION |
| cspId | UUID | Yes | Assigned CSP |
| zoneId | String | Yes | Connection's zone |
| previous_state | Enum | Yes | ACTIVE / PAUSED. State of the connection immediately before deactivation was initiated. Used to determine decrement behavior. |
| deactivationReason | Enum | Yes | USER_DEACTIVATION_REQUEST / SYSTEM_DEACTIVATION / PAUSE_DURATION_EXCEEDED |
| initiatedAt | Instant | Yes | Timestamp |

**Decrement rule (per OS v1.2 S2.5, updated with explicit previous_state):** CCS now consumes the `previous_state` field directly from the CL_DEACTIVATION_INITIATED payload instead of inferring from deactivationReason. Rules: (1) previous_state = ACTIVE -> decrement active_connection_count by 1. (2) previous_state = PAUSED -> no decrement (already decremented on CL_CONNECTION_PAUSED). (3) previous_state not in (ACTIVE, PAUSED) -> LOG_UNKNOWN_PREVIOUS_STATE, skip decrement (conservative -- avoids double-decrement on unknown state).

---

### Consumed event: ALLOC_STATE_ROUTING_FAILURE

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/routing-failure |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. failureReason must be in enum (NO_ELIGIBLE_CSP / ALL_CAPS_FULL / ZONE_INELIGIBLE). |
| Action on receipt | Record routing failure for zone. Accumulate failure count for supply pressure assessment. May trigger ZONE_SUPPLY_PRESSURE emission if threshold met. |
| Guard condition | zoneId exists in zones table. |
| Guard failure behavior | Unknown zone: return 422 + LOG_UNKNOWN_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone of failure |
| connectionId | UUID | Yes | Connection for which routing failed |
| failureReason | Enum | Yes | NO_ELIGIBLE_CSP / ALL_CAPS_FULL / ZONE_INELIGIBLE |
| allocationCycle | String | Yes | Cycle of failure |
| failedAt | Instant | Yes | Timestamp |

---

### Consumed event: ALLOC_STATE_ZONE_SUPPLY

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/zone-supply |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. supplyState must be in enum. eligibleCspCount >= 0. |
| Action on receipt | Update zone supply snapshot. Used for redundancy assessment, capacity saturation computation, and supply pressure evaluation. |
| Guard condition | zoneId exists in zones table. |
| Guard failure behavior | Unknown zone: return 422 + LOG_UNKNOWN_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone being reported |
| supplyState | Enum | Yes | ADEQUATE / CONSTRAINED / CRITICAL / NO_SUPPLY |
| eligibleCspCount | Integer | Yes | Eligible CSPs in zone |
| activeConnectionCount | Integer | Yes | Active connections in zone |
| cycleId | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp |

---

### Consumed event: QUAL_STATE_NON_COMPLIANT

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /capacity/quality-non-compliant |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403. |
| Semantic validation | cspId must be UUID. zoneId must exist. slaDomain must be in enum. |
| Action on receipt | Freeze cap calibration for this CSP in this zone. Set cap_state = FROZEN, freeze_reason = NON_COMPLIANT. Expansion and contraction evaluation paths suspended. Qualifying cycle counters preserved (not reset). |
| Guard condition | cspId has eligibility record for zoneId. Cap record exists. |
| Guard failure behavior | Unknown CSP-zone pair: return 422 + LOG_UNKNOWN_CSP_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP in NON_COMPLIANT state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum | Yes | INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE |
| priorState | Enum | Yes | AT_RISK / COMPLIANT |
| measurementCycle | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp |

---

### Consumed event: QUAL_STATE_AT_RISK

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /capacity/quality-at-risk |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403. |
| Semantic validation | cspId must be UUID. zoneId must exist. |
| Action on receipt | Freeze cap calibration for this CSP in this zone. Set cap_state = FROZEN, freeze_reason = AT_RISK in csp_zone_caps. Set cap_freeze_active = true. Expansion and contraction evaluation paths suspended. Qualifying cycle counters preserved (not reset). |
| Guard condition | cspId has eligibility record for zoneId. Cap record exists. |
| Guard failure behavior | Unknown CSP-zone pair: return 422 + LOG_UNKNOWN_CSP_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP in AT_RISK state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum | Yes | INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE |
| priorState | Enum | Yes | COMPLIANT |
| measurementCycle | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp |

---

### Consumed event: QUAL_STATE_COMPLIANT

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /capacity/quality-compliant |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403. |
| Semantic validation | cspId must be UUID. zoneId must exist. |
| Action on receipt | Clear cap freeze for this CSP in this zone. Set cap_state = NORMAL, freeze_reason = null in csp_zone_caps. Clear cap_freeze_active. Resume expansion and contraction evaluation paths. Qualifying cycle counters preserved from before freeze. |
| Guard condition | cspId has eligibility record for zoneId. Cap record exists. |
| Guard failure behavior | Unknown CSP-zone pair: return 422 + LOG_UNKNOWN_CSP_ZONE. Already NORMAL: return 200 (idempotent) + LOG_CAP_ALREADY_NORMAL. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP in COMPLIANT state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum | Yes | INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE |
| priorState | Enum | Yes | AT_RISK / NON_COMPLIANT |
| measurementCycle | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp |

---

### Consumed event: EXIT_ABORTED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /capacity/exit-aborted |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. Unauthorized -> 403. |
| Semantic validation | cspId must be UUID. exitStateAtAbort must be < S4. |
| Action on receipt | Set is_exit_active = false on all csp_zone_eligibility records for this CSP. Re-include CSP in zone supply calculations. Recompute redundancy state. |
| Guard condition | cspId has active exit record tracked by CCS. |
| Guard failure behavior | No exit record found: return 200 (idempotent -- exit may not have been tracked). LOG_EXIT_ABORT_NO_RECORD. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP whose exit was aborted |
| exitStateAtAbort | Enum | Yes | S1/S2/S3 (must be < S4) |
| abortReason | Enum | Yes | ENFORCEMENT_CLEARED |
| enforcementPostureAtAbort | String | Yes | ACTIVE |
| abortedAt | Instant | Yes | Timestamp |

---

### Consumed event: EXIT_INITIATED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /capacity/exit-initiated |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. Unauthorized -> 403. |
| Semantic validation | cspId must be UUID. exitType must be in enum (VOLUNTARY/B1/B2). |
| Action on receipt | (1) Set is_exit_active = true on all csp_zone_eligibility records for this CSP (S1-S5 exclusion for INV-CCO-17). (2) Compute COVERAGE_STATE_ALTERNATE_AVAILABLE for the zone. (3) Emit COVERAGE_STATE_ALTERNATE_AVAILABLE event. (4) Recompute redundancy state excluding exiting CSP. |
| Guard condition | cspId has eligibility record in at least one zone. |
| Guard failure behavior | Unknown CSP: return 422 + LOG_UNKNOWN_CSP. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | Exiting CSP |
| exitType | Enum | Yes | VOLUNTARY / B1 / B2 |
| exitReasonCode | String | Yes | Reason code |
| triggerSource | String | Yes | What triggered exit |
| initiatedAt | Instant | Yes | Timestamp |

---

### Consumed event: EXIT_COMPLETED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /capacity/exit-completed |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. Unauthorized -> 403. |
| Semantic validation | cspId must be UUID. |
| Action on receipt | (1) Revoke CSP eligibility for all zones (TE-04). (2) Remove CSP from all zone supply calculations. (3) Recompute redundancy state for all affected zones. (4) Emit CSP_ZONE_ELIGIBILITY (REVOKED) for each zone. (5) If any zone now has zero eligible CSPs, evaluate ZONE_SUPPLY_PRESSURE / ZONE_INACTIVE criteria. |
| Guard condition | cspId has eligibility records. |
| Guard failure behavior | Unknown CSP or already revoked: return 200 (idempotent -- terminal event on already-processed entity). LOG_EXIT_COMPLETED_ALREADY_PROCESSED. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | Exited CSP |
| exitType | Enum | Yes | VOLUNTARY / B1 / B2 |
| exitReasonCode | String | Yes | Reason |
| riskStateAtExit | String | Yes | Risk state at exit |
| integrityFlag | String | Yes | Integrity flag |
| fpvTypes | JSON Array | Yes | FPV types |
| exitFinancialStatus | Enum | Yes | CLEAN / RESIDUAL_DUE / WRITTEN_OFF |
| completedAt | Instant | Yes | Timestamp |

---

### Consumed event: SINGLE_PROVIDER_CONTINUITY_ACTIVE

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/single-provider-continuity-active |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. cspId must be UUID. |
| Action on receipt | Record continuity mode for zone. Track single-provider status. Start P152 monitoring. Used for ZONE_SUPPLY_DEFICIT_PERSISTING evaluation. |
| Guard condition | zoneId exists. |
| Guard failure behavior | Unknown zone: return 422 + LOG_UNKNOWN_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone in continuity mode |
| cspId | UUID | Yes | Single provider CSP |
| continuityCap | Integer | Yes | P46 x P140 |
| effectiveAt | Instant | Yes | Timestamp |

---

### Consumed event: ZONE_SUPPLY_DEFICIT_SIGNAL

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/zone-supply-deficit-signal |
| State derivation | SEQUENCE-DEPENDENT -- zone must be ACTIVE to transition to SUPPLY_CONSTRAINED. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. triggerReason must be valid. |
| Action on receipt | Transition zone state: ACTIVE -> SUPPLY_CONSTRAINED (TZ-06). Emit ZONE_DEFINITION (updated zoneStatus=SUPPLY_CONSTRAINED). Emit ZONE_SUPPLY_ACTION_REQUIRED (supply need signal to NS5 — CCS responsibility ends at emission). Emit ZONE_CAPACITY_DEFICIT_CONFIRMED. **Ordering note:** All events published atomically within the same @Transactional block. Dispatch order not guaranteed. Consumers must be order-independent. |
| Guard condition | Zone is ACTIVE. |
| Guard failure behavior | Zone not ACTIVE (already SUPPLY_CONSTRAINED or other state): return 200 (idempotent) + LOG_DEFICIT_SIGNAL_ON_NON_ACTIVE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone with supply deficit |
| eligibleCspCount | Integer | Yes | Current eligible count |
| triggerReason | Enum | Yes | SINGLE_PROVIDER |
| signaledAt | Instant | Yes | Timestamp |

---

### Consumed event: P46_BREACH_BY_CONTINUITY

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/p46-breach-by-continuity |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. cspId must be UUID. capValue must be > 0. currentCount must be > capValue. |
| Action on receipt | (1) Create/update breach tracking record. (2) Start P145 timer if new breach. (3) Surface overage to visibility (not displayed as healthy capacity). |
| Guard condition | zoneId exists. cspId has cap record for zone. |
| Guard failure behavior | Unknown zone/CSP-zone pair: return 422 + LOG_UNKNOWN_ZONE or LOG_UNKNOWN_CSP_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone of breach |
| cspId | UUID | Yes | CSP above cap |
| currentCount | Integer | Yes | Current connection count |
| capValue | Integer | Yes | P46 cap at breach |
| breachReason | Enum | Yes | CONTINUITY_EXCEPTION |
| breachedAt | Instant | Yes | Timestamp |

---

### Consumed event: ZONE_REDUNDANCY_PRESSURE

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/zone-redundancy-pressure |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. dominantCspId must be UUID. dominantSharePct must be > P56 and <= 100. If dominantSharePct <= P56, reject with LOG_BELOW_PRESSURE_THRESHOLD and return 200 (no-op). |
| Action on receipt | Advisory only. Update zone_redundancy monitoring state (set tier1_triggered_at if not already set). No binding response. No state transition. No timer started. |
| Guard condition | zoneId exists in zones table. |
| Guard failure behavior | Unknown zone: return 422 + LOG_UNKNOWN_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone under pressure |
| dominantCspId | UUID | Yes | CSP holding disproportionate share |
| dominantSharePct | Decimal | Yes | Share percentage > P56 |
| cycleId | String | Yes | Allocation cycle |
| assessedAt | Instant | Yes | Timestamp |

---

### Consumed event: ZONE_REDUNDANCY_CRITICAL

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /capacity/zone-redundancy-critical |
| State derivation | SEQUENCE-DEPENDENT -- must update zone_redundancy state and record tier2_trigger_cycle for remediation_deadline_check evaluation. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. dominantCspId must be UUID. dominantSharePct must be > P55. |
| Action on receipt | Binding. (1) Update zone_redundancy: set tier2_triggered_at, set tier2_trigger_cycle to current cycle. (2) Record tier2_trigger_cycle = current cycle in zone_redundancy table. remediation_deadline_check scheduler evaluates this field (INV-CCO-08 entry trigger). (3) Set remediation_plan_accepted = false. (4) Update redundancy_state to CONCENTRATED or SINGLE_CSP as appropriate. |
| Guard condition | zoneId exists in zones table. Zone must be ACTIVE or SUPPLY_CONSTRAINED. |
| Guard failure behavior | Unknown zone: return 422 + LOG_UNKNOWN_ZONE. Zone not in valid state: return 200 + LOG_REDUNDANCY_CRITICAL_ON_INVALID_STATE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone in critical redundancy |
| dominantCspId | UUID | Yes | CSP triggering Tier 2 |
| dominantSharePct | Decimal | Yes | Share percentage > P55 |
| remediationDeadlineCycle | String | Yes | Cycle by which plan must be submitted (current + P66) |
| cycleId | String | Yes | Current cycle at trigger |
| triggeredAt | Instant | Yes | Timestamp |

---

### Consumed event: ZONE_PIPELINE_STATUS

| Field | Value |
|---|---|
| Published by | NS5 (network-svc) |
| HTTP endpoint | POST /capacity/zone-pipeline-status |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is network-svc. Unauthorized -> 403. |
| Semantic validation | zoneId must exist. pipelinePresent must be boolean. candidateCount must be >= 0. |
| Action on receipt | Update zones table: set pipeline_present and candidate_count for the zone. If pipeline_present changes from false to true for a ZONE_INACTIVE zone, evaluate TZ-09 reversal criteria. |
| Guard condition | zoneId exists in zones table. |
| Guard failure behavior | Unknown zone: return 422 + LOG_UNKNOWN_ZONE. |
| Idempotency check | processed_events: eventId. Duplicate -> 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zoneId | String | Yes | Zone reference |
| pipelinePresent | Boolean | Yes | Whether an active CSP pipeline exists |
| candidateCount | Integer | Yes | Number of CSP candidates in pipeline |
| assessedAt | Instant | Yes | Timestamp |

---

---

## S6 -- Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| ZONE_CREATE | POST /capacity/zones | Ops Admin via API Gateway | zoneId (String), boundaryPolygon (JSON), classification (Enum: ZC-A/ZC-B/ZC-C) | zoneId unique. boundaryPolygon valid. No overlap with existing ACTIVE zones (INV-CCO-01). | Zone created in PROPOSED. ZONE_DEFINITION emitted. Return 201 + zoneId. |
| ZONE_ACTIVATE | POST /capacity/zones/{id}/activate | Ops Admin via API Gateway | zoneId (path) | Zone exists and is PROPOSED. | TZ-01. Zone -> ACTIVE. ZONE_DEFINITION emitted. Return 200. |
| ZONE_RETIRE | POST /capacity/zones/{id}/retire | Ops Admin via API Gateway | zoneId (path) | Zone exists and is ACTIVE. | TZ-04. Zone -> RETIRING. ZONE_DEFINITION emitted. Return 202. |
| ZONE_RESTRUCTURE | POST /capacity/zones/{id}/restructure | Ops Admin via API Gateway | zoneId (path), newBoundaryPolygon (JSON) | Zone exists and is ACTIVE. New boundary valid. No overlap. | TZ-02. Zone -> RESTRUCTURING. Return 202. |
| CSP_ZONE_AUTHORIZE | POST /capacity/eligibility | Ops Admin via API Gateway | cspId (UUID), zoneId (String) | CSP exists. Zone exists and is ACTIVE. No existing AUTHORIZED or PENDING record for (cspId, zoneId). | TE-01 evaluation initiated. If passes: AUTHORIZED, CSP_ZONE_ELIGIBILITY emitted, initial cap P65 set, CAPACITY_CAP_UPDATED emitted. Return 201. |
| CROSS_ZONE_DIRECTIVE_CREATE | POST /capacity/directives | Ops Admin via API Gateway | sourceZoneId (String), targetZoneId (String), eligibleCsps (UUID[]), directiveReason (String), validityPeriod (Integer days), assessmentId (UUID) | Both zones exist. validityPeriod <= P70. assessmentId unique. eligibleCsps non-empty. | Directive created. CROSS_ZONE_DIRECTIVE emitted. Return 201 + directiveId. |
| REMEDIATION_PLAN_SUBMIT | POST /capacity/remediation-plans | Ops Admin via API Gateway | zoneId (String), actionType (String), executionTimeline (String), milestones (JSON[]), expectedOutcome (String) | zoneId has active Tier 2 signal. Plan includes actionType + timeline + milestones + expected outcome. | Plan recorded. Submission constitutes acceptance. Deadline timer reset. remediation_plan_accepted = true. Return 202. |

| DEVICE_CAP_QUERY | GET /capacity/{zoneId}/csp/{cspId}/device-cap | ACS (custody-svc) via service-to-service | zoneId (path, String), cspId (path, UUID) | zoneId must exist. cspId must have eligibility record for zoneId. | Read-only query. No state change. No event published. Return 200 + { cap: Integer, current: Integer, available: Integer, zoneClassification: String }. cap = P46 cap for this CSP-zone. current = active_connection_count. available = cap - current. zoneClassification = zone's ZC-A/ZC-B/ZC-C. |

**Authorization for DEVICE_CAP_QUERY:** ServiceAuthorizationFilter verifies caller is custody-svc via Permit.io. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND.

**Dedup rules:** ZONE_CREATE: dedup on zoneId -- if zone already exists, return 200 + existing zone. CSP_ZONE_AUTHORIZE: dedup on (cspId, zoneId) -- if already AUTHORIZED, return 200 + existing record. CROSS_ZONE_DIRECTIVE_CREATE: dedup on assessmentId -- if already created, return 200 + existing directive. DEVICE_CAP_QUERY: N/A -- read-only, no dedup needed.

---

## S6B -- Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL -- no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| Zone Status | GET /capacity/zone/{zone_id}/status | Ops Admin via API Gateway | `{ data: { zone_id, zone_state, active_connections, active_csps, redundancy_level, supply_state, pipeline_present }, metadata: { data_freshness: "real-time", last_updated_at: <last zone state event timestamp>, service: "capacity-svc", version: "1.4" } }` | Current zone capacity snapshot. No mutation. |
| Zone List | GET /capacity/zones?status={status} | Ops Admin via API Gateway | `{ data: [ { zone_id, zone_state, active_connections, active_csps, classification } ], metadata: { data_freshness: "real-time", last_updated_at: <last zone state event timestamp>, service: "capacity-svc", version: "1.4" } }` | Paginated (offset + limit, default limit 20). Filterable by zone state. No mutation. |
| Zone CSPs | GET /capacity/zone/{zone_id}/csps | Ops Admin via API Gateway | `{ data: [ { csp_id, eligibility_state, active_connections, capacity_cap, effective_coverage } ], metadata: { data_freshness: "real-time", last_updated_at: <last zone state event timestamp>, service: "capacity-svc", version: "1.4" } }` | Paginated (offset + limit, default limit 20). CSPs authorized for zone. No mutation. |

**Suppression:** Ops-only. NO CSP App or Customer App endpoints for capacity reads.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized -> 403.

**Error handling:**
- zone_id not found -> 404 + LOG_ZONE_NOT_FOUND.
- Invalid pagination params -> 400 + LOG_INVALID_PAGINATION.

---

## S7 -- Idempotency Rules

| Operation | Idempotency key | Dedup mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle CL_CONNECTION_ACTIVATED | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle CL_CONNECTION_PAUSED | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle CL_DEACTIVATION_INITIATED | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle ALLOC_STATE_ROUTING_FAILURE | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle ALLOC_STATE_ZONE_SUPPLY | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle QUAL_STATE_NON_COMPLIANT | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle QUAL_STATE_AT_RISK | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle QUAL_STATE_COMPLIANT | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle EXIT_ABORTED | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle EXIT_INITIATED | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle EXIT_COMPLETED | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle SINGLE_PROVIDER_CONTINUITY_ACTIVE | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle ZONE_SUPPLY_DEFICIT_SIGNAL | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle P46_BREACH_BY_CONTINUITY | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle ZONE_REDUNDANCY_PRESSURE | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle ZONE_REDUNDANCY_CRITICAL | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle ZONE_PIPELINE_STATUS | event.eventId | processed_events check | Return 200. DUPLICATE_EVENT_DISCARDED. No state change. |
| ZONE_CREATE command | zoneId (business key) | Check zones table | Return 200 + existing zone. |
| CSP_ZONE_AUTHORIZE command | cspId + zoneId (business key) | Check csp_zone_eligibility table | Return 200 + existing record. |
| CROSS_ZONE_DIRECTIVE_CREATE command | assessmentId (business key) | Check cross_zone_directives table | Return 200 + existing directive. |
| Publish CAPACITY_CAP_UPDATED | cspId + zoneId + triggerReason + effectiveCycle | processed_events check | Skip publication. DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CSP_ZONE_ELIGIBILITY | cspId + zoneId + eligibilityState + effectiveCycle | processed_events check | Skip publication. DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish ZONE_DEFINITION | zoneId + zoneVersion | processed_events check | Skip publication. DUPLICATE_PUBLICATION_SUPPRESSED. |

**Processed events table schema:** per template (event_id, idempotency_key, handler_name, processed_at).

---

## S8 -- Failure Handling

| Failure scenario | Type | State after | Event published | HTTP code | Log code | Recovery |
|---|---|---|---|---|---|---|
| Guard condition fails (wrong zone state for transition) | Domain | Unchanged | NONE | 422 | LOG_GUARD_VIOLATION | Caller investigates. |
| Duplicate inbound event | Validation | Unchanged | NONE | 200 | DUPLICATE_EVENT_DISCARDED | None needed. |
| Invalid payload -- required field missing | Validation | Unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects. |
| Unrecognized event type / unmapped endpoint | Validation | Unchanged | NONE | 404 | LOG_UNLISTED_EVENT_RECEIVED | Caller investigates. |
| Unauthorized inbound call | Infrastructure | Unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert -- routing registry misconfiguration. |
| Zone not found | Validation | N/A | NONE | 422 | LOG_UNKNOWN_ZONE | Caller verifies zoneId. |
| CSP-zone pair not found | Validation | N/A | NONE | 422 | LOG_UNKNOWN_CSP_ZONE | Caller verifies cspId + zoneId. |
| CSP not found | Validation | N/A | NONE | 422 | LOG_UNKNOWN_CSP | Caller verifies cspId. |
| Zone overlap detected (INV-CCO-01) | Domain | Unchanged | NONE | 400 | LOG_ZONE_OVERLAP_VIOLATION | Caller adjusts boundary. |
| Duplicate zone definition (same zoneId) | Validation | Unchanged | NONE | 200 | LOG_DUPLICATE_ZONE_DEFINITION | None -- dedup returns existing. |
| Cap expansion criteria not met | Domain | Unchanged | NONE | N/A (internal) | LOG_EXPANSION_CRITERIA_NOT_MET | Normal -- criteria not met this cycle. |
| Cap contraction criteria not met | Domain | Unchanged | NONE | N/A (internal) | LOG_CONTRACTION_CRITERIA_NOT_MET | Normal -- criteria not met this cycle. |
| Remediation deadline exceeded (INV-CCO-08) | Domain | Unchanged | STRUCTURAL_NON_COMPLIANCE | N/A (timer) | LOG_REMEDIATION_DEADLINE_EXCEEDED | Late remediation accepted but flagged. |
| Eligibility inconsistency (FM-CCO-05) | Domain | Unchanged | ELIGIBILITY_INCONSISTENCY | N/A (internal) | LOG_ELIGIBILITY_INCONSISTENCY | DAS sees zero capability. Initiate review. |
| Active connection count underflow on decrement | Validation | Count stays 0 | NONE | 200 | LOG_COUNT_UNDERFLOW | Idempotent -- likely duplicate decrement event. |
| Coverage computation data missing | Domain | Unchanged | NONE | 422 | LOG_COVERAGE_DATA_MISSING | Degraded mode: S4 condition (3) disabled. |
| Timer fires for stale state (zone already transitioned) | Domain | Unchanged | NONE | N/A | LOG_TIMER_STALE_SKIP | None -- normal concurrent behavior. |
| ZONE_PIPELINE_STATUS never received for zone | Infrastructure | pipeline_present defaults to false | NONE | N/A | LOG_PIPELINE_STATUS_NEVER_RECEIVED | Default pipeline_present = false. ZONE_INACTIVE guard proceeds with conservative assumption (no pipeline). |
| Quality OS unavailable (FM-CCO-01) | Infrastructure | Cap calibration paused | NONE | N/A | LOG_QUALITY_UNAVAILABLE | Resume when restored. No retroactive adjustments. |
| D&A OS data unavailable (FM-CCO-02) | Infrastructure | Redundancy assessment paused | NONE | N/A | LOG_DAS_UNAVAILABLE | Resume when restored. Last-known data. |
| ZONE_SUPPLY_ACTION_REQUIRED emission failure | Infrastructure | Zone in SUPPLY_CONSTRAINED (state committed). Event persisted in outbox. | ZONE_SUPPLY_ACTION_REQUIRED persisted but not dispatched. | N/A | LOG_SUPPLY_ACTION_DISPATCH_FAILED | Modulith retries on restart. Zone state is correct; only dispatch is delayed. |
| Outbound dispatch fails | Infrastructure | State written. Event persisted. | Event published. | N/A | LOG_DISPATCH_INCOMPLETE | Modulith retries on restart. |
| State write fails (DB error) | Infrastructure | Unchanged (tx rolled back) | NONE (rolled back) | 500 | LOG_STATE_WRITE_FAILED | Caller retries. |
| Breach duration timeout (P145) | Domain | Unchanged | CAPACITY_BREACH_CRITICAL | N/A (timer) | LOG_BREACH_CRITICAL_EMITTED | DAS forced to stop allocation. |
| Retiring duration timeout (P146) | Domain | Recomputed from current supply | Recomputed zone state event | N/A (timer) | LOG_RETIRING_MAX_EXCEEDED | Full recomputation. |

---

## S9 -- Persistence Model

### 9.1 -- State Store

Tables defined in S3.3 above: `zones`, `csp_zone_eligibility`, `csp_zone_caps`, `zone_redundancy`, `effective_coverage`, `cross_zone_directives`, `breach_tracking`.

**Row-level audit trigger:** Yes -- `zones`, `csp_zone_eligibility`, `csp_zone_caps` are state machine root entities.

### 9.2 -- Audit Log

**Table: `zones_audit_log`**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| zone_id | VARCHAR | FK to zones |
| from_status | VARCHAR | Status before change |
| to_status | VARCHAR | Status after change |
| trigger_event_id | UUID | Event that caused change |
| trigger_event_type | VARCHAR | Event type |
| source_service | VARCHAR | Service that emitted trigger |
| changed_at | TIMESTAMP WITH TIME ZONE | When change occurred |
| metadata | JSONB | Additional context |

**Table: `eligibility_audit_log`**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| csp_id | UUID | FK to csp_zone_eligibility |
| zone_id | VARCHAR | Zone reference |
| from_state | VARCHAR | Prior eligibility state |
| to_state | VARCHAR | New eligibility state |
| trigger_event_id | UUID | Event that caused change |
| trigger_event_type | VARCHAR | Event type |
| source_service | VARCHAR | Service |
| changed_at | TIMESTAMP WITH TIME ZONE | When |
| metadata | JSONB | Context |

**Table: `cap_audit_log`**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| csp_id | UUID | FK to csp_zone_caps |
| zone_id | VARCHAR | Zone reference |
| from_cap | INTEGER | Prior cap value |
| to_cap | INTEGER | New cap value |
| trigger_reason | VARCHAR | EXPANSION / CONTRACTION / INITIAL / FREEZE / RESET |
| trigger_event_id | UUID | Event that caused change |
| changed_at | TIMESTAMP WITH TIME ZONE | When |
| metadata | JSONB | Context (cycle_id, load_ratio, qualifying_cycles, etc.) |

**Table constraints:** No UPDATE or DELETE grants for audit tables. INSERT only. Database triggers enforce immutability.

### 9.3 -- Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. INSERT on publishEvent(), marked complete after dispatch. Incomplete retried on restart. | Spring Modulith -- auto-created |
| `event_publication_archive` | Completed events for Fivetran CDC sync to Snowflake. Purged after retention. | Spring Modulith + cleanup |

**Event payload envelope -- DomainEvent interface (6 fields):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. |
| aggregateType | String | Yes | "Zone" or "CspZone" |
| actor | String | Yes | Propagation rule: if caused by inbound event (causationId non-null), propagate actor from causation event unless CCS is primary actor. |
| correlationId | String | Yes | Micrometer traceId via MDC. |
| causationId | String | No | eventId of inbound event. Null for root events (commands, timers). |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.4 -- Idempotency Store

Table: `processed_events` -- per S7. Key: event_id. Created via Flyway migration.

### 9.5 -- Flyway Migration Sequence

| Migration | Purpose | File |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables (zones, csp_zone_eligibility, csp_zone_caps, zone_redundancy, effective_coverage, cross_zone_directives, breach_tracking) | V2__create_domain_tables.sql |
| V3 | Audit tables (zones_audit_log, eligibility_audit_log, cap_audit_log) + triggers | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables (zone_status, csp_id + zone_id composite, eligibility_state, zone_classification) | V5__create_indexes.sql |
| V6 | Enum types (zone_status, eligibility_state, redundancy_state, zone_classification, coverage_state, directive_status, cap_state) | V6__create_enum_types.sql |
| V7 | Effective coverage seed data structure (subzone mapping) | V7__create_coverage_structure.sql |

**Modulith-managed tables (no Flyway -- auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## S10 -- Recovery Behavior

### 10.1 -- Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails | Spring Modulith marks event_publication row incomplete. On restart, Modulith re-triggers HttpRoutingPublisher for all incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true`. |
| This service crashes mid-transaction | PostgreSQL rolls back. State write and event_publication row atomically undone. | **None.** |
| This service restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries. | **None.** |
| Duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **S7 idempotency implementation required.** |

### 10.2 -- State Reconstruction

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. |

> **AGENT RULE:** Do not build a custom replay engine. processed_events check and idempotency behavior are sufficient for safe re-dispatch.

### 10.3 -- Partition Key

| Field | Value |
|---|---|
| Partition key | zone_id (for zone-scoped events) / csp_id (for csp-scoped events: ELIGIBILITY_INCONSISTENCY, CAPACITY_CAP_UPDATED) |
| Ordering key | occurredAt |

---

## S11 -- Conformance Tests

### 11.1 -- State transition tests (Zone)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-01 | PROPOSED -> ACTIVE | ZONE_ACTIVATE command | Zone state = ACTIVE. ZONE_DEFINITION emitted with zoneStatus=ACTIVE. | TZ-01 |
| T-02 | ACTIVE -> RESTRUCTURING | ZONE_RESTRUCTURE command | Zone state = RESTRUCTURING. | TZ-02 |
| T-03 | RESTRUCTURING -> ACTIVE | Restructure completes | Zone state = ACTIVE (new version). ZONE_DEFINITION emitted with incremented zoneVersion. | TZ-03 |
| T-04 | ACTIVE -> RETIRING | ZONE_RETIRE command | Zone state = RETIRING. ZONE_DEFINITION emitted. No new allocations. | TZ-04 |
| T-05 | RETIRING -> RETIRED | active_connection_count = 0 | Zone state = RETIRED (terminal). ZONE_DEFINITION emitted with zoneStatus=RETIRED. | TZ-05 |
| T-06 | ACTIVE -> SUPPLY_CONSTRAINED | ZONE_SUPPLY_DEFICIT_SIGNAL from DAS | Zone state = SUPPLY_CONSTRAINED. ZONE_CAPACITY_DEFICIT_CONFIRMED emitted. ZONE_SUPPLY_ACTION_REQUIRED emitted. ZONE_DEFINITION emitted with zoneStatus=SUPPLY_CONSTRAINED. | TZ-06 |
| T-07 | SUPPLY_CONSTRAINED -> ACTIVE | Supply recovery | Zone state = ACTIVE. ZONE_SUPPLY_RECOVERY_DETECTED emitted. ZONE_DEFINITION emitted with zoneStatus=ACTIVE. | TZ-07 |
| T-08 | SUPPLY_CONSTRAINED -> ZONE_INACTIVE | P135 criteria met | Zone state = ZONE_INACTIVE. ZONE_INACTIVE_DECLARED emitted. ZONE_DEFINITION emitted with zoneStatus=ZONE_INACTIVE. | TZ-08 |
| T-09 | ZONE_INACTIVE -> ACTIVE | CSP onboarded or pipeline detected | Zone state = ACTIVE. ZONE_INACTIVE_REVERSED emitted. ZONE_DEFINITION emitted with zoneStatus=ACTIVE. | TZ-09 |
| T-10 | RETIRING -> ACTIVE (P146 recomputation) | P146 timeout, supply still exists | Zone state recomputed to ACTIVE. ZONE_DEFINITION emitted with zoneStatus=ACTIVE. | TZ-10 |
| T-11 | RETIRE command on non-ACTIVE zone | ZONE_RETIRE on SUPPLY_CONSTRAINED | 422 returned. LOG_ZONE_RETIRE_GUARD_FAILED. | Guard |
| T-12 | RETIRED -> any | Any event on RETIRED zone | 422 returned. Terminal state. | Terminal |
| T-13 | Zone overlap on create | ZONE_CREATE with overlapping boundary | 400 returned. LOG_ZONE_OVERLAP_VIOLATION. | INV-CCO-01 |

### 11.1B -- State transition tests (Eligibility)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-14 | PENDING -> AUTHORIZED | CSP_ZONE_AUTHORIZE, all criteria pass | eligibility_state = AUTHORIZED. CSP_ZONE_ELIGIBILITY emitted. Cap set to P65. CAPACITY_CAP_UPDATED emitted. | TE-01 |
| T-15 | AUTHORIZED -> SUSPENDED | Pattern-based suspension trigger | eligibility_state = SUSPENDED. CSP_ZONE_ELIGIBILITY emitted. | TE-02 |
| T-16 | SUSPENDED -> AUTHORIZED | P68 COMPLIANT cycles | eligibility_state = AUTHORIZED. CSP_ZONE_ELIGIBILITY emitted. | TE-03 |
| T-17 | AUTHORIZED -> REVOKED | Zone retiring or sustained failure | eligibility_state = REVOKED. CSP_ZONE_ELIGIBILITY emitted. | TE-04 |
| T-18 | REVOKED -> any (except fresh evaluation) | Any event on REVOKED | Rejected. REVOKED is terminal for current cycle. | Terminal |

### 11.1C -- State transition tests (Cap Calibration)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-19 | Cap expansion | P60 cycles COMPLIANT at >=80% | Cap increased by P61%. CAPACITY_CAP_UPDATED emitted with triggerReason=EXPANSION. | INV-CCO-04 |
| T-20 | Cap contraction | P62 cycles degraded at load >= P63 | Cap decreased by P64%. CAPACITY_CAP_UPDATED emitted with triggerReason=CONTRACTION. | INV-CCO-05 |
| T-21 | Cap freeze on NON_COMPLIANT | QUAL_STATE_NON_COMPLIANT | cap_state = FROZEN. No expansion. No contraction. Qualifying cycles preserved. | S5 QUAL_STATE_NON_COMPLIANT |
| T-22 | Contraction floor hit | Contraction would push below P65 | Cap set to P65. LOG_CAP_FLOOR_HIT. | INV-CCO-16 |
| T-23 | Second floor hit in P73 window | Two floor hits in P73 cycles | Eligibility review initiated. LOG_ELIGIBILITY_REVIEW_INITIATED. | INV-CCO-16 |
| T-24 | Expansion while Tier 3 active | DAS has growth throttle, CSP qualifies for expansion | Cap expands. Throttle is DAS concern, not CCS. | TRD-CCO-10 |

### 11.1D -- Active connection count tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-25 | Increment on activation | CL_CONNECTION_ACTIVATED | active_connection_count +1 for (cspId, zoneId). load_ratio recomputed. | S5 |
| T-26 | Decrement on pause | CL_CONNECTION_PAUSED | active_connection_count -1 for (cspId, zoneId). | S5 |
| T-27 | Decrement on deactivation (from ACTIVE) | CL_DEACTIVATION_INITIATED (reason=USER_DEACTIVATION_REQUEST) | active_connection_count -1 (was ACTIVE). | S5 |
| T-28 | No decrement on deactivation (from PAUSED) | CL_DEACTIVATION_INITIATED (reason=PAUSE_DURATION_EXCEEDED) | active_connection_count unchanged (already decremented on pause). | S5 |
| T-29 | Increment on resume | CL_CONNECTION_ACTIVATED (activationSource=RESUME) | active_connection_count +1 (was PAUSED, now ACTIVE). | S5 |

### 11.1E -- Exit + Coverage tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-30 | EXIT_INITIATED -> COVERAGE_STATE computation | EXIT_INITIATED for CSP in zone | COVERAGE_STATE_ALTERNATE_AVAILABLE emitted. CSP excluded from redundancy calculations. | INV-CCO-17 |
| T-31 | COVERAGE_STATE = TRUE | Aggregate headroom >= P67 x exiting CSP connections | coverageState = true. | INV-CCO-14 |
| T-32 | COVERAGE_STATE = FALSE | Aggregate headroom < P67 threshold | coverageState = false. | INV-CCO-14 |
| T-33 | Mutual alternate exclusion | Two CSPs exiting same zone | Neither counts as alternate for the other. Both excluded from coverage computation. | INV-CCO-17 |
| T-34 | EXIT_COMPLETED -> eligibility revoked | EXIT_COMPLETED | All zone eligibilities revoked. CSP_ZONE_ELIGIBILITY (REVOKED) emitted per zone. | S5 |
| T-35 | EXIT_ABORTED -> CSP re-included | EXIT_ABORTED | CSP re-included in supply calculations. Exit exclusion removed. | S5 |

### 11.1F -- Device cap query tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-36 | GET device-cap returns correct values for known zone/CSP | GET /capacity/{zoneId}/csp/{cspId}/device-cap with AUTHORIZED CSP in ACTIVE zone | 200 + { cap: P46 value, current: active_connection_count, available: cap - current, zoneClassification: zone classification }. No state change. No event published. | S6 DEVICE_CAP_QUERY |
| T-37 | GET device-cap for unknown zone | GET /capacity/{unknownZoneId}/csp/{cspId}/device-cap | 422 + LOG_UNKNOWN_ZONE. | S6 guard |
| T-38 | GET device-cap for unknown CSP-zone pair | GET /capacity/{zoneId}/csp/{unknownCspId}/device-cap | 422 + LOG_UNKNOWN_CSP_ZONE. | S6 guard |
| T-39 | GET device-cap unauthorized caller | GET /capacity/{zoneId}/csp/{cspId}/device-cap from non-custody-svc | 403 + LOG_UNAUTHORIZED_INBOUND. | S6 authorization |

### 11.2 -- Event emission tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| E-01 | Duplicate inbound -- same eventId | Same event twice | Second: 200, no state change, no event published | S7 |
| E-02 | Payload matches ESR | Trigger any event emission | Event in event_publication has exactly S4 fields | S4 |
| E-03 | publishEvent() inside @Transactional | Trigger transition | event_publication row and state row same transaction | S4 |
| E-04 | CAPACITY_CAP_UPDATED on expansion | Cap calibration expansion | Emitted with triggerReason=EXPANSION, correct newCap/previousCap | S4 |
| E-05 | ZONE_DEFINITION on every zone state change | Any TZ transition | ZONE_DEFINITION emitted with correct zoneVersion | S4 |
| E-06 | STRUCTURAL_NON_COMPLIANCE on deadline exceeded | P66 exceeded without plan | Emitted with correct cyclesOverdue | S4, INV-CCO-08 |

### 11.3 -- Idempotency tests

Per template. Every endpoint receives duplicate dispatch. Second: 200, no change, DUPLICATE_EVENT_DISCARDED logged.

### 11.4 -- Boundary violation tests

| # | Test | Expected | Prohibition |
|---|---|---|---|
| B-01 | Attempt direct JDBC to another service's DB | Connection fails -- RDS blocks | S2 -- no cross-DB |
| B-02 | Attempt RestClient bypassing HttpRoutingPublisher | 403 from receiving service | S2 -- no direct HTTP |
| B-03 | Attempt to publish event not owned by CCS | Event Authority guard rejects | S2 -- event authority |
| B-04 | publishEvent() outside @Transactional | Spring Modulith throws exception | S2 -- transactional |
| B-05 | Attempt manual cap override | No endpoint exists. Return 404. | INV-CCO-03 |
| B-06 | Attempt allocation recommendation | No allocation endpoints exist. | INV-CCO-13 |

### 11.5 -- Schema invention tests

| # | Test | Expected |
|---|---|---|
| S-01 | State store contains no fields beyond S9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond S4 (20 CANONICAL events) | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond S5 and S6 | API surface diff = zero unlisted endpoints |
| S-04 | Zone state machine contains exactly 7 states | State enum = exactly 7 values |
| S-05 | No unlisted inbound event handlers | Endpoint mapping diff = zero unlisted handlers |
| S-06 | No unlisted dependencies | Dependency diff = zero |
| S-07 | Event authority validation for all 20 CANONICAL events | Emitter match = 100% per ESR |
| S-08 | Replay safety classification enforced on all events | Classification coverage = 100% |
| S-09 | No INTERNAL events exist for CCS | Internal event leak = zero. All 20 events are CANONICAL. |
| S-10 | Parameter access: service reads only P55-P73, P135, P144-P152 | Config access diff = zero unlisted parameters |

### 11.6 -- Authorization tests

| # | Test | Expected |
|---|---|---|
| A-01 | Unauthorized service call | 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Missing X-Source-Service header | 403. |
| A-03 | connection-svc to POST /capacity/connection-activated | Passes. Handler executes. |
| A-04 | allocation-svc to POST /capacity/zone-supply | Passes. Handler executes. |
| A-05 | quality-svc to POST /capacity/quality-non-compliant | Passes. Handler executes. |
| A-06 | exit-svc to POST /capacity/exit-initiated | Passes. Handler executes. |
| A-07 | Authorized service to unmapped endpoint | 404. LOG_UNLISTED_EVENT_RECEIVED. |
| A-12 | quality-svc to POST /capacity/quality-at-risk | Passes. Handler executes. |
| A-13 | quality-svc to POST /capacity/quality-compliant | Passes. Handler executes. |
| A-08 | custody-svc to GET /capacity/{zoneId}/csp/{cspId}/device-cap | Passes. Handler returns cap data. |
| A-09 | allocation-svc to POST /capacity/zone-redundancy-pressure | Passes. Handler executes. |
| A-10 | allocation-svc to POST /capacity/zone-redundancy-critical | Passes. Handler executes. |
| A-11 | network-svc to POST /capacity/zone-pipeline-status | Passes. Handler executes. |

### 11.7 -- Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 3 | CLS -> DAS -> CCS | 3.1: CL_CONNECTION_ACTIVATED -> CCS increments active count. 3.2: ALLOC_STATE_ZONE_SUPPLY -> CCS updates supply snapshot. 3.3: Cap calibration at cycle boundary. | CCS consumes CL events for active count, DAS events for supply state, emits cap/eligibility events to DAS. |
| Chain 8 | Exit Lifecycle -> CCS Coverage | 8.1: EXIT_INITIATED -> CCS computes COVERAGE_STATE_ALTERNATE_AVAILABLE. 8.2: EXIT_COMPLETED -> CCS revokes eligibility, recomputes redundancy. | CCS receives exit events, computes coverage truth, emits eligibility and supply signals. |
| Chain 10 | Supply Deficit Lifecycle | 10.1: ZONE_SUPPLY_DEFICIT_SIGNAL -> SUPPLY_CONSTRAINED. 10.2: Recovery -> ZONE_SUPPLY_RECOVERY_DETECTED. 10.3: P135 -> ZONE_INACTIVE_DECLARED. | CCS manages zone supply deficit state machine. |

**Reference document:** Chain Integration Test Spec v2.0

### 11.8 -- Precedence tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| P-01 | ZONE_INACTIVE supersedes SUPPLY_CONSTRAINED | ZONE_INACTIVE entry criteria met while SUPPLY_CONSTRAINED | Zone -> ZONE_INACTIVE. ZONE_INACTIVE_DECLARED emitted. | S3.2 precedence |
| P-02 | Concurrent cap expansion + freeze | QUAL_STATE_NON_COMPLIANT arrives during expansion evaluation | Freeze takes precedence. No expansion. | Cap freeze rule |
| P-03 | P145 breach timeout + breach resolution | Breach resolves just as timer fires | Timer guard skips (breach resolved). No CAPACITY_BREACH_CRITICAL. | Timer stale skip |

### 11.9 -- Timer + event race tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| R-01 | Breach timer fires after breach resolved | P46_BREACH_BY_CONTINUITY resolved, timer fires late | Timer guard: breach already resolved. LOG_TIMER_STALE_SKIP. No event. | S2C timer guard |
| R-02 | Zone exits RETIRING before P146 timer | Zone transitions out of RETIRING, timer fires | Timer guard: zone no longer RETIRING. LOG_TIMER_STALE_SKIP. | S2C timer guard |
| R-03 | Remediation plan accepted after STRUCTURAL_NON_COMPLIANCE | Plan accepted post-emission | STRUCTURAL_NON_COMPLIANCE already emitted. Plan acceptance clears flag for future cycles. | INV-CCO-08 |

### 11.10 -- Adversarial scenario tests

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-01 | ZONE_REDUNDANCY_CRITICAL and EXIT_COMPLETED arrive simultaneously — CSP exits while zone is already critical | EXIT_COMPLETED triggers eligibility revocation (CSP_ZONE_ELIGIBILITY → REVOKED) and active_connection_count recomputation. ZONE_REDUNDANCY_CRITICAL already emitted for zone. Both events processed sequentially under zone_id partition ordering. Eligibility revocation proceeds; redundancy state recomputed to SINGLE_CSP or NO_SUPPLY. No double-count of supply loss because coverage computation excludes exiting CSP (S1-S5 filter already active from EXIT_INITIATED). | INV-CCO-17 (No Mutual Alternate Counting — CSP in exit-active states excluded from alternate supply computation) + INV-CCO-14 (Coverage computed from system-verifiable data only) | 1. Seed zone with 2 CSPs, one already EXIT_INITIATED (redundancy = CONCENTRATED). 2. Dispatch EXIT_COMPLETED and ZONE_REDUNDANCY_CRITICAL within same event batch. 3. Assert: eligibility revoked for exiting CSP, redundancy recomputed to SINGLE_CSP, no duplicate ZONE_REDUNDANCY_CRITICAL emission, COVERAGE_STATE_ALTERNATE_AVAILABLE recomputed with exiting CSP excluded. |
| ADV-02 | CL_CONNECTION_ACTIVATED and CL_DEACTIVATION_INITIATED arrive for same connection in rapid succession — count increment immediately followed by decrement | CL_CONNECTION_ACTIVATED increments active_connection_count for (cspId, zoneId). CL_DEACTIVATION_INITIATED (from ACTIVE) decrements it. Both processed sequentially under connection_id partition ordering. Net effect: count returns to original. Load ratio recomputed twice. No breach triggered by transient spike because P145 breach timer requires sustained continuity, not instantaneous spike. | INV-CCO-03 (Cap is system-set, no manual override) + S5 partition ordering (connection_id guarantees sequential processing) + P145 (breach by continuity timer prevents instantaneous false breach) | 1. Set CSP active_connection_count = P46 - 1 (one below cap). 2. Dispatch CL_CONNECTION_ACTIVATED (count → P46). 3. Immediately dispatch CL_DEACTIVATION_INITIATED for same connection. 4. Assert: final active_connection_count = P46 - 1, no CAPACITY_BREACH_CRITICAL emitted, load_ratio recomputed correctly after each event, no P46_BREACH_BY_CONTINUITY flag set. |
| ADV-03 | CAPACITY_BREACH_CRITICAL emitted but DAS has already started reallocation — breach signal during active remediation | CCS emits CAPACITY_BREACH_CRITICAL (P145 breach timer expired, over-cap persists). DAS independently detects over-cap via ALLOC_STATE and has begun reallocation. CCS does not track DAS remediation state — CCS emits structural facts. DAS is idempotent on breach signals. Duplicate breach signal during active remediation is safe: DAS ignores if reallocation already in progress. CCS forced-stop (cap freeze + no new allocations) applies regardless of DAS state. | INV-CCO-13 (CCS does not influence allocation decisions — DAS is sole allocation authority) + INV-CCO-12 (Cap contraction is forward-effective only, does not trigger reallocation of existing connections) | 1. Set CSP over P46 cap. Start P145 timer. 2. Simulate DAS reallocation in progress (external state — not CCS concern). 3. Let P145 expire, CCS emits CAPACITY_BREACH_CRITICAL. 4. Assert: CAPACITY_BREACH_CRITICAL emitted exactly once, cap frozen (no expansion possible), CCS does not emit any allocation directive, forced-stop applied to new allocations only, existing connections unaffected per INV-CCO-12. |

### 11.10b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-CV-01 | ZONE_REDUNDANCY_CRITICAL emitted but DAS never submits remediation plan AND P66 timer fires simultaneously with new CSP onboarding — race between deadline and resolution | Zone Z1 has ZONE_REDUNDANCY_CRITICAL emitted (CSP-A holds > P55 share). P66 remediation deadline timer is counting down. A new CSP (CSP-B) completes onboarding and receives AUTHORIZED eligibility in zone Z1 via TE-01. This changes the redundancy computation: CSP-A's share may now drop below P55 with the additional eligible CSP. Simultaneously, the P66 remediation_deadline_check timer fires (deadline reached, no REMEDIATION_PLAN_SUBMITTED received). Two things compete: (a) the new eligibility may resolve the CONCENTRATED state, clearing the remediation obligation; (b) the timer fires STRUCTURAL_NON_COMPLIANCE because no plan was submitted. If the timer fires before the eligibility event processes, a STRUCTURAL_NON_COMPLIANCE is emitted for a zone whose structural problem is already resolving. | **INV-CCO-08 (Remediation deadline):** `guardRemediationDeadline()` checks three conditions: (1) remediation_plan_accepted = false, (2) current_cycle > tier2_trigger_cycle + P66, AND (3) redundancy_state is NOT REDUNDANT. If redundancy_state = REDUNDANT (condition resolved by new CSP onboarding), the timer guard skips with LOG_TIMER_STALE_SKIP — no STRUCTURAL_NON_COMPLIANCE emitted. If timer fires first and redundancy is still CONCENTRATED, STRUCTURAL_NON_COMPLIANCE is emitted (correct — snapshot accurate). Both orderings produce correct behavior for their point-in-time snapshot. **§2C Timer guard pattern:** All timer jobs re-evaluate preconditions before acting. | (1) Seed zone Z1 with CSP-A holding 80% of connections (> P55). Emit ZONE_REDUNDANCY_CRITICAL. (2) Advance to P66 - 1 cycle. No REMEDIATION_PLAN_SUBMIT received. (3) In the final cycle, dispatch CSP_ZONE_ELIGIBILITY(AUTHORIZED) for CSP-B in Z1 AND let P66 timer fire concurrently. (4a) If eligibility processes first: assert redundancy recomputed to REDUNDANT, guardRemediationDeadline() finds redundancy_state = REDUNDANT, LOG_TIMER_STALE_SKIP logged, no STRUCTURAL_NON_COMPLIANCE emitted. (4b) If timer fires first: assert STRUCTURAL_NON_COMPLIANCE emitted correctly (redundancy_state still CONCENTRATED at evaluation), then eligibility processes and redundancy resolves for future cycles. (5) In both cases, assert no permanent inconsistency — zone converges to correct redundancy state. |
| ADV-CV-02 | Two CL_DEACTIVATION_INITIATED events arrive for the same connection_id — duplicate deactivation | CL_DEACTIVATION_INITIATED for connection C1 (previous_state = ACTIVE) arrives and is processed: active_connection_count for (CSP-A, Z1) decrements by 1. A second CL_DEACTIVATION_INITIATED arrives for the same connection C1 (duplicate dispatch from CLS or Spring Modulith retry with a different event_id). If the second event also decrements, active_connection_count is reduced by 2 for a single deactivation — understating the CSP's actual active connections. This could cause load_ratio to drop artificially, preventing legitimate cap expansion (INV-CCO-04 requires >= 80% load), or worse, triggering a false floor-hit if count drops to P65. | **§7 Idempotency (event_id + entity_id):** processed_events table deduplicates on event_id + entity_id (connection_id). If both events carry the same event_id, the second is discarded. **§5 CL_DEACTIVATION_INITIATED semantic validation:** CCS tracks connection state internally. After the first deactivation processes, CCS marks the connection as deactivated in its internal tracking. The second event, even if it has a different event_id, finds the connection already deactivated — handler applies tolerant processing: return 200, LOG_DEACTIVATION_ALREADY_PROCESSED, no decrement. **INV-CCO-03 (Cap is system-set):** Even if a count error occurred, cap is derived from system-verifiable data; downstream recalibration on next cycle would detect the discrepancy. | (1) Seed CSP-A in Z1 with active_connection_count = 10. Connection C1 is ACTIVE. (2) Send CL_DEACTIVATION_INITIATED for C1 with previous_state = ACTIVE. Assert: active_connection_count decrements to 9. (3) Send CL_DEACTIVATION_INITIATED for C1 again (same event_id). Assert: processed_events dedup triggers, return 200, count remains 9. (4) Send CL_DEACTIVATION_INITIATED for C1 with different event_id. Assert: internal tracking shows C1 already deactivated, return 200, LOG_DEACTIVATION_ALREADY_PROCESSED, count remains 9. (5) Verify load_ratio computed correctly from count = 9 (not 8). |
| ADV-CV-03 | CAPACITY_CAP_UPDATED reduces cap below current active connection count — retroactive cap violation | CSP-A in Z1 has active_connection_count = 45 and current cap = 50. Quality state degrades: P62 consecutive degradation cycles met, load_ratio >= P63. CCS contraction logic fires: new_cap = 50 - (50 * P64%) = 50 - 2.5 = 47 (rounded). Cap updated to 47. But active_connection_count = 45 is still below 47, so no over-cap. Now consider: active_connection_count = 48 and cap contracts from 50 to 47. CSP is now over-cap (48 > 47). If CCS immediately emits CAPACITY_BREACH_CRITICAL, existing connections are disrupted. If CCS triggers reallocation, INV-CCO-12 is violated (contraction must not trigger reallocation of existing connections). The cap contraction creates an instant breach state without the CSP having done anything wrong — the system moved the goalpost. | **INV-CCO-12 (Cap contraction is forward-effective only):** Cap contraction updates the cap value but does NOT trigger reallocation of existing connections. The over-cap state after contraction is handled differently from organic over-cap growth: existing connections are grandfathered. No CAPACITY_BREACH_CRITICAL is emitted for contraction-induced over-cap — only for sustained organic over-cap per P145 breach-by-continuity timer. **INV-CCO-16 (Contraction floor):** `guardContractionFloor()` ensures new_cap >= P65. Cap cannot contract below the structural floor. **P145 breach timer:** P46_BREACH_BY_CONTINUITY requires sustained over-cap for P145 days. Contraction-induced over-cap starts the timer, but natural attrition (connections deactivating) typically resolves the over-cap before P145 expires. | (1) Seed CSP-A with active_connection_count = 48, current cap = 50. (2) Trigger cap contraction (P62 cycles met, load >= P63). New cap = 47. (3) Assert: CAPACITY_CAP_UPDATED emitted with newCap = 47. (4) Assert: active_connection_count = 48 > newCap = 47 (over-cap state). (5) Assert: NO immediate CAPACITY_BREACH_CRITICAL emitted (contraction-induced over-cap is not an instant breach). (6) Assert: NO reallocation event emitted (INV-CCO-12 — forward-effective only). (7) Assert: P145 breach-by-continuity timer starts. (8) Deactivate 2 connections (count drops to 46 < 47). Assert: P145 timer clears, no CAPACITY_BREACH_CRITICAL. (9) Verify contraction cannot push below P65: attempt contraction when cap = P65. Assert: cap remains P65, LOG_CAP_FLOOR_HIT logged. |

### 11.11 -- Remediation plan submission tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| RP-01 | Valid submission resets deadline | REMEDIATION_PLAN_SUBMIT command with valid zoneId, actionType, executionTimeline, milestones for zone with active ZONE_REDUNDANCY_CRITICAL and pending deadline | Deadline timer reset. pending_non_compliance flag cleared. remediation_plan_accepted = true in zone_redundancy. Return 202. | S6 REMEDIATION_PLAN_SUBMIT, INV-CCO-08 |
| RP-02 | Invalid submission does not reset deadline | REMEDIATION_PLAN_SUBMIT command with missing actionType or executionTimeline or milestones | Submission rejected. Deadline NOT reset. Rejection reason logged. Return 400. | S6 command validation |
| RP-03 | Duplicate submission logged, no extension | Second REMEDIATION_PLAN_SUBMIT for same zone in same remediation cycle after first valid receipt | LOG_DUPLICATE_REMEDIATION_PLAN logged. No further deadline extension. remediation_plan_accepted remains true. Return 200. | S6 same-cycle duplicate rule |
| RP-04 | Deadline expiry without submission emits STRUCTURAL_NON_COMPLIANCE | Zone with active ZONE_REDUNDANCY_CRITICAL, P66 cycles elapse, no REMEDIATION_PLAN_SUBMIT received | remediation_deadline_check timer fires. remediation_plan_accepted = false. STRUCTURAL_NON_COMPLIANCE emitted with correct cyclesOverdue. structural_non_compliance_emitted = true. | INV-CCO-08, S4 STRUCTURAL_NON_COMPLIANCE |
| RP-05 | Submission = acceptance (no separate acceptance step) | REMEDIATION_PLAN_SUBMIT command with valid plan | Plan recorded. remediation_plan_accepted = true immediately on valid submission. No separate /accept endpoint needed. Deadline timer reset. Return 202. | B-01 remediation fix |

### 11.12 -- Redundancy handler tests (v1.2)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| RH-01 | ZONE_REDUNDANCY_PRESSURE consumed as advisory | ZONE_REDUNDANCY_PRESSURE from DAS for zone Z1 with CSP-A > P56 share | zone_redundancy.tier1_triggered_at set. No state transition. No binding response. No timer started. Return 200. | A-01 fix: CCS consumes, not emits |
| RH-02 | ZONE_REDUNDANCY_PRESSURE duplicate discarded | Same ZONE_REDUNDANCY_PRESSURE eventId dispatched twice | Second: 200, DUPLICATE_EVENT_DISCARDED, no tier1_triggered_at update. | S7 idempotency |
| RH-02b | ZONE_REDUNDANCY_PRESSURE rejected when below P56 threshold | ZONE_REDUNDANCY_PRESSURE from DAS with dominantSharePct <= P56 | Return 200 (no-op). LOG_BELOW_PRESSURE_THRESHOLD. No tier1_triggered_at update. zone_redundancy unchanged. | F-04 fix: P56 validation |
| RH-03 | ZONE_REDUNDANCY_CRITICAL consumed and records tier2_trigger_cycle | ZONE_REDUNDANCY_CRITICAL from DAS for zone Z1 with CSP-A > P55 share | zone_redundancy updated: tier2_triggered_at set, tier2_trigger_cycle = current cycle, remediation_plan_accepted = false. remediation_deadline_check scheduler will evaluate tier2_trigger_cycle on next run. Return 200. | A-01 fix: INV-CCO-08 entry trigger |
| RH-04 | ZONE_REDUNDANCY_CRITICAL on non-ACTIVE zone | ZONE_REDUNDANCY_CRITICAL for zone in RETIRED state | Return 200. LOG_REDUNDANCY_CRITICAL_ON_INVALID_STATE. No state change. | Guard: zone must be ACTIVE or SUPPLY_CONSTRAINED |
| RH-05 | ZONE_REDUNDANCY_CRITICAL followed by remediation submission within P66 | ZONE_REDUNDANCY_CRITICAL, then REMEDIATION_PLAN_SUBMIT before deadline | remediation_plan_accepted = true. Timer guard skips on next fire. No STRUCTURAL_NON_COMPLIANCE. | INV-CCO-08 |
| RH-06 | ZONE_REDUNDANCY_CRITICAL followed by deadline expiry without plan | ZONE_REDUNDANCY_CRITICAL, P66 cycles elapse, no plan submitted | STRUCTURAL_NON_COMPLIANCE emitted. structural_non_compliance_emitted = true. | INV-CCO-08 |

### 11.13 -- Supply signal tests (v1.2)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| SS-01 | ZONE_SUPPLY_ACTION_REQUIRED emitted on SUPPLY_CONSTRAINED entry | ZONE_SUPPLY_DEFICIT_SIGNAL from DAS for ACTIVE zone | Zone -> SUPPLY_CONSTRAINED. ZONE_CAPACITY_DEFICIT_CONFIRMED emitted. ZONE_SUPPLY_ACTION_REQUIRED emitted with correct deficitType, eligibleCspCount, activeConnectionCount. | C-01 fix + TZ-06 |
| SS-02 | ZONE_SUPPLY_ACTION_REQUIRED not emitted if zone already SUPPLY_CONSTRAINED | ZONE_SUPPLY_DEFICIT_SIGNAL for already SUPPLY_CONSTRAINED zone | Return 200 (idempotent). LOG_DEFICIT_SIGNAL_ON_NON_ACTIVE. No duplicate ZONE_SUPPLY_ACTION_REQUIRED. | TZ-06 guard |
| SS-03 | ZONE_SUPPLY_ACTION_REQUIRED emission failure does not block state transition | SUPPLY_CONSTRAINED entry with dispatch failure | Zone state = SUPPLY_CONSTRAINED (committed). ZONE_SUPPLY_ACTION_REQUIRED in event_publication (persisted). Modulith retries dispatch. LOG_SUPPLY_ACTION_DISPATCH_FAILED. | S8 failure path |

### 11.14 -- Pipeline status tests (v1.2)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| PS-01 | ZONE_PIPELINE_STATUS updates zone record | ZONE_PIPELINE_STATUS with pipelinePresent=true, candidateCount=3 | zones.pipeline_present = true. zones.candidate_count = 3. Return 200. | B-02 fix |
| PS-02 | ZONE_PIPELINE_STATUS triggers ZONE_INACTIVE reversal | ZONE_PIPELINE_STATUS with pipelinePresent=true for ZONE_INACTIVE zone | TZ-09 evaluated. If reversal criteria met: zone -> ACTIVE, ZONE_INACTIVE_REVERSED emitted with reversalReason=PIPELINE_DETECTED. | B-02 fix + TZ-09 |
| PS-03 | ZONE_PIPELINE_STATUS for unknown zone | ZONE_PIPELINE_STATUS with unknown zoneId | Return 422 + LOG_UNKNOWN_ZONE. | S5 guard |
| PS-04 | ZONE_PIPELINE_STATUS never received -- default behavior | Zone that never received ZONE_PIPELINE_STATUS | pipeline_present defaults to false. candidate_count defaults to 0. ZONE_INACTIVE guard proceeds with conservative assumption. | B-02 fallback |

### 11.15 -- ZONE_INACTIVE guard tests (v1.2)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| ZI-01 | ZONE_INACTIVE requires active_connections = 0 AND pipeline_present = false | SUPPLY_CONSTRAINED zone with active_connections = 0, pipeline_present = false, P135 cycles met | Zone -> ZONE_INACTIVE. ZONE_INACTIVE_DECLARED emitted. | B-02 fix: TZ-08 guard |
| ZI-02 | ZONE_INACTIVE blocked by active connections | SUPPLY_CONSTRAINED zone with active_connections = 5, pipeline_present = false, P135 cycles met | Zone stays SUPPLY_CONSTRAINED. LOG_INACTIVE_ENTRY_GUARD_FAILED. active_connections > 0 blocks entry. | B-02 fix: TZ-08 guard |
| ZI-03 | ZONE_INACTIVE blocked by pipeline presence | SUPPLY_CONSTRAINED zone with active_connections = 0, pipeline_present = true, P135 cycles met | Zone stays SUPPLY_CONSTRAINED. LOG_INACTIVE_ENTRY_GUARD_FAILED. pipeline_present = true blocks entry. | B-02 fix: TZ-08 guard |
| ZI-04 | ZONE_INACTIVE blocked by both conditions | SUPPLY_CONSTRAINED zone with active_connections > 0, pipeline_present = true | Zone stays SUPPLY_CONSTRAINED. Both conditions fail. | B-02 fix: TZ-08 guard |

### 11.16 -- P55/P56 parameter alignment tests (v1.2)

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| PP-01 | P55 is Tier 2 CRITICAL threshold | CSP share = P55 + 1% | ZONE_REDUNDANCY_CRITICAL consumed from DAS. tier2_trigger_cycle recorded in zone_redundancy. | A-04 fix: P55 = CRITICAL |
| PP-02 | P56 is Tier 1 PRESSURE threshold | CSP share = P56 + 1% but < P55 | ZONE_REDUNDANCY_PRESSURE consumed from DAS. Advisory only. No timer. | A-04 fix: P56 = PRESSURE |
| PP-03 | P55 > P56 invariant | Parameter values | P55 (CRITICAL) > P56 (PRESSURE). CRITICAL threshold is stricter (higher %) than PRESSURE. | OS §4.4 alignment |

### 11.17 -- Adversarial scenario tests (v1.2)

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-04 | ZONE_REDUNDANCY_CRITICAL consumed from DAS while zone is transitioning to SUPPLY_CONSTRAINED -- race between redundancy signal and supply deficit | Zone Z1 is ACTIVE. ZONE_SUPPLY_DEFICIT_SIGNAL and ZONE_REDUNDANCY_CRITICAL arrive near-simultaneously. If deficit processes first, zone -> SUPPLY_CONSTRAINED. Then ZONE_REDUNDANCY_CRITICAL arrives for a SUPPLY_CONSTRAINED zone. CCS must still process the redundancy signal (SUPPLY_CONSTRAINED is a valid state for redundancy tracking). P66 timer starts. Both signals are independent structural facts. | INV-CCO-08 (remediation deadline applies regardless of zone supply state) + S5 ZONE_REDUNDANCY_CRITICAL guard (accepts ACTIVE or SUPPLY_CONSTRAINED). | (1) Seed ACTIVE zone Z1. (2) Dispatch ZONE_SUPPLY_DEFICIT_SIGNAL and ZONE_REDUNDANCY_CRITICAL in rapid succession. (3) If deficit first: assert zone = SUPPLY_CONSTRAINED, then ZONE_REDUNDANCY_CRITICAL processes, P66 timer starts. (4) If redundancy first: assert P66 timer starts, then zone -> SUPPLY_CONSTRAINED. (5) Both orderings: zone has SUPPLY_CONSTRAINED state AND active P66 timer. No lost signal. |
| ADV-06 | ZONE_REDUNDANCY_CRITICAL arrives while zone already in remediation cycle — double-timer risk | Zone Z1 already has an active P66 remediation deadline from a prior ZONE_REDUNDANCY_CRITICAL. A second ZONE_REDUNDANCY_CRITICAL arrives (same or different dominant CSP). CCS must NOT create a second P66 timer or reset the existing deadline. The existing remediation cycle continues undisturbed. | INV-CCO-08 (single remediation cycle per zone at a time). First valid REMEDIATION_PLAN_SUBMITTED resets deadline; second ZONE_REDUNDANCY_CRITICAL does not. | (1) Seed zone Z1 with active P66 timer (tier2_trigger_cycle set). (2) Dispatch second ZONE_REDUNDANCY_CRITICAL for Z1. (3) Assert: no new P66 timer created. (4) Assert: existing tier2_trigger_cycle unchanged. (5) Assert: LOG_REDUNDANCY_CRITICAL_DURING_ACTIVE_REMEDIATION logged. (6) Existing deadline cycle continues. |
| ADV-05 | Pipeline status arrives for ZONE_INACTIVE zone with candidateCount = 0 | ZONE_PIPELINE_STATUS with pipelinePresent = true but candidateCount = 0. Per CC OS v1.4: reversal triggers on pipeline_present = true alone. candidateCount is informational — does not gate TZ-09 reversal. | CC OS v1.4: ZONE_INACTIVE reversal requires pipeline_present = true only. candidateCount-based guard removed (OI-CCS-08 resolved). | (1) Seed ZONE_INACTIVE zone. (2) Dispatch ZONE_PIPELINE_STATUS with pipelinePresent = true, candidateCount = 0. (3) Assert: pipeline_present updated to true, candidate_count = 0. (4) Assert: TZ-09 reversal IS triggered (pipeline_present = true is sufficient). (5) Zone transitions to ACTIVE. ZONE_INACTIVE_REVERSED emitted. |

---

### 11.9b -- Pre-Code Translation Validation Checklist (v1.2)

Before code generation begins, the following validation checks must pass:

| # | Check | Validation method | Pass criteria |
|---|---|---|---|
| PCV-01 | All consumed events have matching S2C Approved Input entries | Cross-reference S5 consumed event list against S2C input table | Every S5 event appears in S2C. Zero orphans. |
| PCV-02 | All emitted events have ESR authority match | Cross-reference S4 emitted events against ESR Event Authority Registry | Every S4 event has CCS as authorized emitter in ESR. Zero mismatches. |
| PCV-03 | All S3.2 transitions have corresponding S11 test coverage | Cross-reference TZ-01 through TZ-10 against S11.1 tests | Every transition ID has at least one test. Zero untested transitions. |
| PCV-04 | All S1 invariants have guard function implementations referenced | Cross-reference INV-CCO-01 through INV-CCO-19 against S11 tests | Every invariant has at least one test. Zero untested invariants. |
| PCV-05 | All S3.4 parameters referenced in code are in the parameter table | Grep generated code for P-number references | Every P-number in code exists in S3.4. Zero phantom parameters. |
| PCV-06 | S4 event count matches S0 declaration | Count distinct emitted events in S4 | Count = 20 (per S0 declaration). |
| PCV-07 | S5 consumed event count matches S2C input count (event type) | Count distinct consumed events in S5 vs S2C event inputs | Counts match. Zero orphan handlers. |
| PCV-08 | All S7 idempotency entries cover all S5 consumed events | Cross-reference S7 rows against S5 event list | Every consumed event has S7 idempotency row. Zero gaps. |
| PCV-09 | ZONE_DEFINITION zoneStatus enum covers all S3.1 zone states | Compare S4 ZONE_DEFINITION zoneStatus enum against S3.1 state list | Exact match: 7 states. |
| PCV-10 | P55/P56 parameter alignment | Verify P55 (CRITICAL) > P56 (PRESSURE) in all guards and trigger conditions | No swap detected. CRITICAL threshold > PRESSURE threshold. |

---

## S12 -- Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption | Resolution |
|---|---|---|---|---|---|
| OI-CCS-01 | S3.4 | P55, P56, P57, P58, P73 marked "Symbolic" in SPR. Numeric defaults needed before code gen. | Yes (for code gen, not spec) | Use conservative defaults: P55=70%, P56=60%, P57=85%, P58=2, P73=6 cycles. Log WARN at startup. | OPEN -- Satyam to provide values. |
| OI-CCS-02 | S3.4 | P135, P144-P152 marked TBD. Defaults needed for code gen. | Yes (for code gen, not spec) | Use conservative defaults per Rule 8: P135=4 cycles, P144=3 cycles, P145=45 days, P146=6 cycles, P147=10, P148=75%, P149=3, P150=2, P151=21 days, P152=60 days. Log WARN. | OPEN -- Satyam to calibrate. |
| OI-CCS-03 | S5 | CL_DEACTIVATION_INITIATED does not carry previous_state field in ESR v2.19 payload. CCS needs to know whether previous state was ACTIVE or PAUSED to determine decrement behavior. | **RESOLVED** | N/A | RESOLVED v1.1: CL_DEACTIVATION_INITIATED payload now includes explicit `previous_state` field (Enum: ACTIVE / PAUSED). CCS consumes directly -- no inference needed. |
| OI-CCS-04 | S6 | Remediation plan acceptance workflow (who accepts, what triggers acceptance) not defined in OS doc. | **RESOLVED** | N/A | RESOLVED v1.2: Submission constitutes acceptance. No separate /accept endpoint. Valid plan submission resets deadline timer and sets remediation_plan_accepted = true. |
| OI-CCS-05 | S6 | Cross-ref OI-ACS-02: ACS needs device-cap query from CCS for ordering gate. | **RESOLVED** | N/A | GET /capacity/{zoneId}/csp/{cspId}/device-cap endpoint now formally documented in S6. |
| OI-CCS-06 | S3.4 | P55 (CCO_N_ZONE_REDUNDANCY_CRITICAL) numeric default needed. P55 must be > P56. Relationship between P55 and P56 must be enforced at startup. | Yes (for code gen, not spec) | P55=70%, P56=60%. Validate P55 > P56 at startup or fail fast. | OPEN -- Satyam to confirm values. |
| OI-CCS-07 | S4 | v1.3 cleanup: struck-through ZONE_REDUNDANCY_PRESSURE and ZONE_REDUNDANCY_CRITICAL emission blocks removed from §4 entirely. These events are DAS-emitted; CCS consumes them in §5. Struck-through blocks retained in v1.2 for traceability, now fully removed. | No | N/A | RESOLVED v1.3. |
| OI-CCS-08 | S3.2 (TZ-09) | ZONE_INACTIVE reversal candidateCount guard. | No | N/A | **RESOLVED v1.4:** SD decision — candidateCount > 0 guard removed from TZ-09. Reversal triggers on pipeline_present = true alone. candidateCount-based reversal guard deferred to v2 evaluation — add to CC OS if operational experience shows pipeline_present alone is insufficient. ADV-05 updated. |

**Section status:**
- [ ] All blocking issues resolved
- [x] All temporary assumptions approved by Satyam -- PENDING
- [ ] Section marked CLEAR -- approved for build

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in CC OS v1.4 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

This build spec is a faithful translation of CC OS v1.4 (LOCKED), ESR v2.19 (LOCKED), SPR v1.17 (LOCKED), RR v1.10 (LOCKED), and Scaffold v2.16 (LOCKED). No behavior has been invented, inferred, or extrapolated beyond what is explicitly stated in those source documents.

The code generation agent must not:
- Invent behavior to fill gaps in this spec. Flag gaps instead.
- Add endpoints, events, states, or parameters not listed in this spec.
- Interpret OS intent -- only translate explicit OS rules.
- Add "helpful" features, optimizations, or convenience methods not specified.
- Resolve ambiguity by guessing. Flag ambiguity and stop.

If any section of this spec contradicts a source document, the source document prevails and the agent must flag the contradiction.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## S13 -- Template Gate Condition Verification

All 17 gate conditions verified:

- [x] S12 is CLEAR -- no blocking open issues remain (OI-CCS-01/02 blocking for code gen only, not spec)
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers remain
- [x] Every S8 failure row has structured log code
- [x] Every S1 invariant has enforcement mechanism and violation pattern
- [x] S2C Approved Inputs complete -- all input types listed (including ZONE_PIPELINE_STATUS)
- [x] S2C Timer Detail complete (9 timers, 30-min intervals)
- [x] S3.4 Parameter Bindings lists all 29 SPR parameters (P55-P73: 19, P135: 1, P144-P152: 9)
- [x] Every S4 event has Classification (CANONICAL, FACT class) and Replay safety (REPLAY-SAFE) -- 20 events
- [x] Every S5 consumed event has State derivation and Semantic validation -- 17 consumed events
- [x] Every S5 endpoint has authorization check
- [x] Every S5 endpoint has idempotency check
- [x] S9.5 Flyway migrations listed with file names
- [x] S11.7 Chain test coverage declared
- [x] S11.9b Pre-Code Translation Validation Checklist present
- [x] No Invention Declaration — signed by SD1, OS→Spec trace table complete, all rows TRACED

---

## S14 -- Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 21, 2026 | Initial build spec. Capacity & Coverage OS v1.2 (LOCKED). Template v2.4. ESR v2.19. SPR v1.16. Scaffold v2.9. 21 emitted events, 12 consumed events. 7 zone states, 4 eligibility states, 4 redundancy states, 5 cap events. 29 SPR parameters. 7 domain tables + 3 audit tables. 9 timer jobs. 35 state transition tests + 6 emission tests + 13 schema/authorization/precedence/race tests. 4 open issues (2 blocking for code gen). |
| v1.1 | March 23, 2026 | Part B decisions (Adit cross-review): (CCS-F02) CL_DEACTIVATION_INITIATED now consumes explicit `previous_state` field (Enum: ACTIVE/PAUSED) instead of inferring from deactivationReason. Decrement logic updated: ACTIVE -> decrement, PAUSED -> skip, unknown -> LOG_UNKNOWN_PREVIOUS_STATE + skip (conservative). OI-CCS-03 resolved. (CCS-F03) New consumed event REMEDIATION_PLAN_SUBMITTED from DAS: first valid receipt resets deadline timer, duplicates logged (LOG_DUPLICATE_REMEDIATION_PLAN), invalid submissions do not reset deadline. Deadline expiry without valid submission emits STRUCTURAL_NON_COMPLIANCE. 4 new conformance tests (RP-01 through RP-04). Consumed event count: 12 -> 13. |
| v1.2 | March 23, 2026 | Consultant failure cluster rewrite (3 clusters + structural). **Cluster A (Event System):** (A-01) ZONE_REDUNDANCY_PRESSURE and ZONE_REDUNDANCY_CRITICAL removed from CCS emission -- CCS consumes these from DAS, not emits. Added as consumed events in S5 with handlers. ZONE_REDUNDANCY_PRESSURE = advisory (update monitoring state). ZONE_REDUNDANCY_CRITICAL = binding (sets tier2_trigger_cycle, starts P66 deadline timer). (A-03) DAS added as required routing target for ZONE_CAPACITY_DEFICIT_CONFIRMED and ZONE_SUPPLY_RECOVERY_DETECTED. (A-04) P55/P56 alignment verified: P55 = Tier 2 CRITICAL, P56 = Tier 1 PRESSURE per OS §4.4. New: ZONE_SUPPLY_ACTION_REQUIRED emitted event added (ESR v2.19, consumer = NS5). Emitted on SUPPLY_CONSTRAINED entry. **Cluster B (State Machine):** (B-01) Removed "pending acceptance" language -- submission = acceptance. Updated INV-CCO-08, S5 handler, S6 command, timer logic, OI-CCS-04 resolved. (B-02) ZONE_PIPELINE_STATUS added to S2C approved inputs. pipeline_present + candidate_count added to zones table. ZONE_PIPELINE_STATUS handler in S5. ZONE_INACTIVE guard updated: requires active_connections = 0 AND pipeline_present = false. S8 fallback: default pipeline_present = false if never received. (B-03) ZONE_DEFINITION zoneStatus enum expanded to all 7 zone states. **Cluster C (Policy Translation):** (C-01) S0 boundary updated: CCS signals supply need, does not execute. TZ-06 action: emit ZONE_SUPPLY_ACTION_REQUIRED, CCS responsibility ends at emission. S8 failure path for emission failure. **Structural:** PENDING AMENDMENT STOP RULE added to cover page. OS Reference column added to S3.2 transitions. Event class FACT applied to all S4 events. S11.9b Pre-Code Translation Validation Checklist added. No Invention Declaration section added. **Tests:** 6 redundancy handler tests (RH-01 to RH-06), 3 supply signal tests (SS-01 to SS-03), 4 pipeline status tests (PS-01 to PS-04), 4 ZONE_INACTIVE guard tests (ZI-01 to ZI-04), 1 remediation fix test (RP-05), 3 P55/P56 tests (PP-01 to PP-03), 2 adversarial tests (ADV-04, ADV-05). 3 new authorization tests (A-09 to A-11). Emitted event count: 21 -> 20. Consumed event count: 13 -> 16. **Cover:** OS version CC OS v1.4, ESR v2.19, SPR v1.18, Scaffold v2.11. |
| v1.3 | March 23, 2026 | CCS audit fix batch (20 findings). **Blockers:** (F-01) Removed REMEDIATION_PLAN_SUBMITTED consumed event block from §5 — all handling stays in §6 REMEDIATION_PLAN_SUBMIT command only. Updated RP test references to §6. (F-02) ZONE_DEFINITION trigger condition expanded from TZ-01–TZ-05 to TZ-01–TZ-10 (all zone state changes). ZONE_DEFINITION emission added to ZONE_SUPPLY_DEFICIT_SIGNAL handler, zone_inactive_check timer, ZONE_SUPPLY_RECOVERY_DETECTED path. Tests T-06 through T-10 updated to assert ZONE_DEFINITION emitted. (F-03) Replaced all "Start P66 timer" language with database-state language: tier2_trigger_cycle recorded in zone_redundancy, remediation_deadline_check scheduler evaluates this field. Updated §2C timer description and RH-03. (F-04) P56 validation added to ZONE_REDUNDANCY_PRESSURE handler (dominantSharePct must be > P56). P55 open item OI-CCS-06 added. Test RH-02b added for below-threshold rejection. (F-08) TZ-08 guard rewritten to explicitly name all three conditions: active_connection_count = 0 AND pipeline_present = false AND zone_inactive_persistence_cycles >= P135. (F-09) remediation_plan_accepted description fixed: "True after first valid plan submission (submission = acceptance per INV-CCO-08)." (F-13) TZ-06 action clarification rewritten: both ZONE_SUPPLY_ACTION_REQUIRED (to NS5) and ZONE_CAPACITY_DEFICIT_CONFIRMED (to DAS) emitted atomically. (F-15) Cover page versions updated: ESR v2.19, SPR v1.17, RR v1.10, Scaffold v2.12. All internal ESR references updated. **Risks:** (F-05) DAS added as required routing target for COVERAGE_SHRUNK and COVERAGE_RESTORED. (F-06) ZONE_SUPPLY_ACTION_REQUIRED assertion added to T-06. (F-07) Struck-through ZONE_REDUNDANCY_PRESSURE and ZONE_REDUNDANCY_CRITICAL emission blocks removed from §4 entirely. OI-CCS-07 added. (F-10) CAPACITY_BREACH_CRITICAL clarification added: does not directly change zone state — signals DAS; zone state changes only via ZONE_SUPPLY_DEFICIT_SIGNAL (TZ-06). Added to §4 and §2C breach_duration_check. (F-11) cap_calibration_check: note added that it also triggers redundancy state recomputation. (F-14) Ordering note added to ZONE_SUPPLY_DEFICIT_SIGNAL handler: events published atomically, dispatch order not guaranteed, consumers must be order-independent. (F-16) P146 OS cross-ref added: "OS name: P_ZONE_RETIRING_MAX (INV-CCO-18)." (F-17) is_exit_active BOOLEAN added to csp_zone_eligibility. EXIT_INITIATED sets true, EXIT_ABORTED clears. (F-18) QUAL_STATE_AT_RISK and QUAL_STATE_COMPLIANT consumed event handlers added. cap_freeze_active field added to csp_zone_caps. cap_calibration_check references cap_freeze_active. §2C inputs and §7 idempotency updated. (ADV-CV-01) guardRemediationDeadline() updated: checks redundancy_state is NOT REDUNDANT before emitting STRUCTURAL_NON_COMPLIANCE. ADV-CV-01 test updated. **Observations:** (F-12) P135 renamed from EX_ZONE_INACTIVE_PERSISTENCE to CAP_ZONE_INACTIVE_PERSISTENCE. OS cross-ref added. (F-19) OI-CCS-08 added: candidateCount > 0 reversal-then-re-entry path needs definition — raise to Satyam. (F-20) No action. **Counts:** Emitted: 20 (unchanged). Consumed: 16 -> 17 (-1 REMEDIATION_PLAN_SUBMITTED, +2 QUAL_STATE_AT_RISK/COMPLIANT). **Cover:** ESR v2.19, SPR v1.17, RR v1.10, Scaffold v2.12. |
| v1.4 | March 24, 2026 | SD Final Batch response. (1) OS reference CC OS v1.3→v1.4. (2) OI-CCS-08 RESOLVED: candidateCount > 0 guard removed from TZ-09 per SD decision — reversal triggers on pipeline_present = true alone. ADV-05 test updated to assert reversal IS triggered with candidateCount = 0. (3) P55 now OS-authorized in CC OS v1.4 §4.4 + §5 (resolves ungoverned parameter). (4) Cover: Scaffold v2.12→v2.15, ESR v2.19→v2.19. No Invention Declaration updated. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD1) | Mukul | 2026-03-24 | APPROVED |
| System Designer (cross-review) | Adit | 2026-03-23 | APPROVED |
| Architecture Governor | Satyam | 2026-03-24 | APPROVED |
| Consultant review | PASSED | 2026-03-24 | APPROVED |

**Spec status on sign-off:** APPROVED — SD signed off, consultant review passed.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to CC OS v1.4 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: PROPOSED | S3.1 | CC OS v1.4 §4.1 | TRACED |
| State: ACTIVE | S3.1 | CC OS v1.4 §4.1 | TRACED |
| State: RESTRUCTURING | S3.1 | CC OS v1.4 §4.1 | TRACED |
| State: RETIRING | S3.1 | CC OS v1.4 §4.1 | TRACED |
| State: RETIRED | S3.1 | CC OS v1.4 §4.1 | TRACED |
| State: SUPPLY_CONSTRAINED | S3.1 | CC OS v1.4 §4.3 | TRACED |
| State: ZONE_INACTIVE | S3.1 | CC OS v1.4 §4.3 | TRACED |
| Eligibility: PENDING / AUTHORIZED / SUSPENDED / REVOKED | S3.1B | CC OS v1.4 §4.2 | TRACED |
| Redundancy: REDUNDANT / CONCENTRATED / SINGLE_CSP / NO_SUPPLY | S3.1C | CC OS v1.4 §4.4 | TRACED |
| Emitted: ZONE_SUPPLY_PRESSURE | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: CSP_ZONE_ELIGIBILITY | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_DEFINITION | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_CLASSIFICATION | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: COVERAGE_STATE_ALTERNATE_AVAILABLE | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_INACTIVE_DECLARED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_INACTIVE_REVERSED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: CAPACITY_BREACH_CRITICAL | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_CAPACITY_DEFICIT_CONFIRMED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_SUPPLY_RECOVERY_DETECTED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: COVERAGE_SHRUNK | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: COVERAGE_RESTORED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_SUPPLY_DEFICIT_PERSISTING | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: CROSS_ZONE_DIRECTIVE | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_VIABILITY | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_CAPACITY_SATURATION | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: STRUCTURAL_NON_COMPLIANCE | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_SUPPLY_ACTION_REQUIRED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ELIGIBILITY_INCONSISTENCY | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: CAPACITY_CAP_UPDATED | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: CAP_UTILIZATION_SNAPSHOT | S4 | CC OS v1.4 §7.2 | TRACED |
| Emitted: ZONE_SUPPLY_PRESSURE (22nd — timer) | S4 | CC OS v1.4 §7.2 | TRACED |
| Inbound: CL_CONNECTION_ACTIVATED | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: CL_CONNECTION_PAUSED | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: CL_DEACTIVATION_INITIATED | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: ALLOC_STATE_ROUTING_FAILURE | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: ALLOC_STATE_ZONE_SUPPLY | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: QUAL_STATE_NON_COMPLIANT | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: QUAL_STATE_AT_RISK | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: QUAL_STATE_COMPLIANT | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: EXIT_ABORTED | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: EXIT_INITIATED | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: EXIT_COMPLETED | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: SINGLE_PROVIDER_CONTINUITY_ACTIVE | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: ZONE_SUPPLY_DEFICIT_SIGNAL | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: P46_BREACH_BY_CONTINUITY | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: ZONE_REDUNDANCY_PRESSURE | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: ZONE_REDUNDANCY_CRITICAL | S5 | CC OS v1.4 §7.1 | TRACED |
| Inbound: ZONE_PIPELINE_STATUS | S5 | CC OS v1.4 §7.1 | TRACED |
| Zone state machine (TZ-01 through TZ-10) | S3.2 | CC OS v1.4 §4.1, §4.3 | TRACED |
| Eligibility state machine (TE-01 through TE-05) | S3.2B | CC OS v1.4 §4.2 | TRACED |
| Params: P55-P73 (19 zone/capacity parameters) | S3.4 | CC OS v1.4 §5 | TRACED |
| Params: P135 (CAP_ZONE_INACTIVE_PERSISTENCE) | S3.4 | CC OS v1.4 §5 | TRACED |
| Params: P144-P152 (9 calibration parameters) | S3.4 | CC OS v1.4 §5 | TRACED |

---

*CCS Build Spec v1.4 | Capacity & Coverage Service | March 24, 2026 | Template v2.5*
