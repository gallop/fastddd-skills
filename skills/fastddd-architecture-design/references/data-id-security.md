# Data, ID and security design (for Phase 5/6)

> Sources: the Framework at tag v1.1.4 (`docs/FASTDDD_REFERENCE.md`, `docs/guides/SPI_REFERENCE.md`, the security module's source) and the two published skills — the `fastddd-init` skill for the [system tables](../../fastddd-init/references/database-setup.md#fresh-database-setup) and the [security module](../../fastddd-init/references/post-generation.md#security-initenablesecuritytrue), the `fastddd-development` skill for [permissions](../../fastddd-development/references/security-and-permissions.md#permission-design), the [ID rules](../../fastddd-development/references/framework-api.md) and [what a response looks like](../../fastddd-development/references/framework-api.md#what-a-response-looks-like). Statements read from the source and not run say so.

## 1. Table design rules (Phase 5)

- Naming: snake_case; business tables carry the prefix of `init.tablePrefix` (`t_` by default), system tables `sys_`
- **The table inventory includes the system tables.** `init-data.sql` creates seven: `sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_audit_log`, `sys_menu`, and one sample business table per context (`init.tablePrefix` + the context name, with sample columns only — the design's own tables replace them). The script creates no users. Applying it is a step of its own on MySQL and PostgreSQL; a project generated for H2 runs it at startup under the `dev` profile. A scaffold without the security module starts and serves against an empty schema (run on Framework 1.1.4): nothing reads the `sys_*` tables then, and the design states that the script is not applied in that phase. `fastddd.event.mode=outbox` adds `outbox_events`; the identity reference adapter adds its tables. Each is listed with its owner (system) and the statement that the project applies it.
- Standard columns on every table: `id`, `create_time`, `update_time`, `create_user`, `update_user`, `deleted` — the fields of the framework's `AuditedPO` that every PO inherits. Do not use aliases such as `created_by` / `created_at`. The framework fills them on insert and update; the user columns come from a `CurrentUserProvider` bean (read at tag v1.1.4): with the security module it is the logged-in user's name, without it the fixed value `system`. A design that needs the real operator in a system without login — an operator field in the request, a header from a gateway — lists its own `CurrentUserProvider` bean as a work item.
- **A `version` column only where it is needed**: tables with concurrent writes on one row (orders, stock, accounts). The PO of such a table `extends VersionedPO<Long>`, which brings the optimistic-lock field; every other PO stays on `BasePO<Long>`. Do not add the column to every table "for generality".
- Every table records its owning context. **No foreign key between the tables of two contexts** — reference the other aggregate through the domain-layer Repository, or through domain events.

## 2. ID strategy (once chosen, it threads through all four layers)

| `init.idStrategy` | Type | Fits | Watch out |
|---|---|---|---|
| **`ASSIGN_ID`** (snowflake, the default) | `Long` | Distributed, no dependency on database auto-increment | **Frontend precision loss**: a 19-digit snowflake id does not survive browser `JSON.parse` as a number. The fix is the framework's Jackson switch (Long → String), which is **off by default** — a decision for the configuration baseline (Phase 8) |
| `AUTO` (auto-increment) | `Long` | One database, low-concurrency internal tables | Not usable with sharding or several write nodes |
| `INPUT` / `NONE` | — | The application assigns the id itself / the database's default | The project owns uniqueness |

These four are the only values `init-project` accepts: `init.idStrategy` takes `AUTO`, `ASSIGN_ID`, `INPUT` and `NONE` in any case, and any other value fails the build before anything is generated (run: `UUID` was refused with `init.idStrategy 必须是 AUTO, ASSIGN_ID, INPUT, NONE（不区分大小写）。当前值: 'UUID'`).

- **One ID type through all four layers**: `PO.id`, the aggregate-root ID and the Controller's type variable are the same Java type (`BasePO<ID>` is generic — the `fastddd-development` skill has the rules and the `IdCodec<ID>` SPI).
- **ID as `Long`, received by the frontend as a number, is the classic precision accident.** Its fix has a second effect: the Jackson switch also sets the date-time format (`yyyy-MM-dd HH:mm:ss` by default) and turns the response envelope's `timestamp` into a string. Both go into the API conventions of the document.

## 3. Security topology (Phase 6)

**When the system has no login in this phase**, the first decision is that one: the document records it with its reason and states what protects the endpoints meanwhile — a network that only the intended clients reach, a gateway in front, nothing. Three things follow, and the design says them: every endpoint is open to whoever reaches the server; the framework's CORS configuration comes with the security module only, so a browser front end on another origin needs the project's own CORS configuration or the same origin; and turning security on later is a change to the POM, the configuration and the two SPIs — a work item when login is expected in a later phase. The subsections below on channels, public list, SPIs and permission codes then stay in the document, marked "reserved — security not enabled in this phase".

### Authentication decision (two paths, do not mix)

- **Path A: the framework's JWT login** (access token + refresh token, BCrypt passwords). Bridge the project's users through the two SPIs, `SecurityIdentityService` and `SecurityPermissionService`. The scaffold generates one skeleton per SPI (`AppIdentityService`, `AppPermissionService`); both are replaced, and exactly one implementation of each SPI may exist. Code login additionally needs `CodeLoginIdentityService` (`docs/guides/SPI_REFERENCE.md` §2.2 in the Framework).
  - **Where revocations live**: logout and every used refresh token are recorded in the framework's in-memory store, so they hold on that instance only and until its next restart. A design with several instances, or with logouts that have to outlive a restart, lists its own `JwtTokenRevocationStore` bean as a work item (the `fastddd-development` skill: [Where revocations are kept](../../fastddd-development/references/local-rbac-login.md#where-revocations-are-kept)).
- **Path B: the enterprise already has SSO / OAuth2.** The project defines its own `SecurityFilterChain` bean and adds its token filter to it; the framework's chain backs off by itself — no YAML switch is involved — and the current user comes from the SecurityContext. **`fastddd.security.jwt.enabled` stays on**; what `false` would remove, and how to drop only the framework's local login (`fastddd.security.local-auth.enabled: false`), is in the `fastddd-development` skill ([SecurityFilterChain replacement strategy](../../fastddd-development/references/security-and-permissions.md#securityfilterchain-replacement-strategy)).

### Multi-end channels (security module)

Channels are a **token-claim-level** mechanism of the security module (read from its source at tag v1.1.4; `docs/guides/SPI_REFERENCE.md` §2.6). One application declares one channel in `fastddd.security.jwt.channel` — `DEFAULT`, `ADMIN`, `CUSTOMER`, `MERCHANT` — the token carries a `channel` claim, and the filter rejects a token of another channel. The check runs only for an application on a channel other than `DEFAULT`, and without `fastddd.security.jwt.strict-channel` a token of channel `DEFAULT` passes everywhere. **The framework isolates nothing by path prefix.**

| Channel | Route prefix (team convention, enforced by the project) | Scenario |
|---|---|---|
| `DEFAULT` | `/api/**` | Single-end system |
| `ADMIN` | `/api/admin/**` | Back office |
| `CUSTOMER` | `/api/app/**` or `/api/customer/**` — the project picks one | Customer end |
| `MERCHANT` | `/api/merchant/**` | Merchant end |

`fastddd.security.jwt.channel` and `fastddd.security.jwt.strict-channel` are not written as generated — `DEFAULT` and `false` apply.

The design document states, per end: the route prefix, the login entry, and the channel of the deployment that serves it. Two shapes are possible. **One deployment per end**, each on its own channel: the channel claim does the separation. **One deployment** on `DEFAULT`: the ends are separated by roles, through the method-level check on every endpoint (`@PreAuthorize("hasRole('ADMIN')")` — the `fastddd-development` skill: [Admin defense-in-depth](../../fastddd-development/references/security-and-permissions.md#admin-defense-in-depth-four-layers)). A URL rule as a backstop needs the project's own `SecurityFilterChain`, and that replaces the framework's chain — the replacement strategy above then applies to the whole application. A route prefix by itself isolates nothing.

### permit-all minimization (Day-1 red line)

- Public addresses are only: login, captcha, health check, API documentation
- **No wildcard of the project's own** — `/api/auth/**`, `/api/public/**` and the like ship a whole group of endpoints unauthenticated. The framework's two default wildcards, `/public/**` and `/auth/**`, stay in the list only while the project really serves public addresses under them
- A public address that must not be public is a CRITICAL architecture-review finding
- Setting `fastddd.security.http.permit-all-paths` **replaces the framework's default list as a whole** — the documentation paths and `/error` included. The list in the design document is therefore the complete list; an entry left out answers 401 afterwards, the login endpoints themselves included. The default list is in the `fastddd-init` skill ([Security](../../fastddd-init/references/post-generation.md#security-initenablesecuritytrue))

### SPI implementation plan (mandatory when the security module is enabled)

| SPI | Responsibility | Implementation essentials |
|---|---|---|
| `SecurityIdentityService` | username / password → user identity | Bridge to the project's user table (Path A). `loadUserByUsername` returns the user with the **BCrypt hash** and the authorities that `hasRole` / `hasAuthority` read; the generated skeleton throws `UnsupportedOperationException` |
| `SecurityPermissionService` | userId → role codes and permission codes | `getRolesByUserId` / `getPermissionsByUserId`; their results become the token's authorities. The generated skeleton returns empty lists, so login works and every check answers 403 until it is replaced. Exactly one implementation |
| `CodeLoginIdentityService` | (optional) captcha / SMS login | May stay unimplemented when code login is unused |

### Permission codes (planned on Day 1; output of Phase 6)

```
read code     <module>:<resource>:view           resource_type = 1    e.g. system:user:view
write code    <module>:<resource>:<operation>    resource_type = 2    e.g. order:item:create
```

- **Three segments**, lowercase ASCII, `snake_case` inside a segment. There are no two-segment menu or umbrella codes: a code is the permission of one kind of access, seeded once in `init-data.sql` (or the project's migration tool) and granted through `sys_role_permission`
- **Every write endpoint carries a method-level permission annotation**; a `…:view` code guards reads only. The annotation is **project code** — FastDDD ships none. `@RequiresPermission` with its `Logical` enum is the project's own, defined after the minimal annotation in the `fastddd-development` skill, together with the consistency test ([Day-1 rules](../../fastddd-development/references/security-and-permissions.md#day-1-rules)). The seven write endpoints of `BaseAdminCrudController` are inherited: for a resource that keeps them, the project's annotation has to reach inherited methods — or the resource gets explicit endpoints, each with a write code of its own
- The design document produces the **permission-code plan table** (module → resource → read code / write-code enumeration), the single source for the later seeds and endpoint annotations

### Sensitive API rules

- Financial, deletion and export endpoints **do not inherit the generic write endpoints** of `BaseAdminCrudController` (create, createBatch, updateById, update, updateBatch, delete, deleteBatch). They are defined separately, each with a write code of its own
- `JWT_SECRET`: at least 64 bytes of random data, injected through an environment variable, never committed. Framework 1.1.4 refuses to start without it or with a placeholder

### Audit decision

Decide what has to leave an audit trail, and with what:

- **`@AuditLog`** (framework, in the security module) is the first choice when the module is in the project. Put it on the methods that change sensitive data (`@AuditLog(value = "create order", type = OperationType.INSERT)`); the built-in aspect masks sensitive parameters and writes to `sys_audit_log`, one of the seven system tables. Before applying `init-data.sql`, make the one change the `fastddd-init` skill's `database-setup.md` gives for PostgreSQL (`success BOOLEAN DEFAULT TRUE`). **On PostgreSQL the script comes before the first audited call**: when the table is missing, the framework creates it itself with a `success` column that then rejects the rows (the `fastddd-development` skill: [Auditing](../../fastddd-development/references/domain-and-implementation.md#auditing-the-frameworks-auditlog-or-a-project-level-audited))
- Without the security module: a project-level annotation plus an aspect (the `fastddd-development` skill: [Auditing](../../fastddd-development/references/domain-and-implementation.md#auditing-the-frameworks-auditlog-or-a-project-level-audited))
- The design lists the operations to audit — at least the sensitive ones from the list above

## Output specifications (Phase 5 + 6)

1. **Table inventory**: | table name | context | primary key strategy | version column? | notes | — system tables included
2. **ID strategy statement**: the `init.idStrategy` value, the Java type, where the Jackson switch lands
3. **Channel division table** + **permit-all list** (path by path)
4. **SPI implementation plan table** + **permission-code plan table** + **sensitive API list** + **audit decision**
