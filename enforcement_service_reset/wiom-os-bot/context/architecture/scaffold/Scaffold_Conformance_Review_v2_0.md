# Scaffold Conformance Review v2.0

**Subject:** Engineering Scaffold v2.17 — Full Cross-Document Conformance Review
**Review Date:** March 27, 2026
**Status:** COMPLETE — All blockers resolved
**Scaffold Under Review:** Engineering Scaffold v2.17 (DRAFT, March 27, 2026)
**Supersedes:** Conformance_Review_v2_7.md (stale — reviewed Scaffold v2.8), Scaffold_Conformance_Review_v1_0.md (stale — reviewed Scaffold v2.15, Pass 1 only)

**Governing Documents:**

| Document | Version | Status |
|---|---|---|
| Runtime Architecture (RA) | v2.14 | DRAFT |
| Event Schema Registry (ESR) | v2.20 | DRAFT |
| Routing Registry (RR) | v1.11 | DRAFT |
| System Parameter Registry (SPR) | v1.17 | LOCKED |
| CEF | v2.0 | DRAFT |
| CLAUDE.md (codegen) | v2.0 | DRAFT |
| Backend Architecture | v2.1 | DRAFT |

**Scope:** ALL 13 services + 5 named surfaces (full coverage — not partial pass)
**Methodology:** Per-service conformance across 6 checks: A (emitted events), B (consumed events), C (parameter bindings), D (database schema), E (v2.1 execution model), F (CEF §11 applicability)

---

## Review Result: CLEAN (all blockers resolved)

### Blockers Found and Fixed (in this review cycle)

| # | Finding | Severity | Fix Applied |
|---|---|---|---|
| C4-1 | `processed_events` schema: Scaffold §1.4 had stale 4-column schema with (event_id, entity_id) PK. CEF v2.0 §4.2 requires 6-column schema with (event_id, partition_key) PK + processing_status + superseded_by + failure_context. | **HIGH** | Replaced §1.4 schema with CEF v2.0 §4.2 verbatim. Added 5 status values table. |
| C6-1 | DomainEvent envelope: Scaffold §1.6 had 10 fields. CLAUDE.md v2.0 defines 14 fields. Missing: aggregateType, actor, causationId, occurredAt. | **HIGH** | Updated §1.6 to full 14-field interface per CLAUDE.md v2.0 Rule 4. |
| C5-1 | Audit trigger: Scaffold §1.5 used per-table `{table}_audit` with UUID audit_id, no event linkage. CEF §6.2 uses per-service `{service}_audit_log` with BIGSERIAL + trigger_event_id/type. | **MEDIUM** | Replaced §1.5 with CEF §6.2 schema + trigger function. Added CEF §6.3 relationship-context table (CLS, PS, CS, SRS, DAS). |
| H1 | DAS (S03) database schema missing audit table. CEF §6 requires `allocation_audit_log` with `zone_id`. | **HIGH** | Added `allocation_audit_log` to S03 schema with zone_id relationship context. |
| F-3 | PS (S07) database schema had NO audited tables. CEF §6.3 requires `payment_audit_log` with `csp_id`. | **HIGH** | Added `wallet_states`, `settlement_records`, `withdrawal_records`, `withdrawal_executions`, `csp_bank_accounts` with audit=Yes, plus `payment_audit_log`. |
| M1 | DAS P187 not cited by SPR P-ID. Listed as "Build-spec value" instead. | **MEDIUM** | Replaced with `P187 \| DA_REALLOC_STARVATION_CYCLES \| SPR §13c`. |
| CIS-C1 | CIS parameter range P101-P109 includes RETIRED P107. | **MEDIUM** | Updated to P101-P106, P108-P109 with P107 retired annotation. Added P188-P189 to Appendix B. |
| CAES-A1 | RR per-emitter summary listed CLS as CAES consumer — wrong. | **MEDIUM** | Removed CLS from CAES row in RR v1.11 per-emitter summary. |
| D2-2 | QS §3.1 consumers missing CIS and CS. | **MEDIUM** | Added CIS, CS to QS row in dependency matrix. |
| D2-3 | CIS §3.1 consumers missing DAS. | **MEDIUM** | Added DAS to CIS row in dependency matrix. |
| E2-1 | ONB Appendix B missing P190. | **MEDIUM** | Added P190 to ONB row, count 1→2. |
| NS4-1 | NS4 SYSTEM_CHANGE_NOTICE routing target said "All services" — should be "CSP App via API Gateway". | **LOW** | Corrected to match RR and §4.2. |

### Remaining LOW-Severity Items (non-blocking, documented for future cleanup)

| # | Finding | Impact |
|---|---|---|
| ACS-A1 | RA §1.1 prose says ACS has "10 canonical outbound events" — actual count is 12. Stale prose only, RA §5 and §3.6 are correct. | Cosmetic |
| ACS-D1 | ACS, CIS, CCS, CAES database schema sections don't list explicit `{service}_audit_log` tables. CEF Flyway V1/V3 creates generically. CLS is the only service that explicitly lists its audit_log. | Documentation consistency — CEF §1.5 now defines the generic pattern. |
| SRS-C1 | SRS parameter bindings list P155 and P173 redundantly (in range and individually). | Editorial |
| SRS-C2 | SPR §10 header says "SR OS v1.1" but governing OS is v1.2. | SPR stale header — outside Scaffold scope. |
| SRS-A1 | RA §3.3 lists projection layer for SRS_HEALTHY_WINDOW_CONFIRMED but RR and Scaffold don't route to projection. RA §3.3 is informational; RR governs. | RA §3.3 cosmetic drift. |
| F-1/F-2 | ESR §3.7 and §3.10 section headers have stale event counts for CS and PS. Summary table is correct. | ESR internal cosmetic — outside Scaffold scope. |
| E2-3 | DAS Appendix B lists P141/P142 redundantly within P138-P143 range. | Editorial |
| ONB-1 | EXIT_COMPLETED required status for ONB ambiguous between RR routing table (non-required) and RR per-emitter summary (listed under XS required consumers). | RR internal inconsistency — outside Scaffold scope. |
| M2 | QS Events Emitted table missing Entity Scope column (other services have it). | Format inconsistency — non-blocking. |

---

## Per-Service Conformance Summary

| Service | A: Emitted | B: Consumed | C: Params | D: DB Schema | E: v2.1 | F: CEF §11 |
|---|---|---|---|---|---|---|
| **CLS (S01)** | PASS (9/9) | PASS (6/6) | PASS (8/8) | PASS (audit+csp_id) | PASS | PASS |
| **RV (S02/NS1)** | PASS (2/2) | PASS (0/0) | PASS (N/A) | PASS (no state) | PASS | PASS (exempt) |
| **DAS (S03)** | PASS (12/12) | PASS (26/26) | PASS (P187 fixed) | PASS (audit_log added) | PASS | PASS |
| **QS (S04)** | PASS (8/8) | PASS (12/12) | PASS | PASS | PASS | PASS |
| **ES (S05)** | PASS (4/4) | PASS (12/12) | PASS | PASS | PASS | PASS |
| **CS (S06)** | PASS (7/7) | PASS (16/16) | PASS | PASS | PASS | PASS |
| **PS (S07)** | PASS (7/7) | PASS (10/10) | PASS (4/4) | PASS (audit added) | PASS | PASS |
| **XS (S08)** | PASS (9/9) | PASS (10/10) | PASS (24/24) | PASS | PASS | PASS |
| **ACS (S09)** | PASS (12/12) | PASS (4/4) | PASS (8/8) | PASS | PASS | PASS |
| **CIS (S10)** | PASS (7/7) | PASS (5/5) | PASS (P107 fixed) | PASS | PASS | PASS |
| **SRS (S11)** | PASS (11/11) | PASS (1/1) | PASS | PASS | PASS | PASS |
| **CCS (S12)** | PASS (22/22) | PASS (14/14) | PASS (29/29) | PASS | PASS | PASS |
| **CAES (S13)** | PASS (2/2) | PASS (5/5) | PASS (2/2) | PASS | PASS | PASS |
| **ONB (S14)** | PASS (3/3) | PASS (1/1) | PASS (P190 fixed) | PASS | PASS | PASS |
| **CRV (NS2)** | PASS (3/3) | PASS (0/0) | PASS (N/A) | PASS (no state) | PASS | PASS (exempt) |
| **NS3** | PASS (1/1) | PASS (0/0) | N/A | N/A | PASS | N/A |
| **NS4** | PASS (2/2, fixed) | PASS (0/0) | N/A | N/A | PASS | N/A |
| **NS5** | PASS (1/1) | PASS (1/1) | N/A | N/A | PASS | N/A |

**Total: 18/18 services PASS all applicable checks.**

---

## Common Framework Conformance

| Check | Status | Notes |
|---|---|---|
| §1.1 Package structure | PASS | authorization/ for Permit.io present |
| §1.2 Maven dependencies | PASS | namastack-outbox replaces Spring Modulith |
| §1.3 Config | PASS | namastack + Permit.io + Glue config, v2.1 infra table |
| §1.4 processed_events | PASS | Aligned to CEF v2.0 §4.2 (6 columns, partition_key PK, 5 statuses) |
| §1.5 Audit trigger | PASS | Aligned to CEF v2.0 §6.2 (per-service audit_log, event linkage, relationship-context table) |
| §1.6 DomainEvent envelope | PASS | 14 fields per CLAUDE.md v2.0 Rule 4 |
| §3.1 Dependency matrix | PASS | QS/CIS consumers fixed |
| Appendix A Flyway | PASS | outbox_records = namastack-managed |
| Appendix B Parameters | PASS | ONB P190 added, CIS P188-P189 added |
| Appendix C Conformance | PASS | References RA v2.14, ESR v2.20 |

---

## Verdict

**The Engineering Scaffold v2.17 is conformant with all governing documents (RA v2.14, ESR v2.20, RR v1.11, SPR v1.17, CEF v2.0, CLAUDE.md v2.0) after 12 fixes applied in this review cycle.**

Remaining items are cosmetic/editorial (LOW severity) and do not block engineering buildability.

---

*Scaffold Conformance Review v2.0 | March 27, 2026 | Wiom Internal*
