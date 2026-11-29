# Optional capabilities, startup and troubleshooting

Read the sections relevant to the selected capability or runtime error. The examples target Tooling 1.0.7 and Framework 1.1.3.

## Security (`init.enableSecurity=true`)

For a request to implement working local username/password login, use the [local RBAC template and integration test](../../fastddd-development/references/local-rbac-login.md) from `fastddd-development`.

Complete the [database setup](database-setup.md) for the target environment and configure the three login prerequisites below.

- **`JWT_SECRET`**: `fastddd.security.jwt.secret` is `${JWT_SECRET}` with no default. It must be at least 64 UTF-8 bytes of random data (`openssl rand -hex 48`) and must not contain placeholder words such as `example`, `dummy` or `changeme` — the framework refuses to start otherwise (the FAQ decodes the messages).
- **`AppIdentityService`** is a skeleton (`loadUserByUsername` and `getUserInfo` throw `UnsupportedOperationException`). Implement both against your user store: `loadUserByUsername` returns a `SecurityUserDetails` whose `password` is the **BCrypt hash** stored in `sys_user.password` and whose `authorities` are what `hasRole(...)` / `hasAuthority(...)` check; `getUserInfo` returns the `SecurityUserInfo` (framework doc: `docs/guides/SPI_REFERENCE.md` §2.1).
- **A `SecurityPermissionService` bean** — nothing generates one, and the framework default throws `UnsupportedOperationException`. `/api/auth/login`, `/refresh` and `/userinfo` all call it, so login fails until the bean exists; `getPermissionsByUserId` / `getRolesByUserId` may return empty lists to start with.
- Until login works, every endpoint outside the public list needs a token and answers 401 — the sample `/api/orderItems` endpoints included. The public list (`fastddd.security.http.permit-all-paths`) is `/api/auth/login`, `/api/auth/refresh`, `/api/auth/code/send`, `/public/**`, `/auth/**`, `/swagger-ui/**`, `/v3/api-docs/**`, `/swagger-resources/**`, `/doc.html`, `/actuator/health`, `/actuator/info`, `/error`. The scaffold has no actuator, and a public address without a handler answers HTTP 500 `系统内部错误` — not 404. Setting the property replaces the whole default list: repeat every entry you still need, or login itself turns 401.
- A failed login comes back as HTTP **200** with `code: 401` in the body — wrong credentials and an unimplemented SPI look alike to a client that checks only the HTTP status.
- Permission checks are project code — the scaffold ships the tables and seed codes, no annotation or aspect. See the `fastddd-development` skill.
- **Own SSO**: define your own `SecurityFilterChain` bean and add your token filter; the framework's chain backs off. Keep `fastddd.security.jwt.enabled` on — `false` also removes method security (`@PreAuthorize` annotations stay in the code and stop being enforced), the `PasswordEncoder`, the `AuthenticationManager` and the 401/403 handlers. To drop only the framework's local login — the login/logout/refresh/userinfo endpoints, the verification-code endpoints and the password/SMS/e-mail strategies — while keeping JWT validation, method security and audit, set `fastddd.security.local-auth.enabled: false`.

## Events (`init.enableEvent=true`)

The default `fastddd.event.mode=local` publishes a `SpringDomainEventAdapter` in-process without a dedicated table. A plain listener may run before the transaction commits. See [Domain events](../../fastddd-development/references/domain-and-implementation.md#domain-events) for transaction-bound listeners and durable delivery.

Outbox mode (`fastddd.event.mode=outbox`) needs the `outbox_events` table. Its DDL ships in the `fast-ddd-event` jar under `sql/`. Raise Created events in `RepositoryImpl.save()` after the insert assigns the ID. The original sample `create()` raises its event with a null ID, which the Outbox table rejects.

## Other modules and startup

Cache (local), search (SQL-backed) and monitor (SQL) run without external middleware. Moving to Redis or a dedicated search engine takes the matching client dependency plus configuration.

Add shared packages when a use case actually needs shared domain services, error codes, or current-user helpers.

Run `mvn spring-boot:run`, or `mvn package` and `java -jar target/<artifactId>-<version>.jar` (matching the `Dockerfile`). Both take the datasource and `JWT_SECRET` from environment variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`).

Use the [API documentation reference](api-documentation.md) to configure Swagger UI and knife4j for the applicable security and response-wrapper settings.

For business code, hand the detected scaffold layout and enabled modules over to `fastddd-development`.

## Opt-in response switches

The generated `application.yml` does **not** contain `fastddd.jackson.enabled` or `fastddd.web.response-wrapper.enabled` — both default **off**, silently. The generated Controllers wrap returns explicitly with `ApiResponse.success(...)`, so the default setup is consistent. Opt in only when needed, and merge the keys under the **existing** `fastddd:` block of `application.yml` — a second top-level `fastddd:` key is a duplicate key, and Spring Boot refuses to load the file:

```yaml
fastddd:
  web:
    response-wrapper:
      enabled: true          # wraps Controller methods that return a bare object into the ApiResponse envelope {code, message, data, timestamp, success, failure}; ApiResponse / ResponseEntity / Result returns pass through unchanged
  jackson:
    enabled: true            # Long → String and date formats; without it 19-digit snowflake ids lose precision in browser JSON.parse
    long-to-string: true
    date-time-format: "yyyy-MM-dd'T'HH:mm:ss"
```

## FAQ

**`Could not find artifact ... fastddd-maven-plugin`** — identify the network path first.

- **Online or on an internal Maven mirror:** check `settings.xml` and resolve the pinned artifacts through the approved repository. A mirror must have the plugin, framework and transitive dependencies.
- **Offline with cached artifacts:** use `mvn -o` against a Maven repository populated on a connected machine. On that machine verify both the initialization goal and the generated project's build using only the cache. Carry build plugins, dependencies and any needed Wrapper distribution.
- **Building from source:** stage both pinned source trees and a complete dependency cache before entering a disconnected environment. A GitHub clone and a first Wrapper download require access. Use an installed Maven if the Wrapper distribution is unavailable, and use `mvn -o` for a fully staged offline build.

When connected, obtain and install the Framework first, then Tooling:

```bash
git clone -b v1.1.3 https://github.com/gallop/fastddd-framework.git
git clone -b v1.0.7 https://github.com/gallop/fastddd-tooling.git
mvn -f fastddd-framework/pom.xml -B -Drevision=1.1.3 clean install -DskipTests
mvn -f fastddd-tooling/pom.xml -B -Drevision=1.0.7 -Dfastddd-framework.version=1.1.3 clean install -DskipTests
```

On PowerShell quote each `-D` argument. Keep `-Dfastddd-framework.version=1.1.3` when building Tooling from source because its build defaults to Framework 1.0.2. Pass both project version pins to the initialization command and check the generated POM. A build from the tag can differ from the Central artifact.

**`目标 Framework 版本 1.1.3 未在兼容矩阵登记…`** — expected with plugin 1.0.7; see the [version baseline](../SKILL.md#version-baseline). Keep `init.fastdddVersion` unchanged.

**The application does not start: placeholder `JWT_SECRET` cannot be resolved** — the environment variable is not set; set it before starting (only when security is enabled).

**The application does not start with a `fastddd.security.jwt.secret …` message** — the secret is unusable; one of three messages: `… must be configured with a random secret (env JWT_SECRET); refusing to start with no JWT key` (blank), `… must contain at least 64 UTF-8 bytes for HS512` (too short), `… looks like an example/placeholder value (contains '…')` (contains a placeholder word such as `example` or `changeme`). Set a random value of at least 64 bytes: `export JWT_SECRET=$(openssl rand -hex 48)`.

**`generate-code` fails with `代码生成时发生错误: null` / `代码生成失败: NullPointerException`** — provide the JDBC driver class as described in the [schema generation workflow](database-setup.md#when-the-database-tables-already-exist).

**`generate-code` fails with `Communications link failure` / `Access denied for user`** — `codegen.url`, user or password do not reach the database.

**`generate-code` wrote classes for tables that are not in the database, or a PO has duplicated / foreign fields** — the MySQL account can see other databases. Use a database-scoped account, `nullCatalogMeansCurrent=true` in `codegen.url`, and an explicit `codegen.tables` allowlist.

**`generate-doc` is missing tables, or documents tables of other databases** — tables with a `sys` / `user_` / `all_` / `system` / `mysql` / `pg_` / `dba_` prefix are always skipped, and `-Dfastdoc.includeSystemTables` / `-Dfastdoc.tablePattern` have no effect; on MySQL the other databases come from the account's reach — `nullCatalogMeansCurrent=true` on `fastdoc.url` keeps the document to one database.

**`init-data.sql` fails with `ERROR: type "idx_user_id" does not exist` (PostgreSQL) or `Index "IDX_ROLE_ID" already exists` (H2)** — follow the [dialect fixes and recovery workflow](database-setup.md), including an inventory of objects committed before a partial failure.

**A second run of `init-data.sql` (PostgreSQL) stops with `duplicate key value violates unique constraint "sys_role_role_name_key"`** — a role row already exists and the generated PostgreSQL seed uses plain `INSERT`s. Check whether the first run committed changes, match existing rows by their business keys, and follow the [targeted recovery workflow](database-setup.md).

**`sys_audit_log` stays empty; the log shows `审计日志入库失败，fallback到日志输出`** — the table cannot take the row: `Data too long for column 'method'` means `method` is still `VARCHAR(10)`; on PostgreSQL `column "success" is of type smallint but expression is of type boolean` means `success` is still `SMALLINT`. See the audit DDL in [database setup](database-setup.md#fresh-database-setup).

**`POST /api/…` answers HTTP 500 with `Failed to store batch of 1 events to outbox` right after switching to `fastddd.event.mode=outbox`** — the event was raised before the aggregate ID existed. Follow the [event setup](#events-initenableeventtrue) above.

**The API documentation shows no endpoints** — Swagger UI: `Failed to load API definition` (`Fetch error response status is 500`), `Unable to render this definition` (`… does not specify a valid version field`) or `No operations defined in spec!`; knife4j: `Knife4j文档请求异常`. Three defects of the project as generated, each with its change: the missing `spring-security-core` dependency (security off only), `ApiDocsConfig.java`, and `fastddd.web.openapi.enabled: false`. With the response wrapper on (`fastddd.web.response-wrapper.enabled: true`) Swagger UI shows its built-in `Swagger Petstore` example instead, and `ResponseWrapperConfig.java` is the fourth change — [the API documentation reference](api-documentation.md).

**`/swagger-ui.html` (or the `/doc.html` address from the generated `README.md`) answers 401 or shows a blank page** — security is on and the address is not in the public list; the page that is public is `/swagger-ui/index.html`. In the intended development profile, add `/swagger-ui.html` and `/webjars/**` to its effective allowlist. Keep the existing entries because the property replaces the list. See the [documentation reference](api-documentation.md#security-on-the-addresses).

**An address that does not exist answers HTTP 500 `系统内部错误` instead of 404** — every request that gets past authentication and finds no handler does; check the path first.

**The run fails with `modelType 必须是 ANEMIC 或 RICH`, `databaseType 必须是 mysql, postgresql 或 h2` or `init.language 不支持的语言: '…'（可选值: zh、en）`** — a parameter value outside the allowed set; the message lists the allowed values.

**Startup fails with `expected single matching bean but found 2` for a Repository** — MyBatis registered a proxy for the Repository interface because `@MapperScan` lost its `annotationClass = Mapper.class` filter or was widened over the domain package. Restore the generated form; add `@Primary` to the `RepositoryImpl` only as a last resort.

**Re-running the goal fails with `目标目录已存在`** — the goal never merges into an existing project. Use the existing project for follow-up work, or choose a separate target.
