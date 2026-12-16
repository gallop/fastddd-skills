# Architecture-level trap self-check list (for Phase 9)

> Sources: the Framework's public documents at tag v1.1.4 (`docs/FASTDDD_REFERENCE.md`, `docs/security/INTEGRATION_GUIDE.md`) and the two published skills. Walk through every item; on any hit, go back to the corresponding phase, fix, then deliver.

## A. Architecture decisions (before the design document is finalized)

| # | Check | Consequence if hit |
|---|---|---|
| A1 | Are both opt-in switches (response wrapper / Jackson) explicitly stated on or off, with the reason, in the configuration baseline | Silent loss: snowflake ids that lose precision in the browser; a response structure other than the one the frontend expects |
| A2 | Is the context DAG acyclic, with cross-context dependencies on the domain layer only | A cycle compiles — the Java compiler does not catch it; what then happens at startup depends on how the beans are injected (not run; the rule of the `fastddd-development` skill forbids the cycle either way) |
| A3 | Do RICH contexts stay on their own Controllers? The generic write endpoints of `BaseAdminCrudController` (seven: `create`, `createBatch`, `updateById`, `update`, `updateBatch`, `delete`, `deleteBatch`) work on a PO and skip the aggregate | Domain invariants bypassed; the rich model exists in name only |
| A4 | With security on: are sensitive APIs (financial / delete / export) kept off the generic write endpoints — defined separately, each with a write code | Privilege escalation |
| A5 | With security on: is the public list enumerated item by path, with no wildcard of the project's own | A whole endpoint group exposed unauthenticated (CRITICAL) |
| A6 | With security on: are the three-segment permission codes planned on Day 1, not patched in during implementation | Seeds and endpoint annotations diverge; rework |
| A7 | For outbox mode: is the `outbox_events` table scheduled (DDL from the `fast-ddd-event` jar), are aggregate ids assigned before the first event, are handlers idempotent | The create request fails (`aggregate_id` is `NOT NULL`); follow-up work lost or done twice |
| A8 | Has connection configuration for disabled capabilities been removed | Hidden dependencies, startup failure, or a connection to production middleware by accident |
| A9 | Is the ID type the same in all four layers, and is the Jackson switch decided for `Long` ids | Frontend id precision loss |
| A10 | Do the `fast-ddd-*` dependencies carry `${fastddd.version}` with no hand-written version, and does the document prescribe nothing but the generated POM plus its listed additions | Version split; a POM that does not compile |
| A11 | Is JDK 21 a hard constraint for the whole team — local and CI | JDK 17 fails the build |
| A12 | Does the `artifactId` avoid every class name the scaffold generates from a context (`<context>Service`, `<context>Controller`, …) | Two classes of one name; since Tooling 1.0.9 `init-project` stops with `启动类的名字不能与上下文生成的类同名：…` before generating |
| A13 | Are context names lowercase `snake_case`, and none of them a Java reserved word | Mangled class and table names; a project that fails to compile |
| A14 | With own SSO: does the design keep `fastddd.security.jwt.enabled` on | Permission annotations stay in the code and stop being enforced — silently |
| A15 | Does the table inventory include the system tables (the seven `sys_*` tables, `outbox_events`), and does it say who applies the script | Login and audit fail on a missing table |
| A16 | Is every parameter of the command one of the plugin's, are both version parameters written, is `init.language` decided | A scaffold that differs from the design |
| A17 | Is the verification checklist split into gates that pass right after scaffolding and gates that pass after implementation — and does no gate depend on a module that is switched off | A checklist that can never be green, or a module enabled only to satisfy a check |
| A18 | When identity is adopted: is security on in the same command (`init.enableSecurity=true`)? The identity starter brings Spring Security with it | Without the framework's chain, Spring Boot's default one secures every address and nothing can log in |
| A19 | Without security: does the document say what protects the endpoints meanwhile, and where CORS comes from for a browser front end on another origin | Endpoints open to whoever reaches the server; the front end blocked by the browser |

## B. Structural reservations (state them in the design document's "implementation constraints" section)

The rules behind them are in the `fastddd-development` skill; the document quotes the ones that apply.

| # | Check | Consequence if hit |
|---|---|---|
| B1 | On `expected single matching bean but found 2`: restore the `Mapper` filter of `@MapperScan` (the generated form) or narrow the scan to `infrastructure.persistence`; `@Primary` on the RepositoryImpl only if neither is possible ([The Repository trio](../../fastddd-development/references/domain-and-implementation.md#the-repository-trio)) | Injection ambiguity; startup failure |
| B2 | The id bridge in `save()` stays as generated: `((Number) po.getId()).longValue()`, never a raw cast | Integer → Long `ClassCastException` at run time |
| B3 | Outbox listeners read an event through a small record with the needed fields, not through the event class ([Minimal event deserialization](../../fastddd-development/references/domain-and-implementation.md#minimal-event-deserialization)) | Deserialization failure on the consumer side |
| B4 | Entities and POs use `@Getter` / `@Setter`, not `@Data` (the Framework's `docs/security/INTEGRATION_GUIDE.md`) | `equals` / `hashCode` / `toString` from `@Data` conflict with framework proxies |
| B5 | `BusinessException` is built only with constructors that exist ([Framework API reference](../../fastddd-development/references/framework-api.md)) | Compile failure |
| B6 | The startup class keeps its `@MapperScan` | Mappers not injected; no qualifying bean |
| B7 | The optimistic-lock `version` is on demand — `VersionedPO` only for a table that has the column | Pointless conflicts, or the table that needs the lock goes unlocked |

## C. Configuration

| # | Check |
|---|---|
| C1 | All `Duration` values carry units — a property declared as a plain number takes the bare number, such as `fastddd.monitor.sql.slow-query-threshold` (milliseconds) |
| C2 | No duplicate top-level YAML keys |
| C3 | CORS lists use YAML list syntax |
| C4 | All secrets and passwords as `${ENV_VAR}` placeholders + a complete `.env.example` |
| C5 | Configuration keys copied from the generated file, not hand-typed |

## Usage

Before the Phase 9 delivery, walk tables A / B / C item by item and append the results to section 13 of the design document: one row per check (| # | check | passed? | disposition |), then the summary table the template shows. A check that does not apply to the project is marked "not applicable" with the reason, not skipped. Category B items are "implementation constraints": they go into the document's dedicated section and are the input handed to the `fastddd-development` skill.
