# Implement local password login

Use this workflow when the user asks to implement username/password login with the FastDDD scaffold's own RBAC tables. The tested baseline is Framework 1.1.3, Tooling 1.0.7, JDK 21 and a generated RICH project; the smoke test was run on H2, MySQL 8.0 and PostgreSQL 17.

For a module-only request, verify the Security starter, JWT configuration and generated identity SPI, then report the [remaining login prerequisites](../../fastddd-init/references/post-generation.md#security-initenablesecuritytrue). For working login, complete the implementation and test below.

## Install the template

1. Inspect the runnable application's POM, security configuration and schema. Confirm the two security SPIs, the JDBC datasource and the five `sys_*` tables used by the [template](../assets/local-rbac/AppIdentityService.java). It expects numeric IDs, active status `1`, deletion flag `0` and BCrypt hashes in `sys_user.password`. For a different version, schema, or existing SPI implementation, adapt the integration to the project's actual contracts. Projects using an external identity provider follow their existing authentication route.
2. In a scaffold with the generated TODO only, replace `src/main/java/<base package>/security/AppIdentityService.java` with the template. Change its Java package to match the application. The same component implements `SecurityIdentityService` and `SecurityPermissionService`. Confirm each SPI resolves to exactly one project implementation. Use the starter's password encoder, login endpoints and filter chain.
3. Apply the [database setup](../../fastddd-init/references/database-setup.md) for the intended database state and configure `JWT_SECRET` from the environment. The scaffold's `application.yml` reads that variable, and the framework refuses to start without at least 64 bytes of random data in it (see the [security reference](security-and-permissions.md)). The seed creates roles and permissions. A real account must be provisioned through the project's approved process. On a fresh development database, use the generated seed's commented user and role insert examples with a generated BCrypt hash and the minimum role needed. Keep credentials and account inserts out of committed seeds. Existing environments use their own migrations and provisioning.

   For the H2 scaffold the development database is empty at every start. Keep those statements in a file outside `src/main/resources`, for example `local-dev-user.sql` next to the `pom.xml` of the runnable application module, and list that file in `.gitignore`. With these keys merged into the `spring` block of that module's `application-dev.yml`, the dev profile applies the corrected `init-data.sql` and then that file on each startup:

   ```yaml
   datasource:
     url: jdbc:h2:mem:testdb;MODE=MySQL
   sql:
     init:
       mode: always
       schema-locations: classpath:init-data.sql
       data-locations: optional:file:./local-dev-user.sql
   ```

   `optional:` lets the application start when the file is absent, and the path is resolved against the working directory of the application. Start the application from the module directory (`mvn spring-boot:run` or `java -jar target/<artifact>-<version>.jar` there) so that the path matches. A mismatch is not reported: the application starts without the account and login answers `code: 401`.

   The `sys_user` row alone is enough to log in and call `/api/auth/userinfo`. Add the `sys_user_role` statement for the endpoints under development; `ADMIN` carries the system permission grants of the seed. Generate the hash with `new BCryptPasswordEncoder().encode(<password>)`, for example from a throwaway test that prints it, and delete that test.

The template reads grants through `sys_user_role` and `sys_role_permission`, filtering out inactive or deleted users, roles, permissions and deleted associations. Permission codes use `module:resource:operation`; a role code such as `ADMIN` maps to `ROLE_ADMIN` for method authorization. A system that uses other code formats should keep permission strings separate from Spring Security's `ROLE_` namespace.

## Verify before handing off

Copy the [smoke test](../assets/local-rbac/LocalRbacSmokeTest.java) to `src/test/java/<base package>/security/` and adjust the package. It starts the application in the test profile using an isolated in-memory H2 database, a per-run signing secret and test-only users. It exercises the actual web and security stack through MockMvc. This default needs H2 on the test classpath and the corrected H2 scaffold `init-data.sql` with the seeded `ADMIN` and `system:user:view` grants.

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

The scaffold must have been generated for that database type, with the dialect corrections of the database setup applied. Give the test an empty database for every run and drop it afterwards: a second run on the same database is refused as not empty, before anything is written. The command does not change, for example in a POSIX shell:

```sh
RBAC_JDBC_URL='jdbc:mysql://127.0.0.1:3306/rbac_test' RBAC_JDBC_DRIVER=com.mysql.cj.jdbc.Driver \
RBAC_DB_USER=rbac_test mvn -Dtest=LocalRbacSmokeTest test
```

The example does not put `RBAC_DB_PASSWORD` on the command line: export it in the shell first, for example with `read -rs RBAC_DB_PASSWORD && export RBAC_DB_PASSWORD` in bash, so that it stays out of the shell history. Run the command from the application module.

The test disables Spring Boot's SQL script initializer, Flyway and Liquibase because `FixtureDatabase` owns initialization. If the project uses migrations or custom datasources, adapt the fixture to the project's isolated test setup and run its initialization against the same verified database used by the application.

## Token refresh on Framework 1.1.3

Refresh reloads the user through the identity SPI. The JWT signer reads the refreshed principal's `SecurityUserDetails.authorities`, so the new token reflects the user's current roles and permissions. The test verifies both `hasRole('ADMIN')` and `hasAuthority('system:user:view')` after refresh and then shows both checks fail after a membership is revoked and another token is issued.

An issued access token carries a snapshot of its authorities. Disabling an account prevents new login and refresh with this template. Immediate invalidation of existing access tokens requires a revocation or per-request account-status mechanism.
