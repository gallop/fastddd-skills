# Implement local password login

Use this workflow when the user asks to implement username/password login with the FastDDD scaffold's own RBAC tables. The tested baseline is Framework 1.1.4, Tooling 1.0.9, JDK 21 and a generated RICH project; the smoke test was run on H2, MySQL 8.0 and PostgreSQL 17.

For a module-only request, verify the Security starter, JWT configuration and the two generated security SPIs, then report the [remaining login prerequisites](../../fastddd-init/references/post-generation.md#security-initenablesecuritytrue). For working login, complete the implementation and test below.

## Install the templates

1. Inspect the runnable application's POM, security configuration and schema. Confirm the two security SPIs, the JDBC datasource and the five `sys_*` tables used by the [identity template](../assets/local-rbac/AppIdentityService.java) and the [permission template](../assets/local-rbac/AppPermissionService.java). They expect numeric IDs, active status `1`, deletion flag `0` and BCrypt hashes in `sys_user.password`. For a different version, schema, or existing SPI implementation, adapt the integration to the project's actual contracts. Projects using an external identity provider follow their existing authentication route.
2. In a scaffold with the generated skeletons, replace both files in `src/main/java/<base package>/security/` with the two templates: `AppIdentityService.java` and `AppPermissionService.java`. Change their Java package to match the application. Each class implements one SPI; the identity service asks the permission service for the grants, so both read the same rows. Leave no third class behind: the generated skeleton left in place, or one class written for both SPIs, gives two beans of `SecurityPermissionService` and the application does not start. Use the starter's password encoder, login endpoints and filter chain.
3. Apply the [database setup](../../fastddd-init/references/database-setup.md) for the intended database state and configure `JWT_SECRET` from the environment. The scaffold's `application.yml` reads that variable, and the framework refuses to start without at least 64 bytes of random data in it (see the [security reference](security-and-permissions.md)). The seed creates roles and permissions. A real account must be provisioned through the project's approved process. On a fresh development database, use the generated seed's commented user and role insert examples with a generated BCrypt hash and the minimum role needed. Keep credentials and account inserts out of committed seeds. Existing environments use their own migrations and provisioning.

   The script of Tooling 1.0.9 needs no correction before the smoke test or a login: it runs as generated on H2, MySQL and PostgreSQL (run: the test below passed 7 of 7 on all three). On PostgreSQL one column is still to change for audit logging — `sys_audit_log.success` to `BOOLEAN DEFAULT TRUE`, as the database setup linked above says; login and the test pass without it, but every audit row is refused.

   For the H2 scaffold the development database is empty at every start. Keep the account and grant statements in a file outside `src/main/resources`, for example `local-dev-user.sql` next to the `pom.xml` of the runnable application module, and list that file in `.gitignore`. With this key merged into the `spring` block of that module's `application-dev.yml`, the dev profile applies the generated scripts and then that file on each startup:

   ```yaml
   sql:
     init:
       data-locations: optional:file:./local-dev-user.sql
   ```

   The generated `application.yml` already lists `schema.sql` and `init-data.sql` under `spring.sql.init.schema-locations`; leave that key alone — writing it here replaces the generated list, and without `schema.sql` the business tables are missing and the business endpoints answer 500. Leave `spring.sql.init.mode` at Spring Boot's default `embedded` too: it runs the scripts for the in-memory database and for nothing else. Run: a packaged H2 scaffold with this key and the account file started, logged in, listed and created records, and wrote no audit fallback line.

   `optional:` lets the application start when the file is absent, and the path is resolved against the working directory of the application. Start the application from the module directory (`mvn spring-boot:run` or `java -jar target/<artifact>-<version>.jar` there) so that the path matches. A mismatch is not reported: the application starts without the account and login answers `code: 401`.

   The `sys_user` row alone is enough to log in and call `/api/auth/userinfo`. Add the `sys_user_role` statement for the endpoints under development; `ADMIN` carries the system permission grants of the seed. Generate the hash with `new BCryptPasswordEncoder().encode(<password>)`, for example from a throwaway test that prints it, and delete that test.

Both templates read grants through `sys_user_role` and `sys_role_permission`, filtering out inactive or deleted users, roles, permissions and deleted associations. Permission codes use `module:resource:operation`; a role code such as `ADMIN` maps to `ROLE_ADMIN` for method authorization. A system that uses other code formats should keep permission strings separate from Spring Security's `ROLE_` namespace.

A successful login does not prove that both templates are in place. While `AppPermissionService` is still the generated skeleton, login succeeds and `/api/auth/userinfo` answers with empty `roles` and `permissions`; every role or permission check then answers 403, and the log line `Access denied error: Access Denied` reads like a missing grant. Run the smoke test below, which fails on exactly this state.

## What the endpoints answer

Read over HTTP from a running scaffold with both templates:

| Request | HTTP status | `code` | `message` | `data` |
|---|---|---|---|---|
| `POST /api/auth/login`, correct credentials | 200 | 200 | `登录成功` | `accessToken`, `refreshToken`, `tokenType`, `expiresIn`, `user`, `permissions` |
| `GET /api/auth/userinfo`, access token in the `Authorization` header | 200 | 200 | `操作成功` | `user` (`id` as a string), `permissions`, `roles` — `ADMIN` for the seed's administrator |
| `POST /api/auth/refresh`, `refreshToken` from a login or an earlier refresh in the body | 200 | 200 | `Token刷新成功` | a new `accessToken`, `refreshToken`, `tokenType`, `expiresIn` |
| `POST /api/auth/logout`, access token in the header and `refreshToken` in the body or none | 200 | 200 | `登出成功` | `null` |
| `POST /api/auth/login`, wrong credentials or the identity service still the skeleton | 200 | 401 | `认证失败` | `null` |
| `POST /api/auth/refresh`, a `refreshToken` used before or revoked by `/api/auth/logout` | 200 | 401 | `刷新Token无效或已过期` | `null` |
| `POST /api/auth/refresh`, empty or missing `refreshToken` | 400 | 400 | `参数校验失败: 刷新令牌不能为空` | `null` |
| Business endpoint without a token | 401 | 401 | `未认证，请先登录` | `null` |

The body is the framework's envelope, the response wrapper off. The language of `message` follows the rules under [What a response looks like](framework-api.md#what-a-response-looks-like).

`/api/auth/refresh` reads `refreshToken` from the body only: the `Authorization` header is neither needed nor checked. Each refresh token is accepted once. A successful refresh issues a new pair, and the token just used answers `code: 401` from then on, so the client stores the new refresh token after every call. Refreshing does not invalidate access tokens issued before: the first one still opened `/api/auth/userinfo` after its refresh token had been used. `/api/auth/logout` revokes the access token in the header and, when the body carries one, that refresh token; both are refused from then on — for as long as described under *Where revocations are kept* below.

## Verify before handing off

Copy the [smoke test](../assets/local-rbac/LocalRbacSmokeTest.java) to `src/test/java/<base package>/security/` and adjust the package. It starts the application in the test profile using an isolated in-memory H2 database, a per-run signing secret and test-only users. It exercises the actual web and security stack through MockMvc. This default needs H2 on the test classpath and the H2 scaffold's `init-data.sql` as generated, with the seeded `ADMIN` and `system:user:view` grants. The POM of an H2 scaffold already places H2 on the test classpath, and the run needs neither a test profile file nor `JWT_SECRET`: the test supplies its own datasource and a per-run secret. A MySQL or PostgreSQL scaffold carries no H2 dependency; use the engine mode below for it.

Run the focused test from the application module. The Maven `test` phase also compiles the application.

```text
mvn -Dtest=LocalRbacSmokeTest -DfailIfNoTests=true test
```

Check Maven's exit code and the current Surefire result for `LocalRbacSmokeTest` (7 tests, 0 failures, 0 errors and 0 skipped). The test covers login, userinfo, access and denial, wrong credentials, disabled/deleted accounts, deleted grants, role and permission separation, and refresh against current account state. Login failures on the baseline use HTTP 200 with response `code: 401` and no tokens. Report the build result and MockMvc result. Run a separate server and HTTP check when the request also calls for validating live startup or the deployed server. For a MySQL or PostgreSQL deployment, also run the test on an isolated database of that engine, as described next. That run applies the project's `init-data.sql`; when the project's schema comes from its own migrations instead, adapt the test as the end of that section says.

## Run it on the deployment engine

The same test uses another database when `RBAC_JDBC_URL` holds a JDBC URL in the environment of the Maven run. It reads the other three variables with it and then initializes that database from the project's own `init-data.sql`. This mode needs neither H2 nor an H2 script. A set but empty `RBAC_JDBC_URL` fails the run instead of falling back to H2.

The fixture creates the application's test datasource directly from these variables. It checks that the target is empty and applies `init-data.sql` on the same JDBC connection. The application and the probe rows then use that pool. Use a disposable database and credentials that can inspect and initialize it. The preflight checks the selected schema on H2 and MySQL and checks all user schemas on PostgreSQL. When it finds a table or view, startup stops before applying the seed and names the objects it found in the root cause of `Failed to load ApplicationContext`.

| Variable | Content |
|---|---|
| `RBAC_JDBC_URL` | JDBC URL starting with `jdbc:h2:`, `jdbc:mysql:` or `jdbc:postgresql:`. Specify the database name for MySQL. |
| `RBAC_JDBC_DRIVER` | for example `com.mysql.cj.jdbc.Driver` or `org.postgresql.Driver` |
| `RBAC_DB_USER`, `RBAC_DB_PASSWORD` | an account for that database; keep the password in the environment |

The scaffold must have been generated for that database type; its `init-data.sql` is applied as generated. Give the test an empty database for every run and drop it afterwards: a second run on the same database is refused as not empty, before anything is written. The command does not change, for example in a POSIX shell:

```sh
RBAC_JDBC_URL='jdbc:mysql://127.0.0.1:3306/rbac_test' RBAC_JDBC_DRIVER=com.mysql.cj.jdbc.Driver \
RBAC_DB_USER=rbac_test mvn -Dtest=LocalRbacSmokeTest test
```

The example does not put `RBAC_DB_PASSWORD` on the command line: export it in the shell first, for example with `read -rs RBAC_DB_PASSWORD && export RBAC_DB_PASSWORD` in bash, so that it stays out of the shell history. Run the command from the application module.

The test disables Spring Boot's SQL script initializer, Flyway and Liquibase because `FixtureDatabase` owns initialization. If the project uses migrations or custom datasources, adapt the fixture to the project's isolated test setup and run its initialization against the same verified database used by the application.

## Token refresh on Framework 1.1.4

Refresh reloads the user through the identity SPI. The JWT signer reads the refreshed principal's `SecurityUserDetails.authorities`, so the new token reflects the user's current roles and permissions. The test verifies both `hasRole('ADMIN')` and `hasAuthority('system:user:view')` after refresh and then shows both checks fail after a membership is revoked and another token is issued.

An issued access token carries a snapshot of its authorities. Disabling an account prevents new login and refresh with this template. Immediate invalidation of existing access tokens requires a revocation or per-request account-status mechanism.

## Where revocations are kept

Logout and every used refresh token are recorded in the framework's `InMemoryJwtTokenRevocationStore`, so the record lasts until the process restarts and exists only on the instance that wrote it. Started again with the same signing secret, the application accepted a logged-out access token and an already used refresh token a second time.

An application that runs several instances, or whose logouts have to outlive a restart, supplies its own bean of the framework's `JwtTokenRevocationStore` interface: `isRevoked(String tokenId)` and `revoke(String tokenId, Instant expiresAt)`, which returns `true` for the first caller only. The framework's store steps back for that bean. With a file-backed store in the application, the logged-out access token and the used refresh tokens stayed refused after a restart, while a token that had never been revoked still worked.
