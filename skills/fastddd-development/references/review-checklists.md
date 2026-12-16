# Review checklists

Identify the actual project layout, versions and authorization mechanism using the [development skill](../SKILL.md#identify-the-project-layout). Pick the checks applicable to the change and layout. Use per-context package locations only when the project uses that layout.

## REV-001: DDD layer rules

Check per-context RICH writes against the layer rules below. For ANEMIC and flat RICH/CQRS, use the project's established service, repository and mapping contracts. Check that the domain stays independent of adapters and that HTTP request and response contracts stay stable.

| # | Check | Typical violation |
|---|--------|---------|
| 1 | Controller never imports PO/Mapper | Controller directly importing OrderPO |
| 2 | Service never imports PO/Mapper | Service directly importing OrderPO |
| 3 | Persistence conversion belongs with the persistence adapter in per-context RICH code. For ANEMIC and flat CQRS, follow their actual mapping contracts. | Domain depends on persistence annotations or adapter types |
| 4 | PayloadBuilder/Assembler lives in application/ | Misplaced in infrastructure/ |
| 5 | Domain depends on no outer layer | Domain importing infrastructure types |
| 6 | **Auxiliary services obey the four-layer rules** — "non-core" services such as audit/message/evidence/attachment likewise never import PO/Mapper | An audit service directly importing its Mapper |
| 7 | In per-context RICH write code, auxiliary services preserve the same persistence boundary. | A RICH message application service couples its use case to the persistence model |
| 8 | **RepositoryImpl carries @Primary only on demand** — the framework does not auto-register domain Repository interfaces; @Primary is needed only when a second implementation Bean exists (typical trigger: an over-broad @MapperScan covering the domain package). Prefer restoring the generated `@MapperScan` filter (`annotationClass = Mapper.class` on the base package) or listing the persistence packages | Startup error "expected single matching bean but found 2" after an over-broad @MapperScan |

Read-side services in a [dedicated read-model package](cross-aggregate-patterns.md#cqrs-read-only-model-cross-aggregate-queries) may use Mappers. Keep those models outside write use cases.

## REV-002: Idempotency

| # | Check | Typical problem |
|---|--------|---------|
| 1 | Idempotent methods early-return when already in the target state | revoke() re-firing events |
| 2 | Application-layer idempotency check + DB unique constraint, both layers | Application check only, no DB constraint |
| 3 | Duplicate-event guard (findByOrderId etc.) | Orchestrator consuming an event twice |

## REV-003: Signature/crypto

| # | Check |
|---|--------|
| 1 | Payload includes all fields, always (no conditional exclusion) |
| 2 | TreeMap + Jackson ORDER_MAP_ENTRIES_BY_KEYS |
| 3 | List fields sorted alphabetically |
| 4 | Dates uniformly UTC ISO-8601 |
| 5 | Signature computed before save() |
| 6 | Infrastructure components initialize fault-tolerantly (a missing key must not block startup) |

## REV-004: External integrations

| # | Check | Typical problem |
|---|--------|---------|
| 1 | External HTTP calls outside @Transactional | Payment API inside the transaction; a slow network exhausts the connection pool |
| 2 | afterCommit triggers follow-up actions | The far end reads stale state during an @Async callback |
| 3 | Webhook idempotency: terminal-state check + optimistic lock | Concurrent callbacks processed twice |
| 4 | Webhook body read with readNBytes | readAllBytes unbounded; readLine drops newlines |
| 5 | External credential null/blank validation | Empty strings passed to SDKs behave unpredictably |
| 6 | HashMap → TreeMap for determinism | HMAC key selection inconsistent across instances |

## REV-005: State machines

| # | Check | Typical problem |
|---|--------|---------|
| 1 | TERMINAL set includes all final states | REFUNDED/FAILED forgotten |
| 2 | Every transition method has a Guard check | State assigned with no validation |
| 3 | Idempotent methods early-return when already in the target state | revoke() re-firing events |
| 4 | Money mutations accumulate, never overwrite | refund() overwriting refundAmount |
| 5 | fail() checks the already-FAILED idempotency | Duplicate failures ignored |
| 6 | Status values consistent with the DDL CHECK constraint | Enum has more values than the DDL allows |
| 7 | **Every lifecycle method has a Guard** — state-transition methods such as `markPaid()`, `ship()`, `cancel()`, `fail()` must each check the precondition state | an aggregate method setting the status unconditionally |
| 8 | **markFailed() accepts multiple source states** — usually both PENDING and RUNNING may transition to FAILED; the Guard should check `status != FAILED` | markFailed() allowing only RUNNING; a PENDING job can never fail |

## REV-006: Async/transaction self-invocation

| # | Check | Typical problem |
|---|--------|---------|
| 1 | Is the @Async method invoked cross-Bean | Same-Bean `this.sendAsync()` bypasses the proxy and runs synchronously |
| 2 | Is @Transactional(REQUIRES_NEW) invoked through the proxy | Same-Bean self-invocation voids the transaction annotation |
| 3 | Are calls inside afterCommit callbacks cross-Bean | `this.asyncMethod()` inside afterCommit still bypasses the proxy |
| 4 | Is the class owning the @Async method Spring-managed | Objects created via `new XxxService()` never go through the proxy |

## REV-007: Cross-aggregate queries

| # | Check | Typical problem |
|---|--------|---------|
| 1 | requireUserId() null check | Unauthenticated requests get 404 instead of 401 |
| 2 | Data isolation — return only the current userId's data | Order records leaked across users |
| 3 | Empty-list guard on batch queries — skip the SQL when ids is empty | `IN ()` syntax error |
| 4 | Null-filter related IDs — strip nulls | `IN (null)` never matches |
| 5 | try-catch around enum fromDbValue() on read paths | An unknown status crashes the whole list |
| 6 | Frontend API type alignment — TS interface field names match the backend DTO | `code` vs `productCode` |
| 7 | Frontend error responses extract body.message | The user only sees "400 Bad Request" |
| 8 | Frontend client matches the configured auth channel. Use credentials:'include' for a cross-origin cookie flow when required. | A stock bearer-JWT endpoint is called with cookies only, or the cookie flow omits credentials |
| 9 | Frontend components reset loading/error state on route change | Stale error state persists |

## REV-008: Outbox orchestration

| # | Check | Typical problem |
|---|--------|---------|
| 1 | **PROCESSING timeout recovery** — the built-in `OutboxDispatcher` is left on, or each polling round starts with `reclaimExpiredLeases` | After a crash, events stuck in PROCESSING forever |
| 2 | **markAsPublished/markAsFailed use REQUIRES_NEW** | Orchestration rollback rolls back the status update too |
| 3 | **Commit-dependent callbacks run after commit.** Bind local listeners to the transaction phase or use a durable Outbox when delivery must survive restart. | A listener sends a notification although the write rolls back |
| 4 | **Idempotency guard on every step** — a `findByOrderId`-style guard plus a DB unique constraint | Retries create duplicate resources |
| 5 | **Event deserialization uses a minimal record** | DomainEvent Jackson deserialization fails |
| 6 | **The orchestration handler reads its driving parameters from configuration or a query** — nothing hardcoded | A new parameter value requires a code change |
| 7 | **A follow-up step with an empty input list is skipped** — `items.isEmpty() → return` | Validation failure on an empty payload |
| 8 | **Integer null safety** — `Integer.valueOf(1).equals(x)` | Unboxing NPE |
| 9 | **Admin endpoints @PreAuthorize** — replay/failed lists need auth | Unauthorized users can replay orchestrations |
| 10 | **Scheduler global exception backstop** — try-catch around the whole polling cycle | One exception kills all subsequent scheduling |
| 11 | **replay marks the outbox event** | After replay the event is still PROCESSING |
| 12 | **A missing required handler has an observable failure outcome.** Validate routes, retain a retryable or quarantined failure, and alert. Only explicitly irrelevant types may be ignored. For transports that report publication only, verify required consumer processing separately. | An unhandled required event looks successfully processed |
| 13 | **OutboxEventRepository method signatures** — IPage vs List, Long vs String | Compile errors |
| 14 | **DbType matches the actual database** | Wrong pagination SQL generated |
| 15 | **Created events are raised after the aggregate id is assigned** — in `RepositoryImpl.save()` after the insert, not in `create()` | Outbox mode: the insert is rejected (`aggregate_id` is `NOT NULL`) and the create endpoint returns 500; local mode: listeners get a null id |

## REV-009: Admin panel

| # | Check | Typical problem |
|---|--------|---------|
| 1 | **Every Admin Controller has @PreAuthorize** + URL pattern backstop | A new Controller forgets the annotation |
| 2 | **Admin authorization at the filter or chain level** — role or permission check on the current principal | Empty allow-list, or identifier case mismatch |
| 3 | **Root layout stays a Server Component** — client child components replace the Navbar | metadata export stops working |
| 4 | **middleware cookie + AdminGuard API, two layers** | Only one layer of protection |
| 5 | **AdminGuard distinguishes 403/401/500** | Service outage shown as Access Denied |
| 6 | **The API client maps 403 to a distinct forbidden error** | 403 mixed in with other errors |
| 7 | **The upload helper sets no Content-Type** — the browser sets the multipart boundary automatically | Manually set header misses the boundary |
| 8 | **fromPO includes the on-read status override** | An expired coupon still shows active |
| 9 | **Text filters use the AppliedFilters pattern** | Every keystroke triggers an API call |
| 10 | **fetchData(page) takes an explicit parameter** — avoids reading a stale value after async setPage | Search still queries the old page number |
| 11 | **BasePO<ID> is generic** — mind the ID type in DTO id fields (strongly typed per the PO declaration, no longer Serializable) | Type errors at the DTO boundary |
| 12 | **IPage.convert(Dto::fromPO)** — not selectList plus a manual stream map | The IPage built-in conversion unused |
| 13 | **QueryService in the application layer** — Controller never imports Mapper directly | Layer rule violation |
| 14 | **Every action button has .catch() error handling** | activate/deactivate fail silently |

## REV-010: Non-functional/ops

| # | Check | Typical problem |
|---|--------|---------|
| 1 | **Rate-limit storage must be bounded** — Caffeine, not ConcurrentHashMap | Unbounded memory growth → OOM |
| 2 | **Rate limiter excludes permit-all paths** — shouldNotFilter skips health/webhook | Internal system calls get rate-limited |
| 3 | **Audit log records failed operations** — `@AfterThrowing` in a project aspect; built in for the framework's `@AuditLog` | Failed refunds leave no record |
| 4 | **Anonymized SQL checks column existence** — subquery JOIN when the table lacks a user_id column | SQL exception |
| 5 | **Invalidated tokens are marked, not deleted** | Deleted → lookups of the token 500 |
| 6 | **BusinessMetrics declares only the metrics actually used** | Dead code for nothing |
| 7 | **Actuator endpoint security** — prometheus/metrics require ADMIN | Metrics data exposed |
| 8 | **Audit logging itself try-caught** — audit failure must not affect business | A full audit table 500s the business |
| 9 | **`sys_audit_log` takes the framework's rows** — `method VARCHAR(200)`, which the generated script has; on PostgreSQL also `success BOOLEAN` — the generated script still says `SMALLINT`; no `审计日志入库失败` in the logs | The table stays empty, audit records exist only in the log file |

## REV-011: Global scan

After all modules are done, run a cross-module global scan:

| # | Check | Typical problem |
|---|--------|---------|
| 1 | **User Controller ownership validation** — userId consistency must be verified | Any authenticated user operating on someone else's resources |
| 2 | **Frontend type field names fully aligned with backend DTOs** | `createdAt` vs `createTime` |
| 3 | **Missing DDL columns** — PO extends VersionedPO but the DDL lacks a version column | Runtime optimistic-lock error |
| 4 | **Service scope authorizes the operation and resource.** Reject missing or unknown scopes. HMAC authentication alone grants no cross-user access. | A service caller can operate outside its scope or tenant |
| 5 | **Rate-limit IP source** — trust only headers rewritten by a verified proxy behind a protected network boundary. Use the socket peer address for direct requests. | A client-controlled header is used as the rate-limit key |
| 6 | **@Audited and try-catch cannot coexist** | A caught exception records the failure as a success |
| 7 | **Admin list-page error handling** — .catch() must set the error state | An expired session shows an empty table |
| 8 | **API documentation switched off outside development** — request `/v3/api-docs`, `/doc.html` and `/swagger-ui/index.html` against the running profile and expect 404; the scaffold's `prod` profile switches them off; for another profile set `springdoc.api-docs.enabled: false` and `springdoc.swagger-ui.enabled: false` — the first alone leaves one WARN line `接口文档配置需要留意：` | API structure leaked |
| 9 | **Scheduler property declarations** — defaults must be declared explicitly in YAML | Invisible and untunable for ops |
| 10 | **Second-round review of fixes** — a large fix batch needs another review round | Fixes introduce new bugs |

## REV-012: Cross-context consistency

Cross-module consistency checks for multi-context projects:

| # | Check | Typical problem |
|---|--------|---------|
| 1 | **No circular dependencies** — the context dependency graph is a DAG; A→B→A is forbidden | `order` ↔ `delivery` importing each other |
| 2 | **Cross-context dependencies follow explicit ports and transaction boundaries.** In per-context RICH, keep direct context dependencies on the agreed domain APIs. An atomic write has a single application transaction, while independent resources use durable coordination. | A Controller calls two independently committing services for an atomic use case |
| 3 | **No duplicate PO definitions** — exactly one PO class maps each table | two contexts each defining a PO for the same table |
| 4 | **Shared tables have a clear owner** — when multiple contexts access one table, exactly one context "owns" the PO and Converter | Two contexts each defining a Converter, diverging |
| 5 | **Shared domain service instead of copy-paste** — logic reused across contexts (e.g. ownership validation loadAndVerifyOwnership) extracted into shared/ | 4 contexts each copying the same ownership-validation method |
| 6 | **Shared error codes centrally defined** — codes reused across contexts (e.g. ORDER_NOT_FOUND) defined as constants, not hardcoded strings per site | `ORDER_FORBIDDEN` independently defined in several files |
| 7 | **Infrastructure layer uniformly uses BusinessException** — RuntimeException forbidden for Repository optimistic-lock conflicts and Converter JSON exceptions | a RepositoryImpl throwing `RuntimeException` on an optimistic-lock conflict |
| 8 | **Public endpoints (permitAll) have signature verification** — payment callbacks, webhooks and other open endpoints must verify HMAC/RSA signatures | A payment callback with no signature verification can be forged |

## REV-013: Endpoint authorization (anti-bypass)

| # | Check | Typical violation |
|---|--------|---------|
| 1 | **Every business endpoint (write + read) has a method- or class-level permission annotation** — never rely on "logged in = allowed" | A Controller with zero permission annotations: any logged-in role reaches every endpoint |
| 2 | **The permission framework's pointcut form is correct** — when a class-level annotation guards inherited endpoints, the pointcut must match the runtime target class (e.g. `@target`), not the declaring class (`@within`), otherwise CRUD endpoints inherited from a base class silently slip through | `@within` leaves an empty-body Controller inheriting BaseCrudController looking guarded while actually exposed |
| 3 | **Class-level pointcuts must be narrowed** — a bare `@target` static-matches too broadly and force-proxies final infrastructure beans → startup crash; combine `@target(...) && within(exact package/class)` | Bare `@target` triggers a CGLIB storm: `Could not generate CGLIB subclass` |
| 4 | **Read endpoints not left unguarded** — list/get/page and other read-only endpoints get the same authorization as writes; the pointcut must cover the read-only base classes | Only CRUD writes guarded; list/get/page exposed |
| 5 | **SecurityFilterChain path matching is exact** — admin paths must not use bare `authenticated` as authorization; use hasRole/permission codes + endpoint annotations as double insurance | `/api/admin/**` with only `authenticated()`: any logged-in user reaches everything |
| 6 | **Permission annotations match the project's actual permission mechanism** — check whether the project uses `@PreAuthorize` (Spring Security) or its own `@RequiresPermission` (project-defined — FastDDD ships neither); do not mix them up | The review assumes `@PreAuthorize` while the project uses its own `@RequiresPermission` |

## REV-014: PII encryption and masking

| # | Check | Typical violation |
|---|--------|---------|
| 1 | **PII columns encrypted at rest** — sensitive fields (ID numbers/phones/addresses/names) use the project's encryption TypeHandler (e.g. `@AesEncryptedTypeHandler`); plaintext at rest is a violation | a phone number stored in plaintext |
| 2 | **PII masked in list/detail responses** — responses must be masked (`@MaskedField` or an on-read override); full PII never sent to the frontend | A list endpoint returning full phone numbers |
| 3 | **Encrypted column widths sufficient** — ciphertext outgrows plaintext; DDL widths must reserve for the ciphertext ceiling (usually plaintext ×1.3~2 + IV/salt) | Truncated data or insert failures after encryption |
| 4 | **Audit logs auto-masked** — password/secret/token/idCard/phone etc. auto-masked before entering the audit trail | The audit trail recording a password in plaintext |
| 5 | **Unique constraints and predicates follow enum/dictionary changes** — when a state machine gains a state or a dictionary code changes, the dedup unique index / partial-index WHERE predicate must be updated in sync | a dedup index predicate `status=1` going stale after the state machine gains new states; the dedup backstop silently gone |
| 6 | **No plaintext PII in outbox event_data** — events carry key fields only; when PII is truly needed, encrypt before serializing; never deserialize into a DomainEvent subclass | The outbox storing an ID number in plaintext |

## REV-015: Permission annotation ↔ seed consistency

> Applies when: retrofitting the permission system, adding Controllers/endpoints, adding permission codes. **Every permission code referenced by an annotation must have a row in `sys_permission` — otherwise the permission check finds no row and rejects every role.** Mock tests cannot catch this (they mock the aspect); it takes a static reflection check or a dev-DB smoke test.

| # | Check | Typical violation |
|---|--------|---------|
| 1 | **`usedCodes ⊆ seededCodes`** — every code in a `@RequiresPermission.value[]` has a matching `permission_code` row in `sys_permission` | `order:order_item:cancel` referenced in code with no row in `init-data.sql` |
| 2 | **Multi-value annotations evaluate as intended.** Use OR for alternatives and AND for intentionally combined grants. Declare either explicitly when the default differs, and record each deliberate AND in the consistency template's `ALLOWED_AND`. | Intended alternatives are treated as cumulative grants |
| 3 | **Each code has exactly one seed source** — codes live in one place (the scaffold's `init-data.sql`, or the project's migration tool once it has one); inserting the same `permission_code` twice violates its UNIQUE constraint | `order:order_item:cancel` inserted by both `init-data.sql` and a later migration script |
| 4 | **Read codes and write codes keep distinct semantics** — a code with `resource_type = 1` (`…:view`) guards GET endpoints only; a write endpoint carries a code with `resource_type = 2` | a `…:view` code on a DELETE endpoint → a read-only role can delete |
| 5 | **Verify both declared seeds and endpoint enforcement.** Use the static template for `@RequiresPermission` projects and positive/negative request-level checks for actual grants. | A green seed test hides a missing enforcement rule or role grant |
| 6 | **Inherited write endpoints of empty `BaseAdminCrudController` subclasses have an explicit security model** — they carry no method-level guard and rely on the class-level annotation; operation-level granularity requires overriding with annotations | An empty-bodied admin controller whose inherited write endpoints are governed only by a class-level read code |

## REV-016: Permission-code health scan

> Applies when: periodic audits of seeded permission codes, role-permission matrix reviews, permission-tree UI completeness checks. **Goal: find orphan codes (seeded but no longer referenced) and mis-named codes (typos that break the `module:resource:operation` convention or leave a write code without its read sibling).**

| # | Check | Typical violation |
|---|--------|---------|
| 1 | **Every seeded code no annotation references is still wanted** — zero references means an orphan (e.g. a code left behind after its endpoint was removed); mark deprecated or clean up | a code left behind after its endpoint was removed → consistency-test Check 2 soft WARN |
| 2 | **Every code follows `module:resource:operation`, and every write code has its `…:view` read sibling** — a mismatch is a typo; menus cannot be grouped by resource and read-only roles lose the resource | `order:oredr_item:create` (typo) next to `order:order_item:view` → consistency-test Check 4 soft WARN |
| 3 | **An operation code shared by multiple endpoints keeps one semantics** — sharing is allowed (e.g. `update` and `updateStatus` both meaning "edit"), but the semantics must not be mismatched | one `…:update` code guarding both update endpoints → reasonable; the same code also guarding deletion → not reasonable |
| 4 | **Codes of one resource share one module segment and one `path`** — menus and permission trees are grouped by module/resource; a wrong module segment lands the code under the wrong menu | an order code written as `system:order_item:create` → it appears under System Settings |
| 5 | **New seed rows reach existing databases** — `init-data.sql` seeds a fresh database; its full replay is not how new rows travel. Keep the file's insert form for its dialect (`ON DUPLICATE KEY UPDATE` on MySQL, `INSERT … SELECT … WHERE NOT EXISTS` on PostgreSQL and H2), keep explicit ids, when used, collision-free, and carry the new rows to an existing database through the project's migration process | a plan to replay the whole seed file against an existing database, or new rows that cannot get there: an id that collides, a form that fails on re-apply |
| 6 | **`permission_name` takes the display label; `permission_code` takes the developer semantics (an ASCII slug)** — never the reverse (button text in the code is typo-prone and unmaintainable) | `permission_code = 'Cancel order'` → should be `order:order_item:cancel` |
