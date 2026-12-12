---
name: fastddd-development
description: 在已有 FastDDD 项目中实现、修改或排查业务功能，适用于新增接口、取消或审批等业务操作、状态流转、数据落库、权限和种子数据。也用于只读评审 FastDDD 的 diff、代码片段或改动描述，包括分层、事务边界和权限。Use for changes and troubleshooting in FastDDD projects, including integrations, and for read-only reviews of a diff, snippet, or described change.
license: Apache-2.0
---

# FastDDD Development Practice

Answer in the user's language. Use this skill for implementation or review inside an existing FastDDD project. For initial project creation, use `fastddd-init`.

## Choose the operation

- **Review** — start with the supplied evidence. For a self-contained diff, snippet, or description, give the review directly from the stated layout, version and behavior. Inspect repository files only when a specific missing fact could change a finding. Use the applicable [review checks](references/review-checklists.md), then report evidence, file locations, impact and severity. Keep review work read-only. If verification requires a write or an external service, describe what remains unverified or use an explicitly authorized isolated test.
  When the review request calls out a layout, package location, or dependency boundary, give it an explicit judgment in the final review. State whether it fits the project's conventions, is a defect, or needs more evidence, and give the reason from the stated layout or inspected code. Include relevant conforming items even when a separate finding blocks the change.
  When reviewing writes that must be atomic on one database, name the application use case that should own the transaction and state that both writes must join it through the same transaction manager.
- **Implement or fix** — use the [implementation and verification steps](#implementation-and-verification). Extend the current layout and limit changes to the requested behavior.
- **Troubleshoot or explain** — inspect the actual dependencies, configuration, active profile and relevant code path. Follow the applicable reference and distinguish confirmed behavior from conditions that still need a runtime test.

## Identify the project layout

When the task requires work with repository files, read the effective Maven module and framework version, then inspect the matching package tree and working code. If the project mixes layouts, decide per aggregate or feature. Use the existing arrangement when it differs from a scaffold example.

| Layout | Evidence and workflow |
|---|---|
| **ANEMIC / CRUD** | PO, Mapper, and `IService<T, ID>` or generic CRUD controllers. Follow the existing service and persistence contracts. For sensitive writes use explicit business endpoints and permission checks. |
| **RICH scaffold** | Per-context `domain/application/infrastructure/interfaces` packages. The generated Repository port is in the domain and the Converter and Mapper are in infrastructure. Extend the existing aggregate and service. |
| **Flat RICH/CQRS codegen** | Flat `domain/application/infrastructure` packages with command/query handlers and split Controllers. The generated Repository interface is in `infrastructure.persistence`. Review dependencies and use-case boundaries for this layout. The per-context Repository location is not a review requirement for it. |

`@RequiresPermission`, `@Audited`, `@MaskedField` and `AdminGuard` are project-level patterns. Detect the project's actual authorization and audit mechanism before recommending or writing those types. Framework/API examples target Framework **1.1.4**, JDK 21 and Maven 3.9+. Confirm the current project's APIs before applying them to a different version.

## Implementation and verification

1. **Find the affected code.** Identify the Maven module, entry point and nearby tests. For a change in one context, follow that entry point to the relevant application service, model and mappings. Check the active schema or migration and authorization path when the operation touches data or access. Open supporting references for the rules the change needs.
2. **Identify the acceptance rules and implement.** Resolve material rules from the request or existing code, including allowed and rejected states, repeats, permission and response when applicable. In a RICH project, put state rules on the aggregate and save through the existing transactional application use case. Keep the mapped schema, DTO and seed or migration aligned with the change, including any required business table missing from a scaffold. Use the authenticated principal and the actual operation for authorization and ownership. For cross-context atomic writes, use one application use case and one transaction. For independent resources, follow the project's durable orchestration.
3. **Verify the changed behavior and its regressions.** From the affected module, use the project's Maven entry point to run the relevant tests together. A test run compiles the application. Use a compile check when it is the available verification. Check the Maven exit code and the current test counts. Keep the log and inspect the first relevant cause before retrying a failure. Run a baseline build when it is needed to reproduce an issue or required by the project. Use an isolated target for data or event tests. For permissions, apply the project's seed checks and verify allowed and denied requests, including unchanged data after a denied write. Use a granted non-admin account when the endpoint is authorized by a permission. For working scaffold-backed local login, use the [local login completion checks](references/local-rbac-login.md#verify-before-handing-off).
4. **Report and finish.** Once the required checks pass, report the changed behavior, relevant files, command and test result. If verification is blocked, report what ran and the specific remaining check.

## References

- [Domain model and implementation patterns](references/domain-and-implementation.md) — scaffold anatomy, Repository/Converter, state machines, events, Outbox, auditing and common implementation details.
- [Framework API](references/framework-api.md) — exceptions, typed IDs, `BasePO`, `IdCodec`, response envelope.
- [Cross-aggregate patterns](references/cross-aggregate-patterns.md) — queries, transaction boundaries, BFF and durable orchestration.
- [Security and permissions](references/security-and-permissions.md) — startup SPIs, filter-chain variants, authorization, seeds and smoke tests.
- [Local password login](references/local-rbac-login.md) — when asked to implement local login against the scaffold RBAC tables, apply the two tested Java templates and run the integration test.
- [External integrations](references/external-integrations.md) — webhooks, external calls and optional services.
- [Frontend integration](references/frontend-integration.md) — response contracts and project-specific SSO flows.
- [Review checklists](references/review-checklists.md) — REV-001 through REV-016, selected according to the identified layout and change.
- [Permission consistency test template](references/RequiresPermissionConsistencyTest_template.java) — adaptable seed contract for a project with `@RequiresPermission`.
