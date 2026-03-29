# Routing Registry v1.11

**Status:** DRAFT
**Date:** March 26, 2026
**Events:** 119 canonical + 3 internal events mapped (122 total)
**Source:** ESR v2.20 (119 canonical + 3 internal = 122 total), Scaffold v2.17 (13 services + 5 named surfaces)
**Convention:** POST /{domain}/{event-name-kebab-case}
**Post-Fix-1:** All former "RMS" consumer entries replaced with "projection layer" and marked `required: false` per Scaffold v2.7 SB-05 (no standalone RMS).
**v1.4 amendments:** EXIT_TRIGGER_USER_STATE_CHANGE consumer corrected (DAS → CLS, OI-XS-08 resolved). +2 new events: REMEDIATION_PLAN_SUBMITTED, SETTLEMENT_CORRECTION_ISSUED.
**v1.5 amendments:** +3 new PS withdrawal lifecycle events: WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED. Payment OS v1.8 amendment.
**v1.11 amendments:** v2.1 execution-layer alignment. (1) Routing rules updated for namastack-outbox dispatch model. (2) Redis JSON runtime structure added per event. (3) Old Modulith/@EventListener references replaced. (4) RR-03 semantics updated for outbox_records. (5) ESR dependency updated to v2.20.

---

## Routing Rules

1. **Required consumers** (`required: true`): Dispatch failure blocks event completion. namastack-outbox retries per service retry policy (default: exponential, max 5 retries). Used for consumers that drive state machine transitions or economic spine operations.
2. **Projection layer** (`required: false`): Dispatch is attempted but failure does not block emitting service. Each service builds its own projections in its `projection/` package. Visibility degrades gracefully.
3. **Self-consumed events**: INTERNAL events consumed by the emitting service have no routing entry for self-dispatch. They are processed within the service boundary and never enter outbox_records or HttpRoutingPublisher.
4. **Config/SPR layer events**: SYSTEM_CHANGE_NOTICE and CHANGE_ACKNOWLEDGED are emitted by NS4 (config-svc), a named surface. Delivered to CSP App via API Gateway.
5. **V2-01 reserved**: COMPLAINT_SUPPRESSION_SIGNAL is V2-reserved — not counted in the 119 canonical + 3 internal events and not routed in v1. Full detection deferred to V2-01 (Sep 2026 target).

---

## Complete Event Routing Table

| # | Event | Emitter | Class | Entity Scope | Consumer(s) | Required | Endpoint |
|---|-------|---------|-------|-------------|-------------|----------|----------|
| 1 | CL_CONNECTION_REQUESTED | CLS | Fact | connection | DAS (req), QS (req), projection layer | true | POST /allocations/connection-requested |
| 2 | CL_STATE_CHANGED | CLS | Internal | connection | CLS (self-consumed, audit trail) | false | — (INTERNAL: no external routing. Reclassified per CLS-B1.) |
| 3 | CL_CONNECTION_ACTIVATED | CLS | Fact | connection | CS (req), QS (req), CCS (req), CAES (req), projection layer | true | POST /compensation/connection-activated, POST /quality/connection-activated, POST /capacity/connection-activated, POST /access/connection-activated |
| 4 | CL_CONNECTION_PAUSED | CLS | Fact | connection | CCS (req), QS (req), CAES (req), projection layer | true | POST /capacity/connection-paused, POST /quality/connection-paused, POST /access/connection-paused |
| 5 | CL_DEACTIVATION_INITIATED | CLS | Fact | connection | CS (req), ACS (req), DAS (req), CCS (req), projection layer | true | POST /compensation/deactivation-initiated, POST /custody/deactivation-initiated, POST /allocations/deactivation-initiated, POST /capacity/deactivation-initiated |
| 6 | CL_CONNECTION_DEACTIVATED | CLS | Fact | connection | DAS (req), CS (req), QS (req), projection layer | true | POST /allocations/connection-deactivated, POST /compensation/connection-deactivated, POST /quality/connection-deactivated |
| 7 | CL_CSP_CHANGED | CLS | Fact | connection | CS (req), QS (req), projection layer | true | POST /compensation/csp-changed, POST /quality/csp-changed |
| 8 | PAUSE_DURATION_EXCEEDED | CLS | Internal | connection | CLS (self-consumed timer event) | false | — (INTERNAL: self-consumed within service boundary. No external routing.) |
| ~~9~~ | — | — | — | — | Row #9 removed — CUSTOMER_INSTALLATION_CONFIRMED (superseded by INSTALLATION_COMPLETE per Decision 2, March 2026). | — | — |
| 10 | REQUEST_EXPIRED | CLS | Fact | connection | DAS (req), projection layer | true | POST /allocations/request-expired |
| 11 | RECHARGE_EXPIRED | RV | Fact | connection | CLS (req) | true | POST /connections/recharge-expired |
| 12 | RECHARGE_CONFIRMED | RV | Fact | connection | CLS (req) | true | POST /connections/recharge-confirmed |
| 13 | ALLOCATION_ACCEPTED | DAS | Fact | connection | CLS (req) | true | POST /connections/allocation-accepted |
| 14 | REASSIGNMENT_COMPLETE | DAS | Fact | connection | CLS (req) | true | POST /connections/reassignment-complete |
| ~~15~~ | ~~OFFER_CREATED~~ | — | — | — | REMOVED — DAS-internal only, not canonical cross-service event | — | — |
| 16 | ALLOC_STATE_ROUTING_FAILURE | DAS | Fact | zone | XS (req), CCS (req), projection layer | true | POST /exit/routing-failure, POST /capacity/routing-failure |
| 17 | ALLOC_STATE_ZONE_SUPPLY | DAS | Fact | zone | XS, CCS (req), projection layer | true | POST /exit/zone-supply, POST /capacity/zone-supply |
| 18 | DECLINE_PATTERN | DAS | Fact | csp | QS (req), ES (req), projection layer | true | POST /quality/decline-pattern, POST /enforcement/decline-pattern |
| 19 | LOW_CONVERSION_PATTERN_DETECTED | DAS | Fact | csp | ES (req), projection layer | true | POST /enforcement/low-conversion-pattern-detected |
| 20 | SINGLE_PROVIDER_CONTINUITY_ACTIVE | DAS | Fact | zone | CCS (req), projection layer | true | POST /capacity/single-provider-continuity-active |
| 21 | ZONE_SUPPLY_DEFICIT_SIGNAL | DAS | Fact | zone | CCS (req), projection layer | true | POST /capacity/zone-supply-deficit-signal |
| 22 | P46_BREACH_BY_CONTINUITY | DAS | Fact | zone | CCS (req), projection layer | true | POST /capacity/p46-breach-by-continuity |
| 23 | EMERGENCY_OVERRIDE_ACTIVATED | DAS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 24 | EMERGENCY_OVERRIDE_EXPIRED | DAS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 25 | QUAL_STATE_AT_RISK | QS | Fact | csp | ES (req), DAS (req), CIS (req), XS, projection layer | true | POST /enforcement/quality-at-risk, POST /allocations/quality-at-risk, POST /intervention/qual-state-at-risk, POST /exit/quality-at-risk |
| 26 | QUAL_STATE_NON_COMPLIANT | QS | Fact | csp | ES (req), DAS (req), CIS (req), CCS, projection layer | true | POST /enforcement/quality-non-compliant, POST /allocations/quality-non-compliant, POST /intervention/qual-state-non-compliant, POST /capacity/quality-non-compliant |
| 27 | QUAL_STATE_COMPLIANT | QS | Fact | csp | ES (req), CIS (req), projection layer | true | POST /enforcement/quality-compliant, POST /intervention/qual-state-compliant |
| 28 | EVALUATION_CYCLE_CLOSED | QS | Fact | csp | ES (req), CS (req), projection layer | true | POST /enforcement/evaluation-cycle-closed, POST /compensation/evaluation-cycle-closed |
| 29 | TELEMETRY_RELIABILITY_BREACH | QS | Fact | csp | ES (req), projection layer | true | POST /enforcement/telemetry-reliability-breach |
| 30 | COMPLAINT_VOLUME_ANOMALY_FLAG | QS | Fact | csp | projection layer | false | — (projection layer non-required; visibility only) |
| 31 | CUSTOMER_RATING_SUBMITTED | QS | Fact | connection | projection layer | false | — (self-consumed within service boundary; projection layer non-required) |
| 32 | QUAL_STATE_RECOVERY | QS | Fact | csp | ES (req), projection layer | true | POST /enforcement/qual-state-recovery |
| 33 | ENFORCEMENT_POSTURE_UPDATED | ES | Fact | csp | CS (req), DAS (req), projection layer | true | POST /compensation/enforcement-posture-updated, POST /allocations/enforcement-posture-updated |
| 34 | CAPABILITY_RESET_TRIGGERED | ES | Fact | csp | CIS (req), projection layer | true | POST /intervention/capability-reset-triggered |
| 35 | ES_HEALTHY_CYCLE_CONFIRMED | ES | Fact | system | CS (req), projection layer | true | POST /compensation/es-healthy-cycle-confirmed |
| 36 | RESET_CLEARED | ES | Fact | csp | projection layer | false | — (projection layer non-required) |
| 37 | COMP_ENTITLEMENT_UPDATED | CS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 38 | COMP_SETTLEMENT_STATUS_UPDATED | CS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 39 | COMP_CONNECTION_CREDIT_ISSUED | CS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 40 | COMP_INTERVENTION_SUPPORT_CREATED | CS | Fact | csp | PS (req), projection layer | true | POST /payment/intervention-support-created |
| 41 | SETTLEMENT_LOCKED | CS | Fact | csp | PS (req), projection layer | true | POST /payment/settlement-locked |
| 42 | DEPOSIT_BALANCE_UPDATED | PS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 43 | SYSTEM_DEACTIVATION | XS | Command | connection | CLS (req) | true | POST /connections/system-deactivation |
| 44 | EXIT_TRIGGER_USER_STATE_CHANGE | XS | Command | csp | CLS (req), projection layer | true | POST /connections/exit-trigger-user-state-change |
| 45 | EXIT_TRIGGER_UPSIDE_PAUSE | XS | Command | csp | CS (req) | true | POST /compensation/exit-trigger-upside-pause |
| 46 | EXIT_TRIGGER_SETTLEMENT | XS | Command | csp | CS (req), PS (req) | true | POST /compensation/exit-trigger-settlement, POST /payment/exit-trigger-settlement |
| 47 | EXIT_ABORTED | XS | Fact | csp | DAS (req), CCS (req), projection layer | true | POST /allocations/exit-aborted, POST /capacity/exit-aborted |
| 48 | REALLOCATION_TIMEOUT_REACHED | XS | Fact | csp | DAS (req), projection layer | true | POST /allocations/reallocation-timeout-reached |
| 49 | EXIT_INITIATED | XS | Fact | csp | DAS (req), CS (req), ACS (req), CCS (req), CIS (req), projection layer | true | POST /allocations/exit-initiated, POST /compensation/exit-initiated, POST /custody/exit-initiated, POST /capacity/exit-initiated, POST /intervention/exit-initiated |
| 50 | EXIT_STAGE_CHANGED | XS | Fact | csp | CS (req), DAS (req), ACS (req), projection layer | true | POST /compensation/exit-stage-changed, POST /allocations/exit-stage-changed, POST /custody/exit-stage-changed |
| 51 | EXIT_COMPLETED | XS | Fact | csp | DAS (req), CS (req), ACS (req), CCS (req), ONB, projection layer | true | POST /allocations/exit-completed, POST /compensation/exit-completed, POST /custody/exit-completed, POST /capacity/exit-completed, POST /onboarding/exit-completed |
| 52 | CUSTODY_STATE_CHANGED | ACS | Fact | asset | PS (req), projection layer | true | POST /payment/custody-state-changed |
| 53 | CUSTODY_CARRY_FEE_ACCRUED | ACS | Fact | csp | CS (req), PS (req), projection layer | true | POST /compensation/custody-carry-fee-accrued, POST /payment/custody-carry-fee |
| 54 | CUSTODY_CONDITION_CLASSIFIED | ACS | Fact | asset | PS (req), projection layer | true | POST /payment/custody-condition-classified |
| 55 | CUSTODY_CONFIRMED | ACS | Fact | csp | PS (req), projection layer | true | POST /payment/custody-confirmed |
| 56 | CUSTODY_PATTERN_UPDATED | ACS | Fact | csp | ES (req), projection layer | true | POST /enforcement/custody-pattern-updated |
| 57 | DEVICE_ORDER_REQUESTED | ACS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 58 | DEVICE_ORDER_APPROVED | ACS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 59 | DEVICE_ORDER_REJECTED | ACS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 60 | DEVICE_ORDER_DISPATCHED | ACS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 61 | DEVICE_ORDER_TIMEOUT | ACS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 62 | DEVICE_WRITE_OFF_TRIGGERED | ACS | Fact | asset | projection layer | false | — (projection layer non-required) |
| 63 | DEVICE_WRITE_OFF_CONFIRMED | ACS | Fact | asset | XS (req), PS (req), ES, projection layer | true | POST /exit/device-write-off-confirmed, POST /payment/device-write-off-confirmed, POST /enforcement/device-write-off-confirmed |
| 64 | ASSET_LIABILITY_SETTLED | PS | Fact | csp | projection layer | false | — (projection layer non-required) |
| ~~65~~ | ~~CI_RESET_STARTED~~ | ~~CIS~~ | — | — | **DEREGISTERED** — CI OS v1.2. CAPABILITY_RESET state eliminated. | — | — |
| 66 | CI_INTERVENTION_PLAN_ASSIGNED | CIS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 67 | CI_ROUTING_TAPER_ACTIVE | CIS | Fact | csp | DAS (req), projection layer | true | POST /allocations/ci-routing-taper-active |
| 68 | CI_ROUTING_TAPER_LIFTED | CIS | Fact | csp | DAS (req), projection layer | true | POST /allocations/ci-routing-taper-lifted |
| 69 | CI_SUPPORT_DISBURSEMENT_APPROVED | CIS | Fact | csp | CS (req) | true | POST /compensation/ci-support-disbursement-approved |
| ~~70~~ | ~~CI_INTERVENTION_EXTENDED~~ | ~~CIS~~ | — | — | **DEREGISTERED** — CI OS v1.2. PROLONGED_INTERVENTION state eliminated. | — | — |
| 71 | CI_RECOVERY_CONFIRMED | CIS | Fact | csp | ES (req), projection layer | true | POST /enforcement/ci-recovery-confirmed |
| 72 | CI_EXIT_RECOMMENDED | CIS | Fact | csp | XS (req), projection layer | true | POST /exit/ci-exit-recommended |
| 73 | CI_TERMINATED_BY_EXIT | CIS | Fact | csp | XS (req), ES (req), CS (req), projection layer | true | POST /exit/ci-terminated-by-exit, POST /enforcement/ci-terminated-by-exit, POST /compensation/ci-terminated-by-exit |
| 74 | COMPLAINT_RECEIVED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 75 | COMPLAINT_CLASSIFIED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 76 | COMPLAINT_TASK_CREATED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 77 | COMPLAINT_ESCALATED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 78 | COMPLAINT_RESOLVED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 79 | COMPLAINT_RESOLUTION_SIGNAL | SRS | Fact | connection | QS (req), projection layer | true | POST /quality/complaint-resolution-signal |
| 80 | SRS_HEALTHY_WINDOW_CONFIRMED | SRS | Fact | system | QS (req) | true | POST /quality/srs-healthy-window-confirmed |
| 81 | COMPLAINT_RECLASSIFIED_TO_PLATFORM | SRS | Fact | connection | QS (req), projection layer | true | POST /quality/complaint-reclassified-to-platform |
| 82 | FIRST_RESPONSE_MISSED | SRS | Fact | connection | QS (req) | true | POST /quality/first-response-missed |
| 83 | TASK_AUTO_REASSIGNED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 84 | PLATFORM_TAKEOVER_INITIATED | SRS | Fact | connection | projection layer | false | — (projection layer non-required) |
| 85 | COVERAGE_STATE_ALTERNATE_AVAILABLE | CCS | Fact | zone | XS (req), projection layer | true | POST /exit/coverage-state-alternate-available |
| 86 | ZONE_REDUNDANCY_PRESSURE | CCS | Projection | zone | DAS, projection layer | false | POST /allocations/zone-redundancy-pressure |
| 87 | ZONE_REDUNDANCY_CRITICAL | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/zone-redundancy-critical |
| 88 | CSP_ZONE_ELIGIBILITY | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/csp-zone-eligibility |
| 89 | ZONE_DEFINITION | CCS | Fact | zone | DAS (req), XS, projection layer | true | POST /allocations/zone-definition, POST /exit/zone-definition |
| 90 | ZONE_CLASSIFICATION | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/zone-classification |
| 91 | ZONE_SUPPLY_PRESSURE | CCS | Projection | zone | DAS, projection layer | false | POST /allocations/zone-supply-pressure |
| 92 | ZONE_INACTIVE_DECLARED | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/zone-inactive-declared |
| 93 | ZONE_INACTIVE_REVERSED | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/zone-inactive-reversed |
| 94 | CAPACITY_BREACH_CRITICAL | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/capacity-breach-critical |
| 95 | ZONE_CAPACITY_DEFICIT_CONFIRMED | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 96 | ZONE_SUPPLY_RECOVERY_DETECTED | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 97 | COVERAGE_SHRUNK | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 98 | COVERAGE_RESTORED | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 99 | ZONE_SUPPLY_DEFICIT_PERSISTING | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 100 | CROSS_ZONE_DIRECTIVE | CCS | Fact | zone | DAS (req), projection layer | true | POST /allocations/cross-zone-directive |
| 101 | ZONE_VIABILITY | CCS | Fact | zone | XS, projection layer | false | POST /exit/zone-viability |
| 102 | ZONE_CAPACITY_SATURATION | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 103 | STRUCTURAL_NON_COMPLIANCE | CCS | Fact | zone | projection layer | false | — (projection layer non-required) |
| 104 | ELIGIBILITY_INCONSISTENCY | CCS | Fact | csp | DAS (req), projection layer | true | POST /allocations/eligibility-inconsistency |
| 105 | CAPACITY_CAP_UPDATED | CCS | Fact | csp | DAS (req), projection layer | true | POST /allocations/capacity-cap-updated |
| 106 | SYSTEM_CHANGE_NOTICE | NS4 (config-svc) | Fact | system | CSP App via API Gateway | false | — (delivered to CSP App via API Gateway; not routed to services) |
| 107 | CHANGE_ACKNOWLEDGED | NS4 (config-svc) | Fact | csp | NS4 (internal tracking) | false | — (internal tracking; not routed to services) |
| 108 | CAEO_ACCESS_STATE_CHANGED | CAES | Fact | connection | SRS (req), projection layer | true | POST /resolution/access-state-changed |
| 109 | CUSTOMER_ENTITLEMENT_EXTENDED | CAES | Fact | connection | projection layer | false | — (projection layer non-required) |
| 110 | CSP_REENTRY_EVALUATED | ONB | Fact | csp | projection layer | false | — (projection layer non-required) |
| 111 | CSP_REENTRY_APPROVED | ONB | Fact | csp | projection layer | false | — (projection layer non-required) |
| 112 | CSP_REENTRY_DENIED | ONB | Fact | csp | projection layer | false | — (projection layer non-required) |
| 113 | CUSTOMER_RECHARGE_CONFIRMED | CRV | Fact | connection | CAES (req) | true | POST /access/customer-recharge-confirmed |
| 114 | CUSTOMER_RECHARGE_EXPIRED | CRV | Fact | connection | CAES (req) | true | POST /access/customer-recharge-expired |
| 115 | CUSTOMER_PAYMENT_REVERSED | CRV | Fact | connection | CAES (req) | true | POST /access/customer-payment-reversed |
| 116 | COMPLAINT_SUPPRESSION_SIGNAL | — | Fact | csp | — | — | V2-01 reserved — not routed in v1. |
| 117 | COMP_POSTURE_CHANGED | CS | Fact | csp | PS (req), projection layer | true | POST /payment/comp-posture-changed |
| 118 | SETTLEMENT_EXECUTION_COMPLETE | PS | Fact | csp | XS (req), CS (req), projection layer | true | POST /exit/settlement-execution-complete, POST /compensation/settlement-execution-complete |
| 119 | TELEMETRY_SNAPSHOT_AVAILABLE | NS3 (telemetry-pipeline-svc) | Fact | csp | QS (req) | true | POST /quality/telemetry-snapshot-available |
| 120 | REMEDIATION_PLAN_SUBMITTED | DAS | Fact | zone | CCS (req), projection layer | true | POST /capacity/remediation-plan-submitted |
| 121 | SETTLEMENT_CORRECTION_ISSUED | CS | Fact | csp | PS (req), projection layer | true | POST /payment/settlement-correction-issued |
| 122 | WITHDRAWAL_INITIATED | PS | Fact | csp | projection layer | false | — (projection layer non-required) |
| 123 | WITHDRAWAL_COMPLETED | PS | Fact | csp | projection layer, Notification Service (non-required) | false | POST /notification/withdrawal-completed |
| 124 | WITHDRAWAL_FAILED | PS | Fact | csp | projection layer, Notification Service (non-required) | false | POST /notification/withdrawal-failed |
| 125 | ZONE_SUPPLY_ACTION_REQUIRED | CCS | Fact | zone | NS5 (strategy-ops-svc), projection layer | false | — (NS5 not built in v1; ops dashboard consumption) |
| 126 | ZONE_PIPELINE_STATUS | NS5 (strategy-ops-svc) | Fact | zone | CCS, projection layer | false | POST /capacity/zone-pipeline-status (required: false — NS5 not built in v1, event may never arrive) |
| 127 | LIABILITY_AUTO_ADJUSTED | PS | Internal | csp | — (INTERNAL: PS audit-only, no external consumers. Self-consumed within service boundary for wallet_audit_log enrichment.) | false | — (INTERNAL: no external routing) |

---

## Summary Statistics

| Metric | Count |
|--------|-------|
| Total events (canonical + internal) | 122 (119 canonical + 3 internal) |
| Events mapped in this registry | 122 |
| Events with required consumers | 61 |
| Events with projection-layer-only routing | 49 |
| Command-class events | 4 |
| Projection-class events | 2 |
| Fact-class events | 113 |
| Internal-class events | 3 |
| V2-01 reserved (not routed) | 1 |
| Self-consumed events (no external routing) | 2 (events 8, 31) |

**Count reconciliation:** 122 active mapped events + 1 V2-reserved (COMPLAINT_SUPPRESSION_SIGNAL, not routed in v1) + 1 struck-through (OFFER_CREATED, DAS-internal) + 1 removed (row #9, CUSTOMER_INSTALLATION_CONFIRMED) + 2 deregistered (CI_RESET_STARTED row 65, CI_INTERVENTION_EXTENDED row 70 — CI OS v1.2) = 127 rows in table.

---

## Per-Emitter Summary

| Emitter | Service Name | Events Emitted | Required Consumers |
|---------|-------------|----------------|-------------------|
| CLS | connection-svc | 9 | DAS, QS, CS, CCS, ACS |
| RV | recharge-validator-svc | 2 | CLS |
| DAS | allocation-svc | 12 | CLS, QS, ES, CCS, XS |
| QS | quality-svc | 8 | ES, DAS, CS |
| ES | enforcement-svc | 4 | CS, DAS, CIS |
| CS | compensation-svc | 7 | PS |
| PS | payment-svc | 7 | XS (req: SETTLEMENT_EXECUTION_COMPLETE), CS (req: SETTLEMENT_EXECUTION_COMPLETE); Notification Service non-required |
| XS | exit-svc | 9 | CLS, DAS, CS, ACS, CCS, ONB |
| ACS | custody-svc | 12 | CS, XS, PS, ES |
| CIS | intervention-svc | 7 | DAS, CS, ES, XS |
| SRS | resolution-svc | 11 | QS |
| CCS | capacity-svc | 22 | DAS, XS, NS5 |
| NS4 (config-svc) | config-svc | 2 | — (API Gateway) |
| NS3 (telemetry-pipeline-svc) | telemetry-pipeline-svc | 1 | QS |
| CAES | access-entitlement-svc | 2 | SRS |
| ONB | onboarding-svc | 3 | — |
| CRV | customer-recharge-validator-svc | 3 | CAES |
| NS5 | strategy-ops-svc | 1 | CCS |

**Total: 117 routed (per-emitter table) + 1 (NS3 telemetry-pipeline-svc) + 2 (NS4 config-svc) + 1 (NS5 strategy-ops-svc) = 121 active (per-emitter) + 1 (CCS ZONE_SUPPLY_ACTION_REQUIRED) = 122 active. +1 V2-reserved (COMPLAINT_SUPPRESSION_SIGNAL, not routed in v1).**

---

## Per-Consumer Endpoint Directory

### CLS (connection-svc) — 6 inbound events

| Event | Source | Endpoint | Required |
|-------|--------|----------|----------|
| ALLOCATION_ACCEPTED | DAS | POST /connections/allocation-accepted | Yes |
| REASSIGNMENT_COMPLETE | DAS | POST /connections/reassignment-complete | Yes |
| RECHARGE_EXPIRED | RV | POST /connections/recharge-expired | Yes |
| RECHARGE_CONFIRMED | RV | POST /connections/recharge-confirmed | Yes |
| SYSTEM_DEACTIVATION | XS | POST /connections/system-deactivation | Yes |
| EXIT_TRIGGER_USER_STATE_CHANGE | XS | POST /connections/exit-trigger-user-state-change | Yes |

### DAS (allocation-svc) — 26 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CL_CONNECTION_REQUESTED | CLS | POST /allocations/connection-requested |
| CL_DEACTIVATION_INITIATED | CLS | POST /allocations/deactivation-initiated |
| CL_CONNECTION_DEACTIVATED | CLS | POST /allocations/connection-deactivated |
| REQUEST_EXPIRED | CLS | POST /allocations/request-expired |
| QUAL_STATE_AT_RISK | QS | POST /allocations/quality-at-risk |
| QUAL_STATE_NON_COMPLIANT | QS | POST /allocations/quality-non-compliant |
| ENFORCEMENT_POSTURE_UPDATED | ES | POST /allocations/enforcement-posture-updated |
| CI_ROUTING_TAPER_ACTIVE | CIS | POST /allocations/ci-routing-taper-active |
| CI_ROUTING_TAPER_LIFTED | CIS | POST /allocations/ci-routing-taper-lifted |
| ZONE_SUPPLY_PRESSURE | CCS | POST /allocations/zone-supply-pressure |
| ZONE_REDUNDANCY_PRESSURE | CCS | POST /allocations/zone-redundancy-pressure |
| ZONE_REDUNDANCY_CRITICAL | CCS | POST /allocations/zone-redundancy-critical |
| CSP_ZONE_ELIGIBILITY | CCS | POST /allocations/csp-zone-eligibility |
| ZONE_DEFINITION | CCS | POST /allocations/zone-definition |
| ZONE_CLASSIFICATION | CCS | POST /allocations/zone-classification |
| EXIT_ABORTED | XS | POST /allocations/exit-aborted |
| REALLOCATION_TIMEOUT_REACHED | XS | POST /allocations/reallocation-timeout-reached |
| EXIT_INITIATED | XS | POST /allocations/exit-initiated |
| EXIT_STAGE_CHANGED | XS | POST /allocations/exit-stage-changed |
| EXIT_COMPLETED | XS | POST /allocations/exit-completed |
| ZONE_INACTIVE_DECLARED | CCS | POST /allocations/zone-inactive-declared |
| ZONE_INACTIVE_REVERSED | CCS | POST /allocations/zone-inactive-reversed |
| CAPACITY_BREACH_CRITICAL | CCS | POST /allocations/capacity-breach-critical |
| CROSS_ZONE_DIRECTIVE | CCS | POST /allocations/cross-zone-directive |
| ELIGIBILITY_INCONSISTENCY | CCS | POST /allocations/eligibility-inconsistency |
| CAPACITY_CAP_UPDATED | CCS | POST /allocations/capacity-cap-updated |

### QS (quality-svc) — 11 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CL_CONNECTION_REQUESTED | CLS | POST /quality/connection-requested |
| CL_CONNECTION_ACTIVATED | CLS | POST /quality/connection-activated |
| CL_CONNECTION_PAUSED | CLS | POST /quality/connection-paused |
| CL_CONNECTION_DEACTIVATED | CLS | POST /quality/connection-deactivated |
| CL_CSP_CHANGED | CLS | POST /quality/csp-changed |
| COMPLAINT_RESOLUTION_SIGNAL | SRS | POST /quality/complaint-resolution-signal |
| DECLINE_PATTERN | DAS | POST /quality/decline-pattern |
| SRS_HEALTHY_WINDOW_CONFIRMED | SRS | POST /quality/srs-healthy-window-confirmed |
| COMPLAINT_RECLASSIFIED_TO_PLATFORM | SRS | POST /quality/complaint-reclassified-to-platform |
| TELEMETRY_SNAPSHOT_AVAILABLE | NS3 (telemetry-pipeline-svc) | POST /quality/telemetry-snapshot-available |
| FIRST_RESPONSE_MISSED | SRS | POST /quality/first-response-missed |

### ES (enforcement-svc) — 12 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| EVALUATION_CYCLE_CLOSED | QS | POST /enforcement/evaluation-cycle-closed |
| QUAL_STATE_AT_RISK | QS | POST /enforcement/quality-at-risk |
| QUAL_STATE_NON_COMPLIANT | QS | POST /enforcement/quality-non-compliant |
| QUAL_STATE_COMPLIANT | QS | POST /enforcement/quality-compliant |
| QUAL_STATE_RECOVERY | QS | POST /enforcement/qual-state-recovery |
| CI_RECOVERY_CONFIRMED | CIS | POST /enforcement/ci-recovery-confirmed |
| CI_TERMINATED_BY_EXIT | CIS | POST /enforcement/ci-terminated-by-exit |
| TELEMETRY_RELIABILITY_BREACH | QS | POST /enforcement/telemetry-reliability-breach |
| LOW_CONVERSION_PATTERN_DETECTED | DAS | POST /enforcement/low-conversion-pattern-detected |
| DECLINE_PATTERN | DAS | POST /enforcement/decline-pattern |
| DEVICE_WRITE_OFF_CONFIRMED | ACS | POST /enforcement/device-write-off-confirmed |
| CUSTODY_PATTERN_UPDATED | ACS | POST /enforcement/custody-pattern-updated |

### CS (compensation-svc) — 16 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CL_CONNECTION_ACTIVATED | CLS | POST /compensation/connection-activated |
| CL_DEACTIVATION_INITIATED | CLS | POST /compensation/deactivation-initiated |
| CL_CONNECTION_DEACTIVATED | CLS | POST /compensation/connection-deactivated |
| CL_CSP_CHANGED | CLS | POST /compensation/csp-changed |
| EVALUATION_CYCLE_CLOSED | QS | POST /compensation/evaluation-cycle-closed |
| ENFORCEMENT_POSTURE_UPDATED | ES | POST /compensation/enforcement-posture-updated |
| CI_SUPPORT_DISBURSEMENT_APPROVED | CIS | POST /compensation/ci-support-disbursement-approved |
| CI_TERMINATED_BY_EXIT | CIS | POST /compensation/ci-terminated-by-exit |
| CUSTODY_CARRY_FEE_ACCRUED | ACS | POST /compensation/custody-carry-fee-accrued |
| EXIT_TRIGGER_UPSIDE_PAUSE | XS | POST /compensation/exit-trigger-upside-pause |
| EXIT_TRIGGER_SETTLEMENT | XS | POST /compensation/exit-trigger-settlement |
| ES_HEALTHY_CYCLE_CONFIRMED | ES | POST /compensation/es-healthy-cycle-confirmed |
| EXIT_INITIATED | XS | POST /compensation/exit-initiated |
| EXIT_STAGE_CHANGED | XS | POST /compensation/exit-stage-changed |
| EXIT_COMPLETED | XS | POST /compensation/exit-completed |
| SETTLEMENT_EXECUTION_COMPLETE | PS | POST /compensation/settlement-execution-complete |

### PS (payment-svc) — 10 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| COMP_INTERVENTION_SUPPORT_CREATED | CS | POST /payment/intervention-support-created |
| SETTLEMENT_LOCKED | CS | POST /payment/settlement-locked |
| EXIT_TRIGGER_SETTLEMENT | XS | POST /payment/exit-trigger-settlement |
| DEVICE_WRITE_OFF_CONFIRMED | ACS | POST /payment/device-write-off-confirmed |
| COMP_POSTURE_CHANGED | CS | POST /payment/comp-posture-changed |
| CUSTODY_CARRY_FEE_ACCRUED | ACS | POST /payment/custody-carry-fee |
| CUSTODY_STATE_CHANGED | ACS | POST /payment/custody-state-changed |
| CUSTODY_CONDITION_CLASSIFIED | ACS | POST /payment/custody-condition-classified |
| CUSTODY_CONFIRMED | ACS | POST /payment/custody-confirmed |
| SETTLEMENT_CORRECTION_ISSUED | CS | POST /payment/settlement-correction-issued |

### XS (exit-svc) — 10 inbound events

| Event | Source | Endpoint | Required |
|-------|--------|----------|----------|
| ALLOC_STATE_ROUTING_FAILURE | DAS | POST /exit/routing-failure | Yes |
| ALLOC_STATE_ZONE_SUPPLY | DAS | POST /exit/zone-supply | No |
| QUAL_STATE_AT_RISK | QS | POST /exit/quality-at-risk | No |
| CI_EXIT_RECOMMENDED | CIS | POST /exit/ci-exit-recommended | Yes |
| CI_TERMINATED_BY_EXIT | CIS | POST /exit/ci-terminated-by-exit | Yes |
| DEVICE_WRITE_OFF_CONFIRMED | ACS | POST /exit/device-write-off-confirmed | Yes |
| COVERAGE_STATE_ALTERNATE_AVAILABLE | CCS | POST /exit/coverage-state-alternate-available | Yes |
| ZONE_VIABILITY | CCS | POST /exit/zone-viability | No |
| ZONE_DEFINITION | CCS | POST /exit/zone-definition | Yes |
| SETTLEMENT_EXECUTION_COMPLETE | PS | POST /exit/settlement-execution-complete | Yes |

### ACS (custody-svc) — 4 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CL_DEACTIVATION_INITIATED | CLS | POST /custody/deactivation-initiated |
| EXIT_INITIATED | XS | POST /custody/exit-initiated |
| EXIT_STAGE_CHANGED | XS | POST /custody/exit-stage-changed |
| EXIT_COMPLETED | XS | POST /custody/exit-completed |

### CIS (intervention-svc) — 5 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CAPABILITY_RESET_TRIGGERED | ES | POST /intervention/capability-reset-triggered |
| QUAL_STATE_COMPLIANT | QS | POST /intervention/qual-state-compliant |
| QUAL_STATE_AT_RISK | QS | POST /intervention/qual-state-at-risk |
| QUAL_STATE_NON_COMPLIANT | QS | POST /intervention/qual-state-non-compliant |
| EXIT_INITIATED | XS | POST /intervention/exit-initiated |

### SRS (resolution-svc) — 1 inbound event

| Event | Source | Endpoint |
|-------|--------|----------|
| CAEO_ACCESS_STATE_CHANGED | CAES | POST /resolution/access-state-changed |

### CCS (capacity-svc) — 14 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CL_CONNECTION_ACTIVATED | CLS | POST /capacity/connection-activated |
| CL_CONNECTION_PAUSED | CLS | POST /capacity/connection-paused |
| CL_DEACTIVATION_INITIATED | CLS | POST /capacity/deactivation-initiated |
| ALLOC_STATE_ROUTING_FAILURE | DAS | POST /capacity/routing-failure |
| ALLOC_STATE_ZONE_SUPPLY | DAS | POST /capacity/zone-supply |
| QUAL_STATE_NON_COMPLIANT | QS | POST /capacity/quality-non-compliant |
| EXIT_ABORTED | XS | POST /capacity/exit-aborted |
| EXIT_INITIATED | XS | POST /capacity/exit-initiated |
| EXIT_COMPLETED | XS | POST /capacity/exit-completed |
| SINGLE_PROVIDER_CONTINUITY_ACTIVE | DAS | POST /capacity/single-provider-continuity-active |
| ZONE_SUPPLY_DEFICIT_SIGNAL | DAS | POST /capacity/zone-supply-deficit-signal |
| P46_BREACH_BY_CONTINUITY | DAS | POST /capacity/p46-breach-by-continuity |
| REMEDIATION_PLAN_SUBMITTED | DAS | POST /capacity/remediation-plan-submitted |
| ZONE_PIPELINE_STATUS | NS5 (strategy-ops-svc) | POST /capacity/zone-pipeline-status (required: false) |

### CAES (access-entitlement-svc) — 5 inbound events

| Event | Source | Endpoint |
|-------|--------|----------|
| CUSTOMER_RECHARGE_CONFIRMED | CRV | POST /access/customer-recharge-confirmed |
| CUSTOMER_RECHARGE_EXPIRED | CRV | POST /access/customer-recharge-expired |
| CUSTOMER_PAYMENT_REVERSED | CRV | POST /access/customer-payment-reversed |
| CL_CONNECTION_ACTIVATED | CLS | POST /access/connection-activated |
| CL_CONNECTION_PAUSED | CLS | POST /access/connection-paused |

### ONB (onboarding-svc) — 1 inbound event

| Event | Source | Endpoint |
|-------|--------|----------|
| EXIT_COMPLETED | XS | POST /onboarding/exit-completed |

### Notification Service — 2 inbound events

| Event | Source | Endpoint | Required |
|-------|--------|----------|----------|
| WITHDRAWAL_COMPLETED | PS | POST /notification/withdrawal-completed | No |
| WITHDRAWAL_FAILED | PS | POST /notification/withdrawal-failed | No |

### NS5 (strategy-ops-svc) — 1 inbound event

| Event | Source | Endpoint | Required |
|-------|--------|----------|----------|
| ZONE_SUPPLY_ACTION_REQUIRED | CCS | (ops dashboard — not HTTP endpoint in v1) | No |

---

## Redis Runtime Routing Structure (v2.1)

The Routing Registry document (above) is the governance artifact — human-readable source of truth. The Redis JSON below is the **runtime representation** loaded by HttpRoutingPublisher at dispatch time. It is generated from this document, not authored independently.

**Redis key pattern:** `routing:{EVENT_TYPE}`
**Default condition:** `null` (all events dispatch unconditionally)

**Example — CL_CONNECTION_REQUESTED:**
```json
{
  "event_type": "CL_CONNECTION_REQUESTED",
  "condition": null,
  "targets": [
    {"service": "demand-allocation-svc", "url": "http://demand-allocation-svc:8080/allocations/connection-requested", "method": "POST", "required": true},
    {"service": "quality-svc", "url": "http://quality-svc:8080/quality/connection-requested", "method": "POST", "required": true}
  ]
}
```

**Example — INTERNAL event (no routing):**
```json
{
  "event_type": "CL_STATE_CHANGED",
  "condition": null,
  "targets": []
}
```

**Rules:**
1. Every FACT/COMMAND/PROJECTION event in the routing table above gets a Redis key
2. INTERNAL events get an empty `targets` array (they are never dispatched externally)
3. Projection layer consumers are NOT included in Redis targets — projections are built per-service from their own consumed events
4. `required: true` consumers appear with `"required": true` in the target entry
5. `required: false` non-projection consumers appear with `"required": false`
6. Service URLs follow the pattern `http://{service-name}:8080/{endpoint}` where endpoint matches the Endpoint column in the routing table
7. This Redis structure is populated by a deployment-time config script, not by services at runtime

**Full Redis JSON for all 122 events** is generated from the routing table above. The examples above demonstrate the structure. The complete Redis dump is maintained as a deployment artifact (`routing-config.json`), not in this governance document.

---

## Service Command Routes (Non-Event)

> **Scope:** HTTP command routes for service-to-service commands that are NOT event routing entries. These do not flow through HttpRoutingPublisher or namastack-outbox. They are direct HTTP endpoints between services. Event count and routing entries are unchanged. **Read endpoints (GET) are governed by §6B per service build spec, NOT by this registry.**

| # | Method | Path | Owning Service | Caller | Auth | Purpose |
|---|--------|------|----------------|--------|------|---------|
| CMD-1 | POST | /payment/{csp_id}/register-bank-account | payment-svc | onboarding-svc | ServiceAuthorizationFilter | Register CSP bank account for withdrawal. Command — creates csp_bank_accounts record. |

---

## Governing Constraints

**RR-01 — Single source of truth:** This registry is the sole authoritative mapping of event-to-endpoint routing. Build spec routing assertions must match this registry exactly. Mismatches are deployment errors.

**RR-02 — No dispatch without registration:** HttpRoutingPublisher reads this registry (via Redis runtime config) on every dispatch. Unregistered events are not dispatched. Missing consumers silently receive nothing.

**RR-03 — Required semantics:** `required: true` means dispatch failure causes namastack-outbox to retry per the service's retry policy (exponential backoff, max 5 retries). After retries exhausted, the event enters a dead-letter queue for ops review. `required: false` means failure is logged but the outbox_records row is marked complete.

**RR-04 — Projection layer convention:** All projection routing entries use `required: false`. Dispatch failure to projection layers never blocks the emitting service. Per Scaffold v2.7 SB-05 and §4.

**RR-05 — No RMS service:** There is no standalone RMS deployment (rms-svc). Projection capability is distributed per-service. SYSTEM_CHANGE_NOTICE and CHANGE_ACKNOWLEDGED are emitted by NS4 (config-svc), delivered to CSP App via API Gateway.

**RR-06 — Enforcement OS firewall (SRS-ESR-01):** Enforcement OS must NOT subscribe to any SRS event directly. The only valid path from SRS to ES is: SRS -> QS -> ES. No routing entry may route an SRS event to enforcement-svc.

**RR-07 — Economic spine required:** All economic spine consumers (QS -> ES -> CS -> PS) carry `required: true`. A break in the economic spine chain halts economic computation.

---

## Version History

| Version | Date | Status | Changes |
|---------|------|--------|---------|
| v1.0 | March 2026 | DRAFT | Initial routing registry for ESR v2.6 (64 events). |
| v1.1 | March 2026 | DRAFT | Consultant review. Redis key structure defined. CI validation rules added. |
| v1.2 | March 2026 | LOCKED | Updated for ESR v2.7 (118 events). All BDN, CAEO, CRV, and pristine audit events mapped. |
| **v1.3** | **March 20, 2026** | **LOCKED** | **Post-Fix-1 applied: standalone RMS eliminated per Scaffold v2.7 SB-05. All former RMS consumer entries replaced with "projection layer (required: false)". SYSTEM_CHANGE_NOTICE / CHANGE_ACKNOWLEDGED emitter reassigned to config/SPR layer. Per-Consumer Endpoint Directory added. COMPLAINT_SUPPRESSION_SIGNAL marked V2-01 reserved. 116 events mapped (118 per ESR v2.7 §M; delta 2 = deferred schemas).** |
| **v1.4** | **March 22, 2026** | **LOCKED** | **SD decision execution: (1) EXIT_TRIGGER_USER_STATE_CHANGE consumer corrected from DAS to CLS (resolves OI-XS-08). (2) +REMEDIATION_PLAN_SUBMITTED (DAS → CCS). (3) +SETTLEMENT_CORRECTION_ISSUED (CS → PS). 118 canonical events mapped.** |
| **v1.4.1** | **March 23, 2026** | **LOCKED** | **CLS Part D cross-artifact alignment: PAUSE_DURATION_EXCEEDED reclassified from Fact to Internal — self-consumed timer event, no external consumers. Aligns with ESR v2.10.1 and Scaffold v2.8.** |
| **v1.5** | **March 23, 2026** | **LOCKED** | **Payment OS v1.8 amendment: +3 PS withdrawal lifecycle events (WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED). WITHDRAWAL_COMPLETED and WITHDRAWAL_FAILED routed to Notification Service (required). WITHDRAWAL_INITIATED routed to projection layer only. PS emitted count 2→5. Canonical event count 118→121.** |
| **v1.5.1** | **March 23, 2026** | **LOCKED** | **Cross-artifact alignment (GAP-14): CUSTODY_CONFIRMED consumer corrected from CLS to PS — CLS no longer consumes this event (removed in Scaffold v2.8 CLS Part D). CLS inbound 7→6, PS inbound 9→10. ACS required consumers updated.** |
| **v1.6** | **March 23, 2026** | **LOCKED** | **Gap analysis decisions GAP-02/03/04/05/20/21.** (1) NS3 telemetry-pipeline-svc registered as named surface; emitter label updated. (2) NS4 config-svc registered as named surface; SYSTEM_CHANGE_NOTICE and CHANGE_ACKNOWLEDGED emitter labels updated from config/SPR to NS4. (3) Notification Service demoted to non-required for WITHDRAWAL_COMPLETED and WITHDRAWAL_FAILED (GAP-04). (4) ASSET_LIABILITY_SETTLED emitter corrected from ACS to PS — single emitter rule. ACS emitted 13→12, PS emitted 5→6. (5) XS routing promotions: COVERAGE_STATE_ALTERNATE_AVAILABLE XS promoted to required (GAP-20). ALLOC_STATE_ROUTING_FAILURE XS promoted to required (GAP-21). (6) XS per-consumer table: Required column added. Events with required consumers 63→62. |
| **v1.7** | **March 23, 2026** | **LOCKED** | **CCS Step 1 — NS5 registration + 2 new routing entries.** (1) +ZONE_SUPPLY_ACTION_REQUIRED: CCS → NS5 (required: false — NS5 not built in v1). (2) +ZONE_PIPELINE_STATUS: NS5 → CCS (required: false — NS5 not built in v1, event may never arrive). (3) NS5 per-consumer section added. CCS inbound 13→14. CCS emitted 21→22. Canonical count 119→121. Total 122→124. |
| **v1.8** | **March 23, 2026** | **LOCKED** | **Task 7: CUSTODY_PATTERN_UPDATED routing fix.** CUSTODY_PATTERN_UPDATED (#56) consumer updated from "projection layer" to "ES (req), projection layer". has_required_consumers changed false→true. Endpoint added: POST /enforcement/custody-pattern-updated. Aligns with ESR v2.16 and Scaffold v2.13. ES is required consumer per ACS OS v1.5 §6.3. |
| **v1.9** | **March 23, 2026** | **LOCKED** | **SR OS v1.2 downstream corrections.** (AMD-SR-01) FIRST_RESPONSE_MISSED (#82): consumer updated from "projection layer" to "QS (req)"; required changed false→true; endpoint added POST /quality/first-response-missed. ES removed (INV-SR-18 — enforcement firewall via QS pattern detection only per RR-06). QS per-consumer directory updated: FIRST_RESPONSE_MISSED added; inbound count 10→11. (AMD-SR-03) COMPLAINT_TASK_CREATED (#76): verified — CLS and DAS already absent from routing; projection layer entry retained as-is. No routing target changes for COMPLAINT_TASK_CREATED. |
| **v1.10** | **March 23, 2026** | **LOCKED** | **CI OS v1.2 registry cleanup.** (1) CI_RESET_STARTED (row 65) deregistered — CAPABILITY_RESET state eliminated in CI OS v1.2. (2) CI_INTERVENTION_EXTENDED (row 70) deregistered — PROLONGED_INTERVENTION state eliminated in CI OS v1.2. (3) CI_TERMINATED_BY_EXIT (row 73) consumers corrected: DAS removed, ES (req) and CS (req) added per CI OS v1.2 §7.2. ES endpoint added: POST /enforcement/ci-terminated-by-exit. CS endpoint added: POST /compensation/ci-terminated-by-exit. DAS per-consumer: CI_RESET_STARTED and CI_TERMINATED_BY_EXIT removed (28→26). ES per-consumer: CI_TERMINATED_BY_EXIT added (11→12). CS per-consumer: CI_TERMINATED_BY_EXIT added (15→16). CIS emitted 9→7. Canonical event count 121→119. |
| **v1.11** | **March 27, 2026** | **DRAFT** | **v2.1 execution-layer alignment.** (1) Routing rules updated: "Modulith retries indefinitely" → namastack-outbox retry policy (exponential, max 5). (2) Self-consumed event description updated: @EventListener → service-internal processing. (3) RR-02 updated: Redis runtime config. RR-03 updated: outbox_records semantics + dead-letter queue. (4) Redis Runtime Routing Structure section added: key pattern, JSON schema, examples, generation rules. (5) Old Modulith/@EventListener references replaced throughout. (6) ESR dependency updated v2.19 → v2.20. No routing entries changed. No consumer lists changed. Event count unchanged: 119 canonical + 3 internal = 122 total. |

---

*Routing Registry v1.11 | March 27, 2026 | DRAFT | Wiom Internal*
