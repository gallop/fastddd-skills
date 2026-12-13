# Optional capabilities, startup and troubleshooting

Read the sections relevant to the selected capability or runtime error. The examples target Tooling 1.0.8 and Framework 1.1.4.

## Security (`init.enableSecurity=true`)

For a request to implement working local username/password login, use the [local RBAC templates and integration test](../../fastddd-development/references/local-rbac-login.md) from `fastddd-development`.

Complete the [database setup](database-setup.md) for the target environment and configure the three login prerequisites below.

- **`JWT_SECRET`**: `fastddd.security.jwt.secret` is `${JWT_SECRET}` with no default. It must be at least 64 UTF-8 bytes of random data (`openssl rand -hex 48`) and must not contain placeholder words such as `example`, `dummy` or `changeme` — the framework refuses to start otherwise (the FAQ decodes the messages).
- **`AppIdentityService`** is a skeleton (`loadUserByUsername` and `getUserInfo` throw `UnsupportedOperationException`). Implement both against your user store: `loadUserByUsername` returns a `SecurityUserDetails` whose `password` is the **BCrypt hash** stored in `sys_user.password` and whose `authorities` are what `hasRole(...)` / `hasAuthority(...)` check; `getUserInfo` returns the `SecurityUserInfo` (framework doc: `docs/guides/SPI_REFERENCE.md` §2.1).
- **`AppPermissionService`** is the second skeleton: `getPermissionsByUserId` and `getRolesByUserId` return empty lists. `/api/auth/login`, `/refresh` and `/userinfo` all call it. The empty lists let login succeed and deny every `hasRole(...)` / `hasAuthority(...)` check with HTTP 403; the log line `Access denied error: Access Denied` then reads like a missing grant. A failed login points at `AppIdentityService`; a user who logs in and still gets 403 everywhere points at this class.
- Until login works, every endpoint outside the public list needs a token and answers 401 — the sample `/api/orderItems` endpoints included. The public list (`fastddd.security.http.permit-all-paths`) has 14 entries: `/public/**`, `/auth/**`, `/api/auth/login`, `/api/auth/code/send`, `/api/auth/refresh`, `/actuator/health`, `/actuator/health/**`, `/actuator/info`, `/swagger-ui/**`, `/v3/api-docs/**`, `/swagger-resources/**`, `/doc.html`, `/webjars/**`, `/error`. The scaffold has no actuator, and a public address without a handler answers HTTP 500 `系统内部错误` — not 404. Setting the property replaces the whole default list: repeat every entry you still need, or login itself turns 401.
- A failed login comes back as HTTP **200** with `code: 401` in the body — wrong credentials and the identity service left as the skeleton look alike to a client that checks only the HTTP status.
- Permission checks are project code — the scaffold ships the tables and seed codes, no annotation or aspect. See the `fastddd-development` skill.
- **Own SSO**: define your own `SecurityFilterChain` bean and add your token filter; the framework's chain backs off. Keep `fastddd.security.jwt.enabled` on — `false` also removes method security (`@PreAuthorize` annotations stay in the code and stop being enforced), the `PasswordEncoder`, the `AuthenticationManager` and the 401/403 handlers. To drop only the framework's local login — the login/logout/refresh/userinfo endpoints, the verification-code endpoints and the password/SMS/e-mail strategies — while keeping JWT validation, method security and audit, set `fastddd.security.local-auth.enabled: false`.

## Events (`init.enableEvent=true`)

The default `fastddd.event.mode=local` publishes a `SpringDomainEventAdapter` in-process without a dedicated table. A plain listener may run before the transaction commits. See [Domain events](../../fastddd-development/references/domain-and-implementation.md#domain-events) for transaction-bound listeners and durable delivery.

Outbox mode (`fastddd.event.mode=outbox`) needs the `outbox_events` table. Its DDL ships in the `fast-ddd-event` jar under `sql/`. Raise Created events in `RepositoryImpl.save()` after the insert assigns the ID. The original sample `create()` raises its event with a null ID, which the Outbox table rejects on MySQL and PostgreSQL (the create request then fails); on H2 the event is dropped without a row.

## Other modules and startup

Cache (local), search (SQL-backed) and monitor (SQL) run without external middleware. Moving to Redis or a dedicated search engine takes the matching client dependency plus configuration.

Add shared packages when a use case actually needs shared domain services, error codes, or current-user helpers.

Run `mvn spring-boot:run`, or `mvn package` and `java -jar target/<artifactId>-<version>.jar` (matching the `Dockerfile`). Both take the datasource and `JWT_SECRET` from environment variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`).

Both API documentation pages work as generated. Use the [API documentation reference](api-documentation.md) for their addresses and groups, to switch them off, and when a documentation switch stops the startup.

For business code, hand the detected scaffold layout and enabled modules over to `fastddd-development`.

## Versions the generated POM pins

The POM generated by Tooling 1.0.8 has `spring-boot-starter-parent` 3.5.16 and imports no BOM. It sets two properties over versions Boot manages, `tomcat.version` 10.1.59 and `commons-lang3.version` 3.18.0, and no others. Its comment says Netty, Jackson and Log4j2 come in through the imported `fastddd-bom`; the file imports none, so the project resolves Boot's versions — Jackson 2.21.4 and Log4j2 2.24.3 with Framework 1.1.4 (run: `mvn dependency:list` on a generated project). The Framework's BOM at 1.1.4 manages 2.21.5 and 2.25.5 for both instead, because it calls Boot's versions vulnerable.

To raise them in a project generated with Tooling 1.0.8, add two properties next to the existing pins. Boot reads these names; `log4j-bom.version`, the name the Framework's BOM uses, has no effect under the Boot parent:

```xml
<jackson-bom.version>2.21.5</jackson-bom.version>
<log4j2.version>2.25.5</log4j2.version>
```

With both, a RICH project generated with all five modules resolved Jackson 2.21.5 and Log4j2 2.25.5, compiled, and started against PostgreSQL 17.5: `/doc.html`, `/v3/api-docs` and `/actuator/health` answered and protected addresses answered 401 (run on Framework 1.1.4 / Tooling 1.0.8). No Netty artifact is on the class path of a generated project, so nothing there needs raising. Offer the two properties when a generated project is prepared for a release or asked about dependency vulnerabilities.

Importing `fastddd-bom` 1.1.4 in a `dependencyManagement` block resolves the same two versions and changes no other artifact of that project (run: `mvn dependency:list`, 155 artifacts before and after). It is the route the POM's comment assumes and the Framework's `docs/UPGRADE_GUIDE.md` describes. It covers only part of the gap: Boot manages Tomcat and Commons Lang as its own entries, which an import under the Boot parent does not reach, so without their two pins the project stayed at Boot's 10.1.55 and 3.17.0 (run). Once the BOM is imported, the properties no longer decide: with `log4j2.version` set to 2.24.3 beside the import, Log4j2 still resolved 2.25.5 (run).

## Opt-in response switches

The generated `application.yml` does **not** contain `fastddd.jackson.enabled` or `fastddd.web.response-wrapper.enabled` — both default **off**, silently. The generated Controllers wrap returns explicitly with `ApiResponse.success(...)`, so the default setup is consistent. Opt in only when needed. Put the keys under the `fastddd:` block of `application.yml`; that block exists only when security, cache, monitor or search was selected — otherwise add one `fastddd:` key. Never write a second top-level `fastddd:` key: the application then does not start with `found duplicate key fastddd`.

```yaml
fastddd:
  web:
    response-wrapper:
      enabled: true          # wraps Controller methods that return a bare object, collection, Map, number or String into the ApiResponse envelope {code, message, data, timestamp, success, failure}
  jackson:
    enabled: true            # Long → String, including the envelope's own timestamp; LocalDateTime as "yyyy-MM-dd HH:mm:ss" by default
    long-to-string: true
    date-time-format: "yyyy-MM-dd'T'HH:mm:ss"   # keeps the ISO form; quote the T, an unquoted T stops startup with "Unknown pattern letter: T"
```

Not wrapped, whatever the switches: `ApiResponse` / `ResponseEntity` / `Result` returns, `byte[]`, `void`, and the API documentation endpoints. A `String` answer to `Accept: text/plain` stays plain text. Without the Jackson module 19-digit snowflake ids lose precision in browser `JSON.parse`.

## FAQ

**`Could not find artifact ... fastddd-maven-plugin`** — identify the network path first.

- **Online or on an internal Maven mirror:** check `settings.xml` and resolve the pinned artifacts through the approved repository. A mirror must have the plugin, framework and transitive dependencies.
- **Offline with cached artifacts:** use `mvn -o` against a Maven repository populated on a connected machine. On that machine verify both the initialization goal and the generated project's build using only the cache. Carry build plugins, dependencies and any needed Wrapper distribution.
- **Building from source:** stage both pinned source trees and a complete dependency cache before entering a disconnected environment. A GitHub clone and a first Wrapper download require access. Use an installed Maven if the Wrapper distribution is unavailable, and use `mvn -o` for a fully staged offline build.

When connected, obtain and install the Framework first, then Tooling:

```bash
git clone -b v1.1.4 https://github.com/gallop/fastddd-framework.git
git clone -b v1.0.8 https://github.com/gallop/fastddd-tooling.git
mvn -f fastddd-framework/pom.xml -B -Drevision=1.1.4 clean install -DskipTests
mvn -f fastddd-tooling/pom.xml -B -Drevision=1.0.8 -Dfastddd-framework.version=1.1.4 clean install -DskipTests
```

On PowerShell quote each `-D` argument. Keep `-Dfastddd-framework.version=1.1.4` when building Tooling from source because its build defaults to Framework 1.0.2. Pass both project version pins to the initialization command and check the generated POM. A build from the tag can differ from the Central artifact.

**`目标 Framework 版本 <version> 未在兼容矩阵登记，生成项目可能引用未经验证的依赖组合`** — the requested `init.fastdddVersion` is registered nowhere in plugin 1.0.8; the baseline 1.1.4 is registered and prints no such line. The project is still generated with that version in its POM. Tell the user that the combination is unverified and use the [version baseline](../SKILL.md#version-baseline) unless another version is explicitly wanted.

**The application does not start with a `fastddd.security.jwt.secret …` message** (security on only) — `JWT_SECRET` is missing or unusable, and the message names the case:

- Not set: `… still contains the placeholder '${JWT_SECRET}': the variable is not set, so Spring kept the placeholder text as the secret value. …`
- Set but empty: `… must be configured with a random secret (env JWT_SECRET); refusing to start with no JWT key`
- Shorter than 64 bytes: `… must contain at least 64 UTF-8 bytes for HS512 (env JWT_SECRET)`
- Contains a placeholder word: `… looks like an example/placeholder value (contains 'example'); refusing to start with a non-secret JWT key. …` — the same for `dummy` and `changeme`

In every case set a random value of at least 64 bytes before starting: `export JWT_SECRET=$(openssl rand -hex 48)`.

**`generate-code` or `generate-doc` fails with `无法连接数据库 (host=…, port=…, database=…): <reason>`** — `codegen.url` or `fastdoc.url`, user or password do not reach the database; the reason is the driver's own (`Communications link failure`, `Connection to 127.0.0.1:5432 refused…`, `Access denied for user …`). The build stops — a database that cannot be reached is never skipped.

**`generate-code`: `无法连接数据库 (host=…, port=…, database=…): 数据库驱动类未找到: org.h2.Driver`** — or, for `generate-doc`, `生成FastDoc文档时发生错误: Failed to load driver class org.h2.Driver in either of HikariConfig class loader or Thread context classloader`. The goal was pointed at an H2 URL. The plugin bundles drivers for MySQL, PostgreSQL, Oracle and SQL Server and chooses one from the URL prefix; it bundles none for H2. `driverClassName` does not change that — naming `org.h2.Driver` gives the same failure — so a schema that lives in H2 cannot be read by either goal.

**`generate-code` stops with `以下表不存在于数据库 (…): <表名>；该数据库共 N 张表: …`** — a table named in `codegen.tables` is missing (name, schema or database); the line lists the tables it found.

**`generate-code` wrote classes for tables that are not in the database, or a PO has duplicated / foreign fields** — the account sees more than the intended schema: on MySQL other databases, on PostgreSQL other schemas. A table with the same name there is merged into the PO even when `codegen.tables` names it alone. Use a database-scoped account, `nullCatalogMeansCurrent=true` in `codegen.url` on MySQL, and an explicit `codegen.tables` allowlist for tables of other names.

**`generate-doc` is missing tables, or a table's document lists foreign columns** — table names starting with `sys`, `user_`, `all_`, `system`, `mysql`, `pg_`, `dba_`, `information_schema` or `performance_schema` are always skipped, and `-Dfastdoc.includeSystemTables` / `-Dfastdoc.tablePattern` have no effect. On MySQL only the database named in `fastdoc.url` is documented; on PostgreSQL a table of the same name in another schema is merged into the document, as it is into a PO.

**`generate-doc` fails with `不支持的输出格式: md，支持的格式: markdown, html, both`** — `fastdoc.format` takes `markdown`, `html` or `both`.

**`init-data.sql` fails with `ERROR: type "idx_user_id" does not exist` (PostgreSQL) or `Index "IDX_ROLE_ID" already exists` (H2)** — follow the [dialect fixes and recovery workflow](database-setup.md), including an inventory of objects committed before a partial failure.

**A second run of `init-data.sql` (PostgreSQL) stops with `duplicate key value violates unique constraint "sys_role_role_name_key"`** — a role row already exists and the generated PostgreSQL seed uses plain `INSERT`s. Check whether the first run committed changes, match existing rows by their business keys, and follow the [targeted recovery workflow](database-setup.md).

**`sys_audit_log` stays empty; the log shows `审计日志入库失败，fallback到日志输出`** — the table cannot take the row: `Data too long for column 'method'` means `method` is still `VARCHAR(10)`; on PostgreSQL `column "success" is of type smallint but expression is of type boolean` means `success` is still `SMALLINT`. See the audit DDL in [database setup](database-setup.md#fresh-database-setup).

**`POST /api/…` answers HTTP 500 with `message: 系统运行时异常`, and the log shows `Failed to store batch of 1 events to outbox`, right after switching to `fastddd.event.mode=outbox`** — the event was raised before the aggregate ID existed. On H2 the same request succeeds and the event is dropped without a row (INFO line `Outbox event already stored (idempotent skip, wrapped)`). Follow the [event setup](#events-initenableeventtrue) above.

**The application does not start with `FastDDD 的接口文档配置有矛盾，应用没有启动。一共 N 处：`** — the numbered lines name the settings. Two usual causes: one switch is written under both of its names with different values, or with a value other than `true` or `false`. Remove one name or make the values equal. The names are listed in the [documentation reference](api-documentation.md#switches-that-disagree-stop-the-startup).

**The API documentation pages answer 404** — the documentation is switched off in the configuration the running profile reads: the `prod` profile does it, and so does `springdoc.api-docs.enabled: false`. Write the library name for this: `fastddd.web.openapi.enabled: false` beside the generated `springdoc.api-docs.enabled: true` stops the startup instead. One WARN line `接口文档配置需要留意：` in the startup log means a setting takes no effect without stopping the start — the [documentation reference](api-documentation.md#turning-the-documentation-off) lists the cases.

**The API documentation shows the text `You do not have permission to access this page`** — the knife4j production shield is on: `knife4j.production: true` or `fastddd.web.knife4j.production: true`. Set it to `false` or remove it in the development profile.

**`/swagger-ui.html` answers 401 with security on** — the address is not in the public list; `/swagger-ui/index.html` is, and is the page to open. To make the short address reachable, add it to `fastddd.security.http.permit-all-paths` and keep the existing entries, because the property replaces the list — [Security on: the addresses](api-documentation.md#security-on-the-addresses).

**An address that does not exist answers HTTP 500 `系统内部错误` instead of 404** — every request that gets past authentication and finds no handler does; check the path first.

**The run fails with `modelType 必须是 ANEMIC 或 RICH`, `databaseType 必须是 mysql, postgresql 或 h2` or `init.language 不支持的语言: '…'（可选值: zh、en）`** — a parameter value outside the allowed set; the message lists the allowed values.

**Startup fails with `expected single matching bean but found 2`** — two classes implement one interface. For a Repository interface, MyBatis registered a proxy because `@MapperScan` lost its `annotationClass = Mapper.class` filter or was widened over the domain package: restore the generated form, and add `@Primary` to the `RepositoryImpl` only as a last resort. For `…SecurityPermissionService … found 2: appIdentityService,appPermissionService`, one class was made to implement both `SecurityIdentityService` and `SecurityPermissionService` while the generated `AppPermissionService` skeleton is still there: delete the skeleton, or keep one implementation of each interface as the [login templates](../../fastddd-development/references/local-rbac-login.md) do.

**Re-running the goal fails with `目标目录已存在`** — the goal never merges into an existing project. Use the existing project for follow-up work, or choose a separate target.
