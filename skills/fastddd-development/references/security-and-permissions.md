# Security and permissions

What an `init-project` scaffold with `init.enableSecurity=true` provides, what you must implement before login works, how to design permission codes against the scaffold's tables, and the permission-consistency test. Part of the `fastddd-development` skill.

> **Project-level names**: `@RequiresPermission` and `AdminGuard` come from real FastDDD projects — FastDDD ships none of them. Pieces marked **framework** are framework classes.

## What the scaffold provides

| Piece | Where | State right after `init-project` |
|---|---|---|
| JWT authentication (**framework**) | `fast-ddd-security-starter`; `fastddd.security.jwt.*` in `application.yml` | Works once `JWT_SECRET` is set — at least 64 UTF-8 bytes of random data, no placeholder words (`secret: ${JWT_SECRET}`, no default; tokens last 24h) |
| Login endpoints (**framework**) | `AuthController`: `POST /api/auth/login`, `/logout`, `/refresh`; `GET /api/auth/userinfo` | Registered automatically; a bean named `authController` replaces it |
| Identity bridge (**framework** SPI `SecurityIdentityService`) | `security/AppIdentityService.java` | **Skeleton** — `loadUserByUsername` and `getUserInfo` throw `UnsupportedOperationException` |
| Permissions and roles of a user (**framework** SPI `SecurityPermissionService`) | `security/AppPermissionService.java` | **Skeleton** — both methods return empty lists: login works, and every `hasRole(...)` / `hasAuthority(...)` check answers 403 |
| Tables and seeds | `init-data.sql`: `sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_audit_log`, `sys_menu`; role `ADMIN`; codes `system:user:view/create/update/delete`, `system:role:view/assign`, `system:permission:view`, `system:menu:view` | Not executed on MySQL or PostgreSQL; an H2 project applies it at startup under the `dev` profile. No user is created (`sys_user.password` holds a BCrypt hash). `sys_audit_log` as created here takes the framework's rows on MySQL and H2 (`method VARCHAR(200)`); on PostgreSQL change `success` to `BOOLEAN DEFAULT TRUE` first — apply the [database setup and audit DDL guidance](../../fastddd-init/references/database-setup.md) for the target state |

Not provided at all: a permission annotation, its enforcement, and any login page or client.

## Make login work

For implementation against the scaffold's local RBAC tables, follow the [tested local login templates and smoke test](local-rbac-login.md).

Right after `init-project` every login fails: the identity skeleton throws. Five steps to a working login:

1. Follow the [database setup workflow](../../fastddd-init/references/database-setup.md). Apply corrected seeds to a fresh project database when needed. On an existing database use its migration and identity provisioning processes. A local test user needs a **BCrypt hash** in `sys_user.password` and an appropriate grant through `sys_user_role`.
2. Set `JWT_SECRET` to at least 64 UTF-8 bytes of random data (`openssl rand -hex 48`). The framework refuses to start with a shorter secret or with placeholder-like values.
3. Implement `AppIdentityService` (`SecurityIdentityService`) — the framework picks the `@Component` up automatically:
   - `SecurityUserDetails loadUserByUsername(String username)`: return the `userId`, `username`, stored **BCrypt hash** and the user's `authorities`. Return `null` for an unknown user per the SPI. The framework's `UserDetailsService` adapter converts that to `UsernameNotFoundException`; the authentication provider checks the hash.
   - `SecurityUserInfo getUserInfo(String userId)`: the profile returned by `/api/auth/userinfo`.
4. Implement `AppPermissionService` (`SecurityPermissionService`): `List<String> getPermissionsByUserId(String userId)` and `List<String> getRolesByUserId(String userId)` — e.g. `sys_user_role → sys_role_permission → sys_permission.permission_code`. The skeleton's empty lists let login work and deny every check. Keep exactly one implementation of the interface: a second class that also implements `SecurityPermissionService` — the skeleton left in place, or one class for both SPIs — stops the startup with `expected single matching bean but found 2`.
5. Decide how endpoints are protected (see "Permission design"): an annotation plus an aspect, or Spring Security expressions.

How the pieces are wired in FastDDD 1.1.4:

| Question | Answer |
|---|---|
| Where do `hasRole('ADMIN')` and `hasAuthority('…')` look? | At the access token's `authorities` claim. Both password login and refresh sign a token from the principal's `SecurityUserDetails.authorities`; `hasRole('ADMIN')` needs `ROLE_ADMIN` and `hasAuthority('…')` needs the exact string. See the [refresh behavior](local-rbac-login.md#token-refresh-on-framework-114) for when changed grants take effect. |
| What does a failed login look like? | HTTP **200** with the envelope `code: 401` — for wrong credentials, and for any credentials while the identity service is still the skeleton (the log then holds `登录失败, 策略: password: 请实现 loadUserByUsername`) |
| What does a role or permission check answer for a user without grants? | HTTP 403 and one ERROR line, `Access denied error: Access Denied`, that does not say which grant is missing — the same for a user who has grants while `AppPermissionService` is still the skeleton |
| Which endpoints are open? | `fastddd.security.http.permit-all-paths`, 14 entries: `/public/**`, `/auth/**`, `/api/auth/login`, `/api/auth/code/send`, `/api/auth/refresh`, `/actuator/health`, `/actuator/health/**`, `/actuator/info`, `/swagger-ui/**`, `/v3/api-docs/**`, `/swagger-resources/**`, `/doc.html`, `/webjars/**`, `/error`. Everything else needs a token and answers 401 without one. The two documentation pages — `/swagger-ui/index.html` and `/doc.html` — need no token as generated and load all their scripts. `/swagger-ui.html` is not in the list and answers 401. The property replaces the default list — set it only together with every entry you still need; without `/api/auth/login` login itself answers 401 |
| How is the token carried? | `POST /api/auth/login` returns `accessToken` / `refreshToken` in the JSON body; the JWT filter reads the `Authorization` header only; CSRF is disabled in the framework chain |
| What happens to the tokens on refresh and logout? | `/api/auth/refresh` reads only the `refreshToken` in the body — the `Authorization` header is not needed — and each refresh token works once: the call issues a new pair and the old one answers `code: 401` afterwards. `/api/auth/logout` revokes the access token sent and the `refreshToken` in the body. The framework keeps these revocations in memory: they end at the next restart and do not reach other instances; see [Where revocations are kept](local-rbac-login.md#where-revocations-are-kept) |

Reference: `docs/guides/SPI_REFERENCE.md` §2 (identity §2.1, verification-code login §2.2, permissions §2.4, audit §2.5, custom authentication channels §2.6) and `docs/security/INTEGRATION_GUIDE.md` in the framework repository.

## Security patterns

> **Provenance**: the patterns in this section come from projects that replaced the framework's filter chain with their own (SSO cookie sessions, HMAC service tokens). In an unmodified scaffold the framework chain applies instead: CSRF is disabled, only the `Authorization` header is read, and an unauthenticated request gets 401 from `JwtAuthenticationEntryPoint` before any Controller code runs. Treat the cookie and SSO patterns as project-level additions.

### SSO/HMAC dual-mode authentication

- SSO users: take userId from the SecurityContext; they may only operate their own resources
- HMAC clients: authenticate the service identity, then authorize its explicit scope, the requested operation and the target resource or tenant. Cross-user access requires an explicit grant for that boundary.

### Controller-layer requireUserId

Unauthenticated userId is null → 404 (should be 401). Controller-layer getCurrentUserId() → null throws 401.

> **`/userinfo` and 401**: in the stock scaffold the framework chain answers 401 itself for every protected endpoint, `/api/auth/userinfo` included. In a project with its own chain that lets requests through (`JwtAuthenticationFilter` passes a missing or invalid token on silently), `AuthController#getUserInfo` still answers `code: 401` in the envelope when the SecurityContext is empty; business-owned endpoints there need the Controller-layer null-check above. That bean wires automatically with `fastddd.security.jwt.enabled` (default on); a custom bean named `authController` overrides it.

### SSO user request-body userId ignored

Under SSO, the current user is forcibly taken from the SecurityContext. Prevents authorization bypass.

### JWT + Cookie dual channel

For a dual channel, prefer a Bearer header when present and reject it if invalid. Only try a cookie when the Authorization header is absent. Evaluate CSRF protection for state-changing requests authenticated by cookies, since browsers send those credentials automatically.

### SecurityFilterChain replacement strategy

Define a custom `SecurityFilterChain` bean and add your token filter to it — the framework's chain backs off on its own (`@ConditionalOnMissingBean(SecurityFilterChain.class)`); no YAML switch is involved. Keep `fastddd.security.jwt.enabled` on (the default): setting it to `false` also removes method security (`@EnableMethodSecurity`), the `PasswordEncoder`, the `AuthenticationManager`, the 401/403 handlers and the token beans. To drop only the framework's local login — the login/logout/refresh/userinfo endpoints, the verification-code endpoints and the password/SMS/e-mail strategies — while keeping JWT validation, method security and audit, set `fastddd.security.local-auth.enabled: false`.

### Admin defense-in-depth, four layers

1. Controller `@PreAuthorize("hasRole('ADMIN')")` — method level
2. URL pattern `requestMatchers("/api/admin/**").hasRole("ADMIN")` — backstop
3. Next.js middleware — server-side cookie check
4. AdminGuard component — client-side API 403 check

Layer 1 needs the authority `ROLE_ADMIN` in `SecurityUserDetails.authorities` (no role prefix is added for you).

### Resource ownership and service authorization

For a user request, load the resource under the authenticated user's ownership or tenant boundary. Reject a missing resource or mismatched owner using the project's response policy. A user ID in a request body never establishes ownership.

For a service request, check the allowlisted scope against the actual operation and the resource or tenant. Service authentication alone does not grant cross-user access. A submitted scope must originate from a verified credential and a server-defined permission mapping.

### HMAC scope policy

Define an explicit mapping from recognized scopes to service operations and resource boundaries. Reject missing or unknown scopes by default. A broad scope, when the project supports one, requires a deliberate grant and authorization checks at the affected endpoints. Test valid callers and unknown scopes, out-of-tenant resources, and cross-user operations without a grant.

### Rate-limiting IP source

Use the socket peer address for direct requests. Use forwarding metadata such as `X-Real-IP` only when the immediate peer is a trusted proxy that overwrites the configured header and the deployment prevents clients from bypassing that boundary. Otherwise use the socket peer address. Bound rate-limit storage, for example with a size-limited Caffeine cache.

## Permission design

Fix the code model on Day 1 — reworking codes later touches every endpoint and every role grant.

### The code model (matches the scaffold's `sys_permission`)

| Column | Content |
|---|---|
| `permission_code` | UNIQUE. Three segments `module:resource:operation`, lowercase ASCII, `snake_case` inside a segment |
| `permission_name`, `remark` | Display label and description — the label never goes into the code |
| `resource_type` | `1` = read, `2` = write |
| `path`, `method` | The endpoint the code guards |
| `parent_id`, `sort_order`, `status` | Tree order and enabled flag |

- **Read code** per resource: `<module>:<resource>:view` (`resource_type = 1`) — guards the GET endpoints of that resource.
- **Write code** per operation: `<module>:<resource>:<operation>` (`resource_type = 2`) — `operation` names the action (`create`, `update`, `delete`, `cancel`, …) and guards that one endpoint.
- **Seeds** live in `src/main/resources/init-data.sql`, generated in the dialect of `init.databaseType` (it can be run again on MySQL, PostgreSQL and H2: on MySQL the inserts end with `ON DUPLICATE KEY UPDATE`, elsewhere they are `INSERT … SELECT … WHERE NOT EXISTS`). New codes go into that file — or into the project's migration tool once it has one — in exactly one place, and are granted through `sys_role_permission`.

### Day-1 rules

1. **Every write endpoint carries a method-level permission annotation** — a class-level annotation is no substitute: it does not follow endpoints added later in subclasses, and on a base class it does not reach an empty subclass unless the pointcut matches the runtime target class (REV-013 #2, REV-015 #6).
2. **A `…:view` code guards reads only** — never a write method.
3. **Specify multi-value semantics** — use OR for alternative permissions and AND only when the operation requires every listed permission. Record deliberate AND uses in the template's `ALLOWED_AND` and verify the expected role behaviors.
4. **Creating an endpoint goes together with seeding its code and granting it to a role.**
5. When using `@RequiresPermission`, add the permission-consistency test as the first permission codes are introduced. Add request-level tests for the actual authorization mechanism.

### Minimal annotation when the project has none

```java
package com.example.shop.security;   // the project's base package

import java.lang.annotation.*;

/** Project-level permission check; enforced by the project's own aspect or authorization rule. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {
    /** Permission codes — the caller needs any of them. */
    String[] value();

    Logical logical() default Logical.OR;

    enum Logical { AND, OR }
}
```

> An annotation without enforcement protects nothing. Until the aspect (or authorization rule) exists, endpoints are protected only by the URL rules of the `SecurityFilterChain`. When writing the aspect, mind REV-013: the pointcut must match the runtime target class (`@target`) narrowed with `within(...)`, it must cover inherited read endpoints, and it must fail closed when the user has no codes.

### The permission-consistency test

Copy the [template](RequiresPermissionConsistencyTest_template.java) into `src/test/java/<base package>/security/` and declare it in `<base package>.security`. Set `SCAN_BASE_PACKAGE` to `<base package>` and `ANNOTATION_CLASS` to the fully qualified annotation. The test requires its package to equal `SCAN_BASE_PACKAGE + ".security"` so the scan cannot pass by checking only the security package. Configure each classpath pattern and SQL dialect in `SEED_SOURCES`. The default entry reads `classpath*:init-data.sql` as MySQL, the scaffold default. Select `SqlDialect.POSTGRESQL` or `SqlDialect.H2` for those scaffold variants. The PostgreSQL and H2 scripts generated since Tooling 1.0.9 seed `sys_permission` as `INSERT … SELECT * FROM (VALUES …) AS seed WHERE NOT EXISTS (…)`; the reader takes that form as it takes plain `VALUES` and refuses every other `INSERT … SELECT`. Give migration files their own entries if they use a different dialect.

The reader extracts the literal `permission_code` column from explicit-column `INSERT ... VALUES` statements, including multi-row inserts. MySQL uses default quoting and supports `#` comments, optional `INTO`, `VALUE`, modifiers, adjacent string literals and `AS` row aliases, with or without `ON DUPLICATE KEY UPDATE`. PostgreSQL uses `standard_conforming_strings=on` and supports `OVERRIDING`, `ON CONFLICT` and `RETURNING`. Regular SQL comments, descriptive fields and upsert expressions contribute no codes. Direct seed writes using `REPLACE`, a `WITH` prefix, a PostgreSQL routine body, `MERGE INTO sys_permission` (PostgreSQL 15+, H2) or MySQL `LOAD DATA` fail with source and statement context. PostgreSQL `COPY FROM` into `sys_permission`, inline `COPY FROM STDIN` into any table and psql `\copy` also fail explicitly. Use separate SQL seed files when a migration has inline data. Use a database-backed check for dynamic SQL, computed values, custom quoting modes, PostgreSQL newline-separated literal continuations or other seed mechanisms.

| Check | Level | Meaning |
|---|---|---|
| 1 | hard failure | A code referenced by an annotation is absent from the declared seeds. |
| 2 | soft WARN | A seeded code has no matching controller annotation in the scanned scope. |
| 3 | hard failure | A multi-value annotation uses AND without an entry in `ALLOWED_AND`. Only when the annotation declares `logical()`; otherwise Check 3 is skipped with a warning. |
| 4 | soft WARN | A code breaks the naming convention or a declared write code lacks its read counterpart. |

The template reads direct `@RequiresPermission` annotations and seed files without starting Spring or connecting to a database. An empty annotation scan fails the test — it cannot be told from a scan of the wrong package or annotation class. Its message says whether any Controller was found, which separates a wrong root from a wrong annotation class. A project that has no annotated endpoint yet sets `ALLOW_EMPTY_SCAN` in the template to `true`, and back to `false` with the first annotation; while it is `true`, Check 2 reports every seeded code as unreferenced. The annotation class itself has to exist by then — create the minimal one above; without it the test stops with `ANNOTATION_CLASS '…' is not on the classpath`. On a project using `@PreAuthorize` or a different permission mechanism, use integration tests for that mechanism. For permission changes, load role grants and verify allowed and denied requests on the affected endpoints, including inherited endpoints where applicable. A green static check demonstrates code-to-seed consistency within its scan scope.
