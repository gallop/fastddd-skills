# Implement local password login

Use this workflow when the user asks to implement username/password login with the FastDDD scaffold's own RBAC tables. The tested baseline is Framework 1.1.3, Tooling 1.0.7, JDK 21 and a generated RICH project on H2.

## Install the template

1. Inspect the runnable application's POM, security configuration and schema. Confirm the two security SPIs, the JDBC datasource and the five `sys_*` tables used by the [template](../assets/local-rbac/AppIdentityService.java). It expects numeric IDs, active status `1`, deletion flag `0` and BCrypt hashes in `sys_user.password`. For a different version, schema, or existing SPI implementation, adapt the integration to the project's actual contracts. Projects using an external identity provider follow their existing authentication route.
2. In a scaffold with the generated TODO only, replace `src/main/java/<base package>/security/AppIdentityService.java` with the template. Change its Java package to match the application. The same component implements `SecurityIdentityService` and `SecurityPermissionService`. Confirm each SPI resolves to exactly one project implementation. Use the starter's password encoder, login endpoints and filter chain.
3. Apply the [database setup](../../fastddd-init/references/database-setup.md) for the intended database state and configure `JWT_SECRET` from the environment. The seed creates roles and permissions. A real account must be provisioned through the project's approved process. On a fresh development database, use the generated seed's commented user and role insert examples with a generated BCrypt hash and the minimum role needed. Keep credentials and account inserts out of committed seeds. Existing environments use their own migrations and provisioning.

The template reads grants through `sys_user_role` and `sys_role_permission`, filtering out inactive or deleted users, roles, permissions and deleted associations. Permission codes use `module:resource:operation`; a role code such as `ADMIN` maps to `ROLE_ADMIN` for method authorization. A system that uses other code formats should keep permission strings separate from Spring Security's `ROLE_` namespace.

## Verify before handing off

Copy the [smoke test](../assets/local-rbac/LocalRbacSmokeTest.java) to `src/test/java/<base package>/security/` and adjust the package. It starts the application in the test profile using an isolated in-memory H2 database, a per-run signing secret and test-only users. It exercises the actual web and security stack through MockMvc. The test requires H2 on the test classpath and the corrected H2 scaffold `init-data.sql` with the seeded `ADMIN` and `system:user:view` grants. Use the existing isolated database fixture when the project's schema or migration setup differs.

Run from the application module:

```text
mvn -Dtest=LocalRbacSmokeTest test
```

Check that the run includes successful password login and userinfo, valid-token access and denial, wrong credentials, disabled/deleted accounts, deleted grants, separation of the role and permission namespaces, a refresh reflecting current grants and refusal to refresh a disabled account. Login failures on the baseline use HTTP 200 with response `code: 401` and no tokens. Report compilation and request-level results separately. For a MySQL or PostgreSQL deployment, also verify login and permissions on an isolated instance of that engine with its actual migrations and configuration.

## Token refresh on Framework 1.1.3

Refresh reloads the user through the identity SPI. The JWT signer reads the refreshed principal's `SecurityUserDetails.authorities`, so the new token reflects the user's current roles and permissions. The test verifies both `hasRole('ADMIN')` and `hasAuthority('system:user:view')` after refresh and then shows both checks fail after a membership is revoked and another token is issued.

An issued access token carries a snapshot of its authorities. Disabling an account prevents new login and refresh with this template. Immediate invalidation of existing access tokens requires a revocation or per-request account-status mechanism.
