# Wiom OS Bot — Repository Structure & Consumption Guide

**Locked:** March 21, 2026
**Repo:** https://github.com/mukulyadav-dev/wiom-os-bot

---

## How to Consume

Every document is a **single consolidated file** — no amendment chains to follow. Each directory has a README pointing to the current locked version. From March 22, 2026 onward, new amendments go in `amendments-post-21-march-2026/` directories as separate files until the next consolidation.

---

## Repository Structure

```
wiom-os-bot/
├── context/
│   ├── os/                                    # 13 Operating Systems
│   │   ├── asset-custody/
│   │   │   ├── base/Asset_Custody_OS_v1_5_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/  (empty — future amendments here)
│   │   │   └── README.md
│   │   ├── capability-intervention/
│   │   │   ├── base/Capability_Intervention_OS_v1_1_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── capacity-coverage/
│   │   │   ├── base/Capacity_Coverage_OS_v1_2_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── compensation/
│   │   │   ├── base/Compensation_OS_v1_9_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── connection-lifecycle/
│   │   │   ├── base/Connection_Lifecycle_OS_v1_2_LOCKED.md
│   │   │   ├── Appendix_A/  (event schemas, source authority matrix)
│   │   │   ├── Appendix_B/  (validation logic — DRAFT)
│   │   │   ├── Appendix_C/  (cross-OS compatibility matrix)
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── customer-access-entitlement/
│   │   │   ├── base/Customer_Access_Entitlement_OS_v1_0_LOCKED.md
│   │   │   ├── CAEO_Lock_Package_Index.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── demand-allocation/
│   │   │   ├── base/Demand_Allocation_OS_v1_4_LOCKED.md
│   │   │   ├── DA_OS_Appendix_B_Routing_Algorithm_v1_0.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── enforcement/
│   │   │   ├── base/Enforcement_OS_v1_6_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── execution-tracker/
│   │   │   └── OS_Execution_Tracker_v2_22.md
│   │   ├── exit/
│   │   │   ├── base/Exit_OS_v1_7_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── payments/
│   │   │   ├── base/Payment_Settlement_OS_v1_7_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── quality/
│   │   │   ├── base/Quality_OS_v1_9_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── support-resolution/
│   │   │   ├── base/Support_Resolution_OS_v1_1_LOCKED.md
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   └── visibility/
│   │       ├── base/Visibility_OS_v1_3_LOCKED.md
│   │       ├── amendments-post-21-march-2026/
│   │       └── README.md
│   │
│   ├── architecture/                          # Authority Layer + Specs
│   │   ├── spr/
│   │   │   ├── SPR_v1_12_LOCKED.md            # 183 parameter IDs
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── esr/
│   │   │   ├── ESR_v2_8_LOCKED.md             # 118 canonical events
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── runtime-architecture/
│   │   │   ├── RA_v2_8_LOCKED.md              # 14 services + 2 surfaces
│   │   │   ├── amendments-post-21-march-2026/
│   │   │   └── README.md
│   │   ├── scaffold/
│   │   │   ├── Engineering_Scaffold_v2_8_LOCKED.md
│   │   │   └── amendments-post-21-march-2026/
│   │   ├── surface-specs/
│   │   │   └── CRV_SPEC_01_v1_0_LOCKED.md
│   │   ├── flow-specs/
│   │   │   ├── INC_SPEC_01_v1_0_LOCKED.md
│   │   │   ├── RH_SPEC_01_v1_0_LOCKED.md
│   │   │   ├── RH_SPEC_02_v1_0_LOCKED.md
│   │   │   └── CSP_Onboarding_Flow_Spec_v1_0_DRAFT.md
│   │   ├── build-spec/
│   │   │   └── Service_Build_Spec_Template_v2_3_LOCKED.md
│   │   ├── rms-spec/
│   │   │   └── amendments-post-21-march-2026/
│   │   ├── EVS_v1_0_LOCKED.md                 # Enforcement Verification Standard
│   │   ├── Exclusion_Policy_v1_0_LOCKED.md    # Re-entry ban rules
│   │   ├── Captive_Portal_Enforcement_Spec_v1_0_DRAFT.md
│   │   ├── Routing_Registry_v1_4_LOCKED.md    # 118 events mapped
│   │   ├── Architecture_Navigation_Guide_v1_0_LOCKED.md
│   │   └── reference/                         # Design notes, taxonomy, governance framework
│   │
│   ├── root/                                  # L1 — Vision, Preamble, Doctrines
│   ├── reset/                                 # L2 — Systems Thinking, Push to Pull
│   ├── partner/                               # L3 — Partner 101, Primitives
│   └── config/                                # L6 — System Prompt, Slack Workflow
│
├── bot.py                                     # Slack bot entry point
├── context_loader.py                          # Document loader + index builder
├── config.py                                  # Bot configuration
│
├── Binding_Decisions_Document_v2_4_FINAL (1).md   # BDN — 43 governance decisions
├── Team_Audit_Response_v1_0.md                    # SD's team audit disposition
├── Mukul_Handoff_Brief.md                         # Phase 2+3 task list
├── Mukul_Phase7_Scaffold_Fixes.md                 # Phase 7 fix instructions
├── OS_Pristine_Audit_Report_v2.md                 # Audit report (all 14 blockers resolved)
├── OS_Pristine_Audit_Plan_v2.md                   # 5-pass audit methodology
└── REPO_STRUCTURE.md                              # This file
```

---

## Current Locked Versions (March 21, 2026)

### 13 Operating Systems

| # | OS | Version | File |
|---|-----|---------|------|
| 1 | Connection Lifecycle OS | v1.2 | `context/os/connection-lifecycle/base/Connection_Lifecycle_OS_v1_2_LOCKED.md` |
| 2 | Demand & Allocation OS | v1.4 | `context/os/demand-allocation/base/Demand_Allocation_OS_v1_4_LOCKED.md` |
| 3 | Quality OS | v1.9 | `context/os/quality/base/Quality_OS_v1_9_LOCKED.md` |
| 4 | Enforcement OS | v1.6 | `context/os/enforcement/base/Enforcement_OS_v1_6_LOCKED.md` |
| 5 | Compensation OS | v1.9 | `context/os/compensation/base/Compensation_OS_v1_9_LOCKED.md` |
| 6 | Payment & Settlement OS | v1.7 | `context/os/payments/base/Payment_Settlement_OS_v1_7_LOCKED.md` |
| 7 | Exit OS | v1.7 | `context/os/exit/base/Exit_OS_v1_7_LOCKED.md` |
| 8 | Asset Custody OS | v1.5 | `context/os/asset-custody/base/Asset_Custody_OS_v1_5_LOCKED.md` |
| 9 | Capacity & Coverage OS | v1.2 | `context/os/capacity-coverage/base/Capacity_Coverage_OS_v1_2_LOCKED.md` |
| 10 | Visibility OS | v1.3 | `context/os/visibility/base/Visibility_OS_v1_3_LOCKED.md` |
| 11 | Support & Resolution OS | v1.1 | `context/os/support-resolution/base/Support_Resolution_OS_v1_1_LOCKED.md` |
| 12 | Capability Intervention OS | v1.1 | `context/os/capability-intervention/base/Capability_Intervention_OS_v1_1_LOCKED.md` |
| 13 | Customer Access Entitlement OS | v1.0 | `context/os/customer-access-entitlement/base/Customer_Access_Entitlement_OS_v1_0_LOCKED.md` |

### Authority Layer

| Document | Version | File | Key Numbers |
|----------|---------|------|-------------|
| System Parameter Registry | v1.12 | `context/architecture/spr/SPR_v1_12_LOCKED.md` | 183 IDs (P1-P176 + RC-01-RC-07) |
| Event Schema Registry | v2.8 | `context/architecture/esr/ESR_v2_8_LOCKED.md` | 118 canonical events |
| Runtime Architecture | v2.8 | `context/architecture/runtime-architecture/RA_v2_8_LOCKED.md` | 14 services + 2 surfaces |
| Engineering Scaffold | v2.8 | `context/architecture/scaffold/Engineering_Scaffold_v2_8_LOCKED.md` | Full build scaffold |
| Routing Registry | v1.4 | `context/architecture/Routing_Registry_v1_4_LOCKED.md` | 118 events mapped |

### Standalone Specs

| Document | File |
|----------|------|
| EVS v1.0 | `context/architecture/EVS_v1_0_LOCKED.md` |
| Exclusion Policy v1.0 | `context/architecture/Exclusion_Policy_v1_0_LOCKED.md` |
| CRV-SPEC-01 v1.0 | `context/architecture/surface-specs/CRV_SPEC_01_v1_0_LOCKED.md` |
| Build Spec Template v2.3 | `context/architecture/build-spec/Service_Build_Spec_Template_v2_3_LOCKED.md` |
| Captive Portal Spec v1.0 | `context/architecture/Captive_Portal_Enforcement_Spec_v1_0_DRAFT.md` |
| Onboarding Flow Spec v1.0 | `context/architecture/flow-specs/CSP_Onboarding_Flow_Spec_v1_0_DRAFT.md` |

---

## Amendment Protocol (Post March 21, 2026)

1. New amendments go in `amendments-post-21-march-2026/` directory of the relevant OS or registry
2. Amendment files are named: `{OS_Name}_v{X.Y}_Amendment.md`
3. Amendments reference the current base version they modify
4. Amendments are NOT merged into base until the next consolidation cycle
5. READMEs are updated to list both base + any new amendments
6. Base files are NOT modified — they represent the March 21 locked baseline

---

## Quick Reference

```
QUESTION ABOUT...              → OPEN THIS FILE
Connection changes state       → CL OS v1.2
Allocation decision            → D&A OS v1.4 + Appendix B (routing algorithm)
Quality evaluated              → Quality OS v1.9
Enforcement action             → Enforcement OS v1.6 + EVS v1.0
CSP money calculated           → Compensation OS v1.9
CSP money paid                 → Payment OS v1.7
CSP exits                      → Exit OS v1.7
Device changes hands           → Asset Custody OS v1.5
Zone capacity changes          → Capacity OS v1.2
CSP sees something             → Visibility OS v1.3
Complaint filed                → SR OS v1.1
CSP gets intervention help     → CI OS v1.1
Customer internet access       → CAEO v1.0
Event question                 → ESR v2.8
Parameter question             → SPR v1.12
Who can emit what              → RA v2.8
Engineering boundary           → Scaffold v2.7
Build spec structure           → Build Spec Template v2.3
FPV verification rules         → EVS v1.0
Re-entry after exit            → Exclusion Policy v1.0
```

---

*Repo Structure Guide | March 21, 2026 | Wiom Internal*
