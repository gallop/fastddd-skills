# Security and permissions

What an `init-project` scaffold with `init.enableSecurity=true` provides, what you must implement before login works, how to design permission codes against the scaffold's tables, and the permission-consistency test. Part of the `fastddd-development` skill.

> **Project-level names**: `@RequiresPermission`, `AdminGuard` and `isHmacAuth()` come from real FastDDD projects — FastDDD ships none of them. Pieces marked **framework** are framework classes.

## What the scaffold provides

| Piece | Where | State right after `init-project` |
|---|---|---|
| JWT authentication (**framework**) | `fast-ddd-security-starter`; `fastddd.security.jwt.*` in `application.yml` | Works once `JWT_SECRET` is set — at least 64 UTF-8 bytes of random data, no placeholder words (`secret: ${JWT_SECRET}`, no default; tokens last 24h) |
| Login endpoints (**framework**) | `AuthController`: `POST /api/auth/login`, `/logout`, `/refresh`; `GET /api/auth/userinfo` | Registered automatically; a bean named `authController` replaces it |
| Identity bridge (**framework** SPI `SecurityIdentityService`) | `security/AppIdentityService.java` | **Skeleton** — `loadUserByUsername` and `getUserInfo` throw `UnsupportedOperationException` |
| Permissions and roles of a user (**framework** SPI `SecurityPermissionService`) | nothing generated | The framework default throws `UnsupportedOperationException` — and `/api/auth/login`, `/refresh` and `/userinfo` all call it, so **login fails until a bean exists** |
| Tables and seeds | `init-data.sql`: `sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_audit_log`, `sys_menu`; role `ADMIN`; codes `system:user:view/create/update/delete`, `system:role:view/assign`, `system:permission:view`, `system:menu:view` | Not executed automatically; no user is created (`sys_user.password` holds a BCrypt hash). `sys_audit_log` as created here takes no audit rows — `method VARCHAR(10)`, and PostgreSQL also `success SMALLINT`; widen both before running the script (the `fastddd-init` skill has the statements) |

Not provided at all: a permission annotation, its enforcement, and any login page or client.

## Make login work

Right after `init-project` every login fails: the identity skeleton throws, and no `SecurityPermissionService` bean exists. Five steps to a working login:

1. Run `init-data.sql` against the database; insert a user into `sys_user` with a **BCrypt hash** in `password` and link it to a role through `sys_user_role`.
2. Set `JWT_SECRET` to at least 64 UTF-8 bytes of random data (`openssl rand -hex 48`). The framework refuses to start with a shorter secret or with placeholder-like values.
3. Implement `AppIdentityService` (`SecurityIdentityService`) — the framework picks the `@Component` up automatically:
   - `SecurityUserDetails loadUserByUsername(String username)`: `userId`, `username`, the stored **BCrypt hash** as `password` (the framework compares with `BCryptPasswordEncoder`) and the user's `authorities`; throw `UsernameNotFoundException` for an unknown user.
   - `SecurityUserInfo getUserInfo(String userId)`: the profile returned by `/api/auth/userinfo`.
4. Register a `SecurityPermissionService` bean: `List<String> getPermissionsByUserId(String userId)` and `List<String> getRolesByUserId(String userId)` — e.g. `sys_user_role → sys_role_permission → sys_permission.permission_code`. Empty lists are enough to make login work.
5. Decide how endpoints are protected (see "Permission design"): an annotation plus an aspect, or Spring Security expressions.

How the pieces are wired in FastDDD 1.1.3:

| Question | Answer |
|---|---|
| Where do `hasRole('ADMIN')` and `hasAuthority('…')` look? | Only at `SecurityUserDetails.authorities` returned by `loadUserByUsername` — they travel in the token's `authorities` claim. No `GrantedAuthorityDefaults` is registered, so `hasRole('ADMIN')` needs the authority `ROLE_ADMIN` and `hasAuthority('…')` the exact string. Codes from `SecurityPermissionService` are **not** authorities: they only fill `permissions` in the login response |
| What does a failed login look like? | HTTP **200** with the envelope `code: 401` — for wrong credentials, and also for correct ones while step 4 is missing |
| Which endpoints are open? | `fastddd.security.http.permit-all-paths`: `/api/auth/login`, `/api/auth/refresh`, `/api/auth/code/send`, `/public/**`, `/auth/**`, `/swagger-ui/**`, `/v3/api-docs/**`, `/swagger-resources/**`, `/doc.html`, `/actuator/health`, `/actuator/info`, `/error`. Everything else needs a token and answers 401 without one. `/swagger-ui.html` and `/webjars/**` are not in it: `/swagger-ui/index.html` is the documentation page that needs no token (the pages show endpoints only after the changes in the `fastddd-init` skill's `references/api-documentation.md`), and knife4j's `/doc.html` cannot load its assets without a token. The property replaces the default list — set it only together with every entry you still need |
| How is the token carried? | `POST /api/auth/login` returns `accessToken` / `refreshToken` in the JSON body; the JWT filter reads the `Authorization` header only; CSRF is disabled in the framework chain |

Reference: `docs/guides/SPI_REFERENCE.md` §2 (identity §2.1, verification-code login §2.2, permissions §2.4, audit §2.5, custom authentication channels §2.6) and `docs/security/INTEGRATION_GUIDE.md` in the framework repository.

## Security patterns

> **Provenance**: the patterns in this section come from projects that replaced the framework's filter chain with their own (SSO cookie sessions, HMAC service tokens). In an unmodified scaffold the framework chain applies instead: CSRF is disabled, only the `Authorization` header is read, and an unauthenticated request gets 401 from `JwtAuthenticationEntryPoint` before any Controller code runs. Treat the cookie and SSO patterns as project-level additions.

### SSO/HMAC dual-mode authentication

- SSO users: take userId from the SecurityContext; they may only operate their own resources
- HMAC users: check ROLE_SERVICE/ROLE_ADMIN; cross-user operations allowed

### Controller-layer requireUserId

Unauthenticated userId is null → 404 (should be 401). Controller-layer getCurrentUserId() → null throws 401.

> **`/userinfo` and 401**: in the stock scaffold the framework chain answers 401 itself for every protected endpoint, `/api/auth/userinfo` included. In a project with its own chain that lets requests through (`JwtAuthenticationFilter` passes a missing or invalid token on silently), `AuthController#getUserInfo` still answers `code: 401` in the envelope when the SecurityContext is empty; business-owned endpoints there need the Controller-layer null-check above. That bean wires automatically with `fastddd.security.jwt.enabled` (default on); a custom bean named `authController` overrides it.

### SSO user request-body userId ignored

Under SSO, the current user is forcibly taken from the SecurityContext. Prevents authorization bypass.

### JWT + Cookie dual channel

Custom filter by priority: Bearer header first → then Cookie → pass through if neither.

### SecurityFilterChain replacement strategy

Define a custom `SecurityFilterChain` bean and add your token filter to it — the framework's chain backs off on its own (`@ConditionalOnMissingBean(SecurityFilterChain.class)`); no YAML switch is involved. Keep `fastddd.security.jwt.enabled` on (the default): setting it to `false` also removes method security (`@EnableMethodSecurity`), the `PasswordEncoder`, the `AuthenticationManager`, the 401/403 handlers and the token beans. To drop only the framework's local login — the login/logout/refresh/userinfo endpoints, the verification-code endpoints and the password/SMS/e-mail strategies — while keeping JWT validation, method security and audit, set `fastddd.security.local-auth.enabled: false`.

### Admin defense-in-depth, four layers

1. Controller `@PreAuthorize("hasRole('ADMIN')")` — method level
2. URL pattern `requestMatchers("/api/admin/**").hasRole("ADMIN")` — backstop
3. Next.js middleware — server-side cookie check
4. AdminGuard component — client-side API 403 check

Layer 1 needs the authority `ROLE_ADMIN` in `SecurityUserDetails.authorities` (no role prefix is added for you).

### User Controller ownership validation

```java
private void requireOwnership(String resourceId) {
    if (isHmacAuth()) return;
    Resource r = queryService.findById(id).orElseThrow(() -> new BusinessException("Not found"));
    if (!userId.equals(r.getUserId())) throw new BusinessException("Forbidden");
}
```
Use `orElseThrow()`, not `ifPresent()`.

### HMAC scope tiered authorization

| scope | Roles |
|-------|------|
| admin / * | ROLE_ADMIN + ROLE_SERVICE |
| service | ROLE_SERVICE |
| anything else | ROLE_SERVICE (fail-safe + WARN) |

### Rate-limiting IP source

Trust only `X-Real-IP`; never read `X-Forwarded-For` (forgeable). Rate-limit storage uses a bounded Caffeine cache, not ConcurrentHashMap.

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
- **Seeds** live in `src/main/resources/init-data.sql`, generated in the dialect of `init.databaseType` (on MySQL the inserts end with `ON DUPLICATE KEY UPDATE` and can be re-run). New codes go into that file — or into the project's migration tool once it has one — in exactly one place, and are granted through `sys_role_permission`.

### Day-1 rules

1. **Every write endpoint carries a method-level permission annotation** — a class-level annotation is no substitute: it does not follow endpoints added later in subclasses, and on a base class it does not reach an empty subclass unless the pointcut matches the runtime target class (REV-013 #2, REV-015 #6).
2. **A `…:view` code guards reads only** — never a write method.
3. **Multi-value annotations must mean OR** — when the project's annotation defaults to AND, state `logical = RequiresPermission.Logical.OR` explicitly; AND requires holding every code and locks roles out.
4. **Creating an endpoint goes together with seeding its code and granting it to a role.**
5. **Add the permission-consistency test at kickoff** — a missing seed then fails `mvn test` instead of production.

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

`references/RequiresPermissionConsistencyTest_template.java` — copy it into `src/test/java/<base package>/security/` and set `SCAN_BASE_PACKAGE` to the project's base package (the test fails fast while the placeholder is still in place). `ANNOTATION_CLASS` defaults to `<base package>.security.RequiresPermission` — the minimal annotation above, kept in the `security` package; point it elsewhere if the project's annotation lives elsewhere. Seeds are read from `classpath*:init-data.sql`; SQL comments are ignored, so a commented-out `INSERT` does not count as seeded. Pure reflection and text scanning: no Spring context, no database, runs with `mvn test`. With no annotated endpoint yet it prints a WARN instead of checking nothing silently.

| Check | Level | Meaning |
|---|---|---|
| 1 | hard failure | a code referenced by an annotation has no row in `sys_permission` |
| 2 | soft WARN | seeded codes that no annotation references (orphans) |
| 3 | hard failure | a multi-value annotation whose `logical` is not OR (unless whitelisted in `ALLOWED_AND`) |
| 4 | soft WARN | a code outside `module:resource:operation`, or a write code without its seeded `…:view` sibling |

Role grants (`sys_role_permission`) are not covered — smoke-test them on a dev database with a role that holds only the new code.
