---
name: fastddd-architecture-design
description: 基于 FastDDD 的新系统技术架构设计。当用户要求为某个系统做技术架构设计、基于 FastDDD 设计系统架构、给出 PRD 或需求描述要架构方案、或新项目技术方案时激活。产出架构设计文档、可直接执行的 init-project 命令和验证清单。 Technical architecture design for new systems built on FastDDD. Activate when the user asks for the technical architecture of a system, a design based on FastDDD, a technical proposal for a new project, or an architecture from a PRD. Delivers a design document, a ready-to-run init-project command and a verification checklist.
license: Apache-2.0
---

# FastDDD System Technical Architecture Design

Design-phase workflow for new business systems built on FastDDD. Produces three deliverables: an **architecture design document** (structured Markdown), an **init-project command** (a 1:1 mapping of design decisions to `-Dinit.*` parameters), and a **verification checklist** in two groups — the gates that pass right after scaffolding and those that pass after implementation.

> Positioning: design phase (this skill) → scaffold generation (`fastddd-init` skill) → coding (`fastddd-development` skill) — together they cover the full project lifecycle. This skill does not cover implementation. A formal document with diagrams is outside it too: the Markdown design document is the source, to hand to whatever document tool you use.

> **Output language convention**: all user-facing output — explanations, interview questions, per-phase records, the final design document, checklists, and comments in any code you write — MUST be in the user's language (normally the conversation language). This skill's references and the template are the English source of truth; when rendering Chinese deliverables, apply the term mappings in `references/glossary.md`.

## Baseline (checked on these versions; on upgrade change this block and `references/baseline.md` first, then re-scan the other references)

```text
Framework io.github.gallop.fastddd:*:1.1.4 (tag v1.1.4) + Tooling io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8 (tag v1.0.8)
Two independent version axes: never mix them or write one into the other. The pairing is the entry with status: current in the tooling repository's fastddd-compatibility-matrix.yaml.
JDK: 21 (hard prerequisite)  Spring Boot: 3.5.16  Maven: 3.9+  — both resolve from Maven Central
Maven coordinates use io.github.gallop.fastddd; Java package names are com.gallop.fastddd.*
```

**Upgrade-sync rule**: when FastDDD is upgraded, read the compatibility matrix at the new tags before writing any version here — never infer the pairing from either repository's README alone. Then update this block and the baseline table in `references/baseline.md`, and re-scan the remaining references for version literals. The references are the knowledge source — no FastDDD repository is needed to run this skill.

## Input modes

- **PRD mode**: the user provides a PRD or any requirements document → enter Phase 0 extraction directly
- **Interview mode**: no requirements document → walk through the Phase 0 interview list item by item (one question at a time), then proceed once everything is covered

## Workflow (10 phases, Phase 0-9, executed in order)

### Phase 0 — Requirements understanding
Extract four elements from the PRD/interview: **actors** (who uses it, how many clients), **core scenarios** (business mainline and branches), **data entities** (noun extraction; aggregate/table candidates), **non-functional constraints** (concurrency scale, compliance, existing infrastructure). When there are more than 2 client ends or scenarios involve cross-system collaboration, tighten the corresponding later phases (Phase 2/6).

### Phase 1 — Baseline lockdown
Read `references/baseline.md` and write its technology baseline table into the design document. The scaffold writes `pom.xml` — one dependency per enabled module, referenced through `${fastddd.version}`. The design records which modules it enables and lists anything to add to the generated POM; it does not prescribe another POM shape.

### Phase 2 — Bounded context division
Read the context identification method and naming rules in `references/context-model.md`, and produce a **context inventory** (name / responsibility / key entities) and a **dependency DAG**. The DAG must pass validation: depends only on other contexts' domain layer, acyclic. With multiple contexts, plan the `shared/` components only for logic that a use case actually needs (shared domain services, shared error codes). Mind the naming rules: the scaffold names classes after the contexts and the startup class after the `artifactId`, so the `artifactId` must not produce the name of a generated class.

### Phase 3 — Domain model strategy
Run the **ANEMIC/RICH decision tree** in `references/context-model.md` for every context and produce the model strategy table. Dual-track mixing is allowed (some contexts anemic, some rich, in the same project). The project-level `modelType` takes the dominant model (choose RICH when rich contexts dominate; the ANEMIC modules of that project are then written by hand — see `references/context-model.md`).

### Phase 4 — Module selection
Read the module catalog and decision matrix in `references/module-selection.md`; make an enable/skip decision per module and record the rationale. Deliverable: the module decision table. It maps onto the `init.enable…` switches — the scaffold writes the POM from them — and onto the list of POM additions for the modules without a switch.

### Phase 5 — Data and ID design
Read the table design rules and ID strategy in `references/data-id-security.md`; produce the **table inventory** (table name / owning context / primary key type / optimistic lock or not) — it includes the system tables the scaffold provides — and the ID strategy statement. Once chosen, the ID type must run consistently through all four layers.

### Phase 6 — Security topology
Read the security decision section of `references/data-id-security.md` and decide: default JWT vs own SSO, multi-end channel division, the public list (permit-all) item by item, the SPI implementation plan, the three-segment permission-code plan (Day 1), the sensitive API list (endpoints that must not inherit the generic write endpoints), and what has to be audited. When the system has no login in this phase, record that decision, what protects the endpoints meanwhile, and where CORS comes from.

### Phase 7 — Optional capability decisions
Read `references/capabilities-config.md` and evaluate cache/event/search/monitor enablement one by one, with the cost of enabling — outbox requires a table, Meilisearch requires an instance. Capabilities that stay disabled must not keep stale connection configuration.

### Phase 8 — Configuration baseline
Read the configuration baseline section of `references/capabilities-config.md` and produce the `application.yml` design as changes to the generated files (including the two **default-off** opt-in switches, Duration units, environment variable placeholders, and the `.env.example` list).

### Phase 9 — Deliverable generation
1. Assemble the design document following `references/architecture-doc-template.md` and write it into the target project repository (recommended: `docs/architecture/`)
2. Generate the init-project command from the decision→parameter mapping table in template section 10 (verify parameter names against the `fastddd-init` skill / plugin help output)
3. Attach the verification checklist in two groups: the gates that pass right after scaffolding, and those that pass only after implementation
4. Run the **architecture-level self-check** with `references/traps.md` — go through every item; on any hit, go back to the corresponding phase and fix before delivering
5. Hand over: the command to the `fastddd-init` skill, the document's implementation constraints (template section 12) to the `fastddd-development` skill

## Using this skill

Activate when the user says:
- "为 XX 系统做技术架构设计" / "design the technical architecture for system X"
- "基于 FastDDD 设计系统架构" / "design a system architecture based on FastDDD"
- "新项目技术方案" / "technical proposal for a new project" / "这个 PRD 帮我做架构设计" / "turn this PRD into an architecture design"
- "FastDDD 架构设计" / "FastDDD architecture design"

On execution, first determine the input mode (PRD in hand → straight to Phase 0; no PRD → interview), then run the 10 phases in order. Stop for the user's confirmation at three points — after Phase 2 (requirements and contexts), after Phase 5 (model strategy, modules, data and IDs) and after Phase 8 (security, optional capabilities, configuration) — and record every other phase's output in the design document as it is done. When the user asks not to be interrupted, decide every open point yourself and record the decision with its reason.

## References

- [Baseline](references/baseline.md) — the versions this skill was checked on, the technology baseline table, what the generated POM contains
- [Bounded contexts and model strategy](references/context-model.md) — identifying and naming contexts, the dependency rules, the ANEMIC/RICH decision tree
- [Module selection](references/module-selection.md) — the module catalog and the decision matrix behind the `init.enable…` switches
- [Data, ID and security](references/data-id-security.md) — table and ID rules, security topology, permission codes, audit
- [Optional capabilities and configuration](references/capabilities-config.md) — cache, events, search and monitoring; the `application.yml` baseline
- [Traps](references/traps.md) — the architecture-level self-check for Phase 9
- [Glossary](references/glossary.md) — English ↔ Chinese term mappings
- [Design document template](references/architecture-doc-template.md) — the 13 sections, the decision → parameter table, the verification checklist
