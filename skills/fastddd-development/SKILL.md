---
name: fastddd-development
description: 在已有 FastDDD 项目中实现或评审业务代码，适用于聚合、Repository、Controller、领域事件、外部集成和权限。Use to implement, troubleshoot, or review FastDDD application code and its security, integration, or frontend contracts in an existing project.
license: Apache-2.0
---

# FastDDD Development Practice

Answer in the user's language. Use this skill for implementation or review inside an existing FastDDD project. For initial project creation, use `fastddd-init`.

## Choose the operation

- **Review** — read the requested diff or files, identify the project layout and existing conventions, and pick the applicable [review checks](references/review-checklists.md). Report evidence, file locations, impact and severity. A review request alone is read-only and does not imply fixing findings, replacing sample fields, or changing the database. If verification requires a write or an external service, describe what remains unverified or use an explicitly authorized isolated test.
- **Implement or fix** — locate the existing classes, mappings, and tests. Use the project's current layout and the smallest useful implementation. Replace scaffold fields only when the task requires it and keep the aggregate, persistence, DTO, and schema contract aligned. Resolve material business rules from the code or the user before making a rule-dependent change.
- **Troubleshoot or explain** — inspect the actual dependencies, configuration, active profile and relevant code path. Follow the applicable reference and distinguish confirmed behavior from conditions that still need a runtime test.

## Identify the project layout

Read the effective Maven module and framework version, then inspect the matching package tree and working code. If the project mixes layouts, decide per aggregate or feature. Use the existing arrangement when it differs from a scaffold example.

| Layout | Evidence and workflow |
|---|---|
| **ANEMIC / CRUD** | PO, Mapper, and `IService<T, ID>` or generic CRUD controllers. Follow the existing service and persistence contracts. For sensitive writes use explicit business endpoints and permission checks. |
| **RICH scaffold** | Per-context `domain/application/infrastructure/interfaces` packages. The generated Repository port is in the domain and the Converter and Mapper are in infrastructure. Extend the existing aggregate and service. |
| **Flat RICH/CQRS codegen** | Flat `domain/application/infrastructure` packages with command/query handlers and split Controllers. The generated Repository interface is in `infrastructure.persistence`. Review dependencies and use-case boundaries for this layout. The per-context Repository location is not a review requirement for it. |

`@RequiresPermission`, `@Audited`, `@MaskedField` and `AdminGuard` are project-level patterns. Detect the project's actual authorization and audit mechanism before recommending or writing those types. Framework/API examples target Framework **1.1.3**, JDK 21 and Maven 3.9+. Confirm the current project's APIs before applying them to a different version.

## Implementation and verification

1. Inspect the relevant code, schema or DTO contract and the business rules the change touches. Read only the references needed to resolve the task.
2. Preserve the application transaction boundary for writes. Cross-context atomic writes belong in one application use case with a shared transaction. Use durable orchestration for steps that use independent resources. Apply endpoint authorization and resource ownership to the authenticated principal and the actual operation.
3. Verify the affected module with `mvn -q compile` and the relevant `mvn test` run when the environment supports it. A permissions change needs the applicable annotation/seed checks and request-level tests that demonstrate an allowed role succeeds and a denied role is rejected. Verify a data or event change on an isolated target that matches the affected behavior.
4. Report what ran, its outcome, and checks still needed. Load the project-specific checklist when reviewing the result.

## References

- [Domain model and implementation patterns](references/domain-and-implementation.md) — scaffold anatomy, Repository/Converter, state machines, events, Outbox, auditing and common implementation details.
- [Framework API](references/framework-api.md) — exceptions, typed IDs, `BasePO`, `IdCodec`, response envelope.
- [Cross-aggregate patterns](references/cross-aggregate-patterns.md) — queries, transaction boundaries, BFF and durable orchestration.
- [Security and permissions](references/security-and-permissions.md) — startup SPIs, filter-chain variants, authorization, seeds and smoke tests.
- [Local password login](references/local-rbac-login.md) — when asked to implement local login against the scaffold RBAC tables, apply the tested Java template and run its integration test.
- [External integrations](references/external-integrations.md) — webhooks, external calls and optional services.
- [Frontend integration](references/frontend-integration.md) — response contracts and project-specific SSO flows.
- [Review checklists](references/review-checklists.md) — REV-001 through REV-016, selected according to the identified layout and change.
- [Permission consistency test template](references/RequiresPermissionConsistencyTest_template.java) — adaptable seed contract for a project with `@RequiresPermission`.
