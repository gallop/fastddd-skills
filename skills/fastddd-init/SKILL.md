---
name: fastddd-init
description: FastDDD 项目初始化技能。根据需求给出 init-project Maven 插件的完整命令（ANEMIC/RICH 模型、限界上下文、可选模块、中英文），指导生成后的准备工作（编译、种子 SQL、数据源、接口文档、JWT 登录前提）；基于已有数据库表启动新项目时，给出表对齐和 generate-code 方案。 FastDDD project initialization. Produces the complete init-project Maven plugin command (ANEMIC/RICH model, bounded contexts, optional modules, Chinese or English scaffold) and guides the post-generation setup (compile, seed SQL, datasource, API documentation, JWT login prerequisites); when starting a new project from database tables that already exist, covers table alignment and generate-code. Activate when the user asks to create/initialize a FastDDD project, run fastddd init, generate a DDD project scaffold, start a FastDDD project from existing database tables, or get the API documentation of a generated project to work.
license: Apache-2.0
compatibility: Requires JDK 21 and Maven 3.9+, plus access to Maven Central (or a mirror / internal repository) for io.github.gallop.fastddd artifacts
---

# FastDDD Project Initialization

FastDDD is an enterprise DDD framework (JDK 21, Spring Boot 3.5). Its `init-project` Maven plugin generates a runnable project in one command: an ANEMIC or RICH model, optional capability modules, and — under RICH — a four-layer package per bounded context.

> **Output language convention**: all user-facing output — explanations, guidance, and comments in any code you write — MUST be in the user's language (normally the conversation language).

> **Scope**: this skill starts a project. Writing business code inside it is the `fastddd-development` skill.

## Version baseline

| Axis | Version |
|---|---|
| Framework | `io.github.gallop.fastddd:*:1.1.3` (tag v1.1.3) |
| Tooling | `io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7` (tag v1.0.7) |
| Platform | JDK 21 (hard requirement) · Spring Boot 3.5.16 · Maven 3.9+ |
| Source | Maven Central (public release 2026-11-15) |

- The two axes are independent: plugin coordinates carry the Tooling version; `init.fastdddVersion` and the generated `fastddd.version` carry the Framework version. Never write one into the other.
- Java package names stay `com.gallop.fastddd.*` (they differ from the Maven groupId `io.github.gallop.fastddd`).
- Legacy coordinates (Maven groupId `com.gallop.fastddd`, `1.0.0-jdk21-*`) are historical — do not use them.
- When upgrading this skill, change the table above and the version in the commands, then re-check the parameter table against the plugin README.

## Before generating

Check these; ask the user only for what is missing.

1. **Environment** — JDK 21 and Maven 3.9+:
   ```bash
   java -version    # must print 21
   mvn -v
   ```
2. **Artifact resolution** (online by default):
   ```bash
   mvn dependency:get -Dartifact=io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7
   ```
   Use the offline path in the FAQ only when the user says the machine is offline or intranet-only, or when this check fails.
3. **Decisions** — defaults in parentheses; recommend them instead of interrogating:
   - `groupId` / `artifactId` / `package` (`com.gallop.project` / `my-app` / same as groupId — vendor placeholders: derive real values from the user's project or organization, `com.<org>.<app>`)
   - model type — see "Choosing the model type"
   - database (`mysql`; also `postgresql`, and `h2` for a throwaway demo — see "After generation")
   - bounded contexts, RICH only — see "Bounded contexts"
   - optional modules: security, cache, event, search, monitor (all off)
   - scaffold language (`zh`) — if the user writes in a language other than Chinese or asks for an English scaffold, add `-Dinit.language=en`

> **Expected warning**: plugin 1.0.7 prints `目标 Framework 版本 1.1.3 未在兼容矩阵登记，生成项目可能引用未经验证的依赖组合` on every run. It is a known false alarm — the matrix bundled in the plugin lists only the older 1.0.x/1.1.0 framework lines, while the generated project does pin Framework 1.1.3. Do **not** change `init.fastdddVersion` because of it.

## Commands

```bash
# Minimal — ANEMIC + MySQL, all optional modules off
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:init-project

# RICH + PostgreSQL + Event + Security + two bounded contexts
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:init-project \
  -Dinit.groupId=com.example \
  -Dinit.artifactId=shop \
  -Dinit.package=com.example.shop \
  -Dinit.modelType=RICH \
  -Dinit.databaseType=postgresql \
  -Dinit.enableEvent=true \
  -Dinit.enableSecurity=true \
  -Dinit.contexts=order_item,product
```

Run it in an **empty parent directory**: the project is created in `<current dir>/<artifactId>` (or `<init.outputDir>/<artifactId>`), and the goal fails when that directory already exists.

PowerShell — every `-D` argument must be quoted, or PowerShell splits it (`-Dinit .groupId=…`); continuation is a backtick:

```powershell
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:init-project `
  "-Dinit.groupId=com.example" `
  "-Dinit.artifactId=shop" `
  "-Dinit.modelType=RICH" `
  "-Dinit.contexts=order_item,product"
```

## Parameters

| Parameter | Default | Notes |
|---|---|---|
| `init.groupId` | `com.gallop.project` | |
| `init.artifactId` | `my-app` | Also the project directory name, the startup class name (`my-app` → `MyApp.java`), `spring.application.name` and the database name in the datasource URL |
| `init.version` | `1.0.0` | |
| `init.package` | `com.gallop.project` | Base package; falls back to `groupId` when blank |
| `init.modelType` | `ANEMIC` | `ANEMIC` or `RICH` |
| `init.databaseType` | `mysql` | `mysql`, `postgresql` or `h2` |
| `init.idStrategy` | `ASSIGN_ID` | MyBatis-Plus id type rendered into the config (`ASSIGN_ID` snowflake, `AUTO` auto-increment, …) |
| `init.enableSecurity` | `false` | Adds the security starter, JWT config and an `AppIdentityService` skeleton |
| `init.enableCache` | `false` | Cache module (local cache by default) |
| `init.enableEvent` | `false` | Event module, a `XxxCreatedEvent` per context, publishing in `RepositoryImpl.save()` |
| `init.enableSearch` | `false` | Search module |
| `init.enableMonitor` | `false` | Monitor module |
| `init.contexts` | none | Comma-separated context names — **RICH only** |
| `init.tablePrefix` | `t_` | Prefix of the generated `@TableName` values |
| `init.language` | `zh` | `zh` or `en`: language of generated comments, README, Swagger text, messages, config comments and seed display names. Console output of the plugin itself is always Chinese |
| `init.fastdddVersion` | `1.1.3` | Framework version pinned in the generated `pom.xml` |
| `init.fastdddToolingVersion` | `1.0.7` | Plugin version declared in the generated `pom.xml` for `generate-code` |
| `init.springBootVersion` | `3.5.16` | |
| `init.outputDir` | current dir | Parent directory; defaults to the project basedir when run inside a Maven project |

## Choosing the model type

| | ANEMIC (default) | RICH |
|---|---|---|
| Business logic lives in | the Service layer | the aggregate root (domain layer) |
| Generated business code | none — base files only | one aggregate per context: aggregate root, Repository trio, Service, Controller, DTO |
| Fits | simple CRUD, admin/back-office, prototypes | complex rules, state machines, invariants |
| `init.contexts` | not allowed | required to get per-context code |

For a new business system with more than CRUD, recommend RICH. Deciding per context (architecture design) is out of scope here.

## Bounded contexts (RICH)

- **Names**: lowercase `snake_case` Java identifiers, one aggregate per context — convert the user's wording to that form yourself. The plugin rejects only names that are not Java identifiers and silently mangles the rest: `orderItem` becomes class `Orderitem` in package `orderitem`, `ORDER_ITEM` becomes table `t_o_r_d_e_r__i_t_e_m`.
- **Size**: 3–6 contexts for a first cut; more can be added by hand later.
- **What a name produces** (example `order_item` under `com.example.shop`):

  | Artifact | Value |
  |---|---|
  | Package | `com.example.shop.orderItem` — the sub-package is camelCase |
  | Classes | `OrderItem`, `OrderItemRepository`, `OrderItemService`, `OrderItemController`, `OrderItemPO`, … |
  | Table | `t_order_item` (`init.tablePrefix` + context name) |
  | Endpoint | `/api/orderItems` |

- **Messages the plugin prints** — translate them for the user:
  - `无效的 context 名称: 'user-profile'。必须是合法 Java 标识符。` — the name is not a Java identifier
  - `重复的 context 名称: 'Order'。请检查 -Dinit.contexts 参数。` — two names give the same class name (`order,Order`, `order_item,orderItem`)
  - `contexts 参数需要 modelType=RICH。ANEMIC 模型不支持限界上下文生成。`
  - `目标目录已存在: <path>` / `请删除该目录或使用不同的 artifactId` — the target directory already exists

- **Plan the dependency direction before generating.** Context A may use context B's `domain` layer only (Repository interface + aggregate root) — never its `application`, `interfaces` or `infrastructure` packages — and dependencies must be acyclic. Usually one core context is depended on by the others:
  ```
  product (core) ← order_item ← delivery
  ```
  ✗ `order_item → product → order_item` (cycle)  ✗ `delivery` importing `order_item.application.OrderItemService` (cross-layer)

## What gets generated

**Base files (always, 9)**: `pom.xml`, `README.md`, `Dockerfile`, `.gitignore`, `init-data.sql`, `application.yml`, `application-dev.yml`, `application-prod.yml`, and the startup class named after the artifactId (`shop` → `Shop.java`). With `init.enableSecurity=true` add `security/AppIdentityService.java` (10).

**Per RICH context (10 files, 11 with events)** — example `order_item`:

```
com/example/shop/orderItem/
├── domain/
│   ├── OrderItem.java                   # aggregate root, extends AggregateRoot<Long>
│   ├── OrderItemRepository.java         # save / findById / findAll
│   ├── OrderItemStatus.java             # status enum (CREATED / ACTIVE / CLOSED) + fromDbValue()
│   └── event/OrderItemCreatedEvent.java # enableEvent=true only
├── application/OrderItemService.java    # @Service @Transactional: create / findById / findAll
├── infrastructure/persistence/
│   ├── OrderItemPO.java                 # @TableName("t_order_item"), extends BasePO<Long>
│   ├── OrderItemMapper.java             # @Mapper, extends BaseRepository<OrderItemPO>
│   ├── OrderItemConverter.java          # static toPO / toDomain
│   └── OrderItemRepositoryImpl.java     # @Repository; with events, save publishes them after the write
└── interfaces/
    ├── OrderItemController.java         # /api/orderItems: POST, GET /{id}, GET
    └── dto/OrderItemResponse.java       # record
```

Every context starts from the **sample fields `name` and `status`** (`create(String name)`, `restore(Long id, String name, String status)`). They are placeholders to replace — the `TODO` markers show where. The Controller's inner `CreateOrderItemRequest(String name)` record and the `OrderItemStatus` enum carry the same sample fields and change with them.

Worth knowing in the generated files:

- **Startup class**: `@SpringBootApplication` + `@MapperScan` + `@EnableApiResponseWrapper`. That last annotation is deprecated and inert (it makes the first `mvn compile` print a deprecation note) — the only switch for the wrapper is `fastddd.web.response-wrapper.enabled`; the annotation may stay or be deleted. RICH scans the whole base package filtered by `annotationClass = Mapper.class`; ANEMIC scans `<package>.mapper`. Keep the filter — it stops MyBatis from proxying the domain-layer Repository interfaces.
- **`RepositoryImpl.save()`** back-fills the id with `((Number) po.getId()).longValue()` and treats an update of 0 rows as a concurrent-update conflict. Keep both when editing; a raw `(Long)` cast can fail at runtime.
- **`pom.xml`**: `fast-ddd-model/web/crud` (+ `fast-ddd-application`, MapStruct for RICH) at the Framework version, one dependency per enabled module, and the `fastddd-maven-plugin` pre-configured for `generate-code` (`basePackage`; RICH also sets `modelType=RICH` and `enableCQRS=true`; `tables` and `tablePrefix` are not set).
- **Console lines that need no action**: `RICH 模型自动启用 CQRS 模式` on every RICH run — only the `generate-code` configuration gets `enableCQRS=true`; the scaffold itself is the plain Controller + Service + Repository trio. With security: `Security SPI 骨架生成完成 (TODO 模式，完整 RBAC 请通过 Studio 生成)` — the skeleton is complete as generated; FastDDD Studio is a separate design tool and is not required (step 4 of "After generation" is).
- **Config**: port 8080, profile `dev` active, springdoc and knife4j for the API documentation — the pages show the endpoints only after the changes in step 8 of "After generation". The datasource sits in **both** `application.yml` and `application-dev.yml` — the `dev` file wins under the default profile, so edit it and keep `application.yml` in sync. Defaults by `init.databaseType`: `mysql` → `jdbc:mysql://localhost:3306/<artifactId>?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai` (user `root`; the time zone is hard-coded); `postgresql` → `jdbc:postgresql://localhost:5432/<artifactId>` (user `postgres`); `h2` → in-memory `jdbc:h2:mem:testdb` (user `sa`, empty password, H2 console on). `application-prod.yml` only tunes the pool and logging and turns API docs off — it does not contain the datasource.
- **`README.md`**: quick start and configuration notes. Its "generate code" section shows the `generate-code` RICH layout (flat layer packages), which differs from the per-context layout above.

## When the database tables already exist

`init-project` never connects to a database — it generates sample-shaped code. Align tables and code in this order:

1. **Check the tables against the conventions** the generated POs rely on:
   - one table per aggregate, named `t_<context>` (`init.tablePrefix` + snake_case name); the `sys_*` tables are the project's system tables — created by its `init-data.sql`, read by login, permissions and audit — they are not aggregates: never name a context after them and never pass them to `codegen.tables`
   - standard columns on every business table: `id`, `create_time`, `update_time`, `create_user`, `update_user`, `deleted` (logic delete, 0/1); `version` only when optimistic locking is wanted
   - `snake_case` column names (mapped to camelCase fields)
   - a table that lacks the standard columns needs them added before the generated PO can be used as-is.

2. **Initialize** with the model type of your choice and `init.tablePrefix` set to the real prefix when it is not `t_`. Route A: add the contexts named after the tables — `t_order_item`, `t_product` → `-Dinit.contexts=order_item,product`; a table whose name cannot be a Java identifier needs a rename or a context written by hand. Route B: leave `init.contexts` out — the sample contexts would otherwise map the same tables a second time.

3. **Fill in the real fields** — two routes; pick one per table, never both:
   - **Route A — edit the generated context (default).** Keeps the four-layer shape. Replace the sample fields everywhere they occur — aggregate root (`create()`, `restore()`), status enum, `PO`, `Converter`, `Response` record, the Controller's inner `Create…Request` record, and the table DDL — then add the business methods (the `fastddd-development` skill has the sync list and the patterns).
   - **Route B — `generate-code` from the live schema** (many tables, boilerplate first). Run inside the generated project, with the full coordinates and the three parameters its `pom.xml` does not provide:
     ```bash
     mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:generate-code \
       "-Dcodegen.url=jdbc:mysql://localhost:3306/shop?nullCatalogMeansCurrent=true" \
       -Dcodegen.username=root \
       "-Dcodegen.password=$DB_PASSWORD" \
       -Dcodegen.driverClassName=com.mysql.cj.jdbc.Driver \
       -Dcodegen.tablePrefix=t_ \
       -Dcodegen.tables=t_order_item,t_product
     ```
     ```powershell
     mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:generate-code `
       "-Dcodegen.url=jdbc:mysql://localhost:3306/shop?nullCatalogMeansCurrent=true" `
       "-Dcodegen.username=root" `
       "-Dcodegen.password=$env:DB_PASSWORD" `
       "-Dcodegen.driverClassName=com.mysql.cj.jdbc.Driver" `
       "-Dcodegen.tablePrefix=t_" `
       "-Dcodegen.tables=t_order_item,t_product"
     ```
     - `codegen.url`, `codegen.username`, `codegen.password` are mandatory. Quote the password argument — unquoted `<password>` is a shell redirection — and prefer a read-only account: the value lands in the shell history.
     - `codegen.driverClassName` must be passed explicitly with plugin 1.0.7 — without it every run ends in `代码生成时发生错误: null` / `代码生成失败: NullPointerException`. MySQL `com.mysql.cj.jdbc.Driver`, PostgreSQL `org.postgresql.Driver`; the plugin bundles only MySQL, PostgreSQL, Oracle and SQL Server drivers.
     - **MySQL: keep the run inside one database.** Plugin 1.0.7 has no catalog or schema parameter and gives the driver none, which the MySQL driver reads as *every database the account can see*. With an account that sees other databases (a developer's `root` on a shared server), a run without `codegen.tables` generates code for their tables too, and a table named in `codegen.tables` that also exists in another database gets that table's columns merged into its PO — duplicated or foreign fields that do not compile. Append `nullCatalogMeansCurrent=true` to the JDBC URL (`?` as above, `&` when the URL already has parameters), or use an account restricted to that one database. PostgreSQL stays inside the database of the URL.
     - `codegen.tablePrefix` must equal `init.tablePrefix` (default `t_`). The generated `pom.xml` sets only `basePackage` (plus `modelType=RICH` and `enableCQRS=true` for RICH); without the prefix `t_order_item` becomes class `TOrderItem`. The prefix is stripped from class names only — it does not select tables.
     - `codegen.tables` — the business tables only. Without it every table the connection can see gets code, the `sys_*` tables included.
     - Optional: `codegen.overwrite=true`, `codegen.language=en`, `codegen.idStrategy` (default `AUTO`; pass the project's strategy — `ASSIGN_ID` unless `init.idStrategy` was changed).
     - Output goes to `target/generated-sources/fastddd/backend/src/main/java/…` — not a source root. Move the wanted files under `src/main/java` (dropping the `backend/src/main/java` prefix), run `mvn compile`, and review them.
     - In a RICH project the pre-configured `modelType=RICH` + `enableCQRS=true` produce the CQRS shape — 14 files per table in flat packages: `domain` (`OrderItem`, `OrderItemCreatedEvent`), `application` (`OrderItemApplicationService`, `command/`, `query/`, `handler/`, and `controller/` with a `CommandController` and a `QueryController` under `/api/orderitem`), `infrastructure/persistence` (`OrderItemPO`, `OrderItemBaseMapper`, the MapStruct `OrderItemMapper`, the `OrderItemRepository` interface and its implementation). That is a different layout from the per-context packages — do not mix both for one aggregate.
   - To read the schema without generating code, `generate-doc` (same plugin) writes one database document plus one file per table, as `.md` and `.html`, to `target/fastdoc`. It needs the same driver parameter: `mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.7:generate-doc -Dfastdoc.url=… -Dfastdoc.username=… -Dfastdoc.password=… -Dfastdoc.driverClassName=…` (`-Dfastdoc.format=md|html|both`). Two limits of plugin 1.0.7, the same on MySQL and PostgreSQL:
     - Tables whose name starts with `sys`, `user_`, `all_`, `system`, `mysql`, `pg_`, `dba_`, `information_schema` or `performance_schema` are skipped without a message — the project's own `sys_*` tables never appear, and neither does a business table with such a prefix. `-Dfastdoc.includeSystemTables=true` and `-Dfastdoc.tablePattern=…` are accepted but change nothing: there is no switch that gets those tables in, so take their structure from `init-data.sql` or a database client.
     - On MySQL it reads every database the account can see, like `generate-code` — append `nullCatalogMeansCurrent=true` to `fastdoc.url` as well.

## After generation

Walk through only the steps that apply to the chosen options.

1. **Compile**: `cd <artifactId> && mvn compile` — the first build downloads Spring Boot 3.5.16 and FastDDD 1.1.3 from Maven Central.
2. **System tables — run `init-data.sql` once.** `src/main/resources/init-data.sql` creates the 7 system tables (`sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_audit_log`, `sys_menu`) and seeds an `ADMIN` role, the `system:*` permissions and the system menus. Nothing runs it automatically: execute it with a database client; login, permissions and audit logging read these tables. No user is created — insert one into `sys_user` (its `password` column takes a **BCrypt hash**; a commented-out example sits in the file) and link it to `ADMIN` through `sys_user_role`. On MySQL (8.0) the script runs as shipped and the inserts can be re-run. The PostgreSQL and H2 variants do not run as shipped, and their inserts are plain `INSERT`s — the corrected script must be run **once**; a second run stops at its first insert with a duplicate-key error.
   - **PostgreSQL** (17): the column types are already PostgreSQL's, but seven MySQL-style `INDEX name (columns)` lines sit inside the `CREATE TABLE` statements of `sys_user_role`, `sys_role_permission` and `sys_audit_log`, and the run fails at the first of them — `ERROR: type "idx_user_id" does not exist`. Move each one after its table as `CREATE INDEX IF NOT EXISTS <table>_<name> ON <table> (columns);`, and give the two `idx_role_id` indexes different names (index names are unique per schema: `relation "idx_role_id" already exists`). What the failed run left behind has to be dealt with first: a client that stops at the first error has created three empty tables (`sys_user`, `sys_role`, `sys_permission`) and the corrected script completes on top of them; a client that kept going has created four tables (those three and `sys_menu`) and written part of the seed data into `sys_role`, `sys_permission` and `sys_menu` — delete those rows (or drop the `sys_*` tables), or the corrected script stops at its first insert with `duplicate key value violates unique constraint "sys_role_role_name_key"`.
   - **H2**: the script stops at `CREATE TABLE … sys_role_permission` with `Index "IDX_ROLE_ID" already exists` — two tables declare the same index name. Rename one of them; H2 accepts the inline index lines themselves.
   - **Every database — widen the audit table before running the script.** As shipped, `sys_audit_log` cannot take the framework's audit records: `method` is `VARCHAR(10)` while the framework writes `SimpleClassName.methodName` into it, and the PostgreSQL variant also declares `success SMALLINT` where a boolean is bound. Every audit write then fails (MySQL `Data too long for column 'method'`; PostgreSQL `column "success" is of type smallint but expression is of type boolean`), the application log gets a WARN `审计日志入库失败，fallback到日志输出`, and the table stays empty — login, logout and `@AuditLog` methods alike. In the script change `method` to `VARCHAR(200)`, and on PostgreSQL `success` to `BOOLEAN DEFAULT TRUE`. On a database that already has the table: `ALTER TABLE sys_audit_log MODIFY COLUMN method VARCHAR(200);` (MySQL); `ALTER TABLE sys_audit_log ALTER COLUMN success DROP DEFAULT, ALTER COLUMN success TYPE BOOLEAN USING (success::int::boolean), ALTER COLUMN success SET DEFAULT TRUE, ALTER COLUMN method TYPE VARCHAR(200);` (PostgreSQL). After that every record lands in the table.
3. **Datasource and business tables**: edit `spring.datasource.*` in `application-dev.yml` — it overrides `application.yml` under the default profile; keep both in sync — then create the business tables (`t_<context>` with the standard columns). The plugin generates no business DDL. With `init.databaseType=h2` the schema is empty at every start: nothing applies `init-data.sql` or business DDL unless `spring.sql.init.*` points at them. For production override the datasource through environment variables.
4. **Security (`init.enableSecurity=true`)** — three things stand between the scaffold and a working login:
   - **`JWT_SECRET`**: `fastddd.security.jwt.secret` is `${JWT_SECRET}` with no default. It must be at least 64 UTF-8 bytes of random data (`openssl rand -hex 48`) and must not contain placeholder words such as `example`, `dummy` or `changeme` — the framework refuses to start otherwise (the FAQ decodes the messages).
   - **`AppIdentityService`** is a skeleton (`loadUserByUsername` and `getUserInfo` throw `UnsupportedOperationException`). Implement both against your user store: `loadUserByUsername` returns a `SecurityUserDetails` whose `password` is the **BCrypt hash** stored in `sys_user.password` and whose `authorities` are what `hasRole(...)` / `hasAuthority(...)` check; `getUserInfo` returns the `SecurityUserInfo` (framework doc: `docs/guides/SPI_REFERENCE.md` §2.1).
   - **A `SecurityPermissionService` bean** — nothing generates one, and the framework default throws `UnsupportedOperationException`. `/api/auth/login`, `/refresh` and `/userinfo` all call it, so login fails until the bean exists; `getPermissionsByUserId` / `getRolesByUserId` may return empty lists to start with.
   - Until login works, every endpoint outside the public list needs a token and answers 401 — the sample `/api/orderItems` endpoints included. The public list (`fastddd.security.http.permit-all-paths`) is `/api/auth/login`, `/api/auth/refresh`, `/api/auth/code/send`, `/public/**`, `/auth/**`, `/swagger-ui/**`, `/v3/api-docs/**`, `/swagger-resources/**`, `/doc.html`, `/actuator/health`, `/actuator/info`, `/error`. The scaffold has no actuator, and a public address without a handler answers HTTP 500 `系统内部错误` — not 404. Setting the property replaces the whole default list: repeat every entry you still need, or login itself turns 401.
   - A failed login comes back as HTTP **200** with `code: 401` in the body — wrong credentials and an unimplemented SPI look alike to a client that checks only the HTTP status.
   - Permission checks are project code — the scaffold ships the tables and seed codes, no annotation or aspect. See the `fastddd-development` skill.
   - **Own SSO**: define your own `SecurityFilterChain` bean and add your token filter; the framework's chain backs off. Keep `fastddd.security.jwt.enabled` on — `false` also removes method security (`@PreAuthorize` annotations stay in the code and stop being enforced), the `PasswordEncoder`, the `AuthenticationManager` and the 401/403 handlers. To drop only the framework's local login — the login/logout/refresh/userinfo endpoints, the verification-code endpoints and the password/SMS/e-mail strategies — while keeping JWT validation, method security and audit, set `fastddd.security.local-auth.enabled: false`.
5. **Events (`init.enableEvent=true`)**: in-process publishing works out of the box (`fastddd.event.mode=local`, no table) — but a listener must be typed on `SpringDomainEventAdapter`, not on the event class (`fastddd-development` skill, "Domain events"). The transactional Outbox mode (`fastddd.event.mode=outbox`) is optional and needs the `outbox_events` table — its DDL ships in the `fast-ddd-event` jar under `sql/`. Switching to it as generated breaks creation: the sample `create()` raises its event before the id exists, `outbox_events.aggregate_id` is `NOT NULL`, and `POST /api/orderItems` answers HTTP 500. Raise the event after the insert in `RepositoryImpl.save()` first.
6. **Other modules**: cache (local), search (SQL-backed) and monitor (SQL) run without external middleware. Moving to Redis or a dedicated search engine takes the matching client dependency plus configuration — the scaffold adds none.
7. **Multi-context projects**: pre-create `shared/` for what contexts reuse — shared domain services (e.g. an ownership check), shared error-code constants, current-user helpers.
8. **Run**: `mvn spring-boot:run`, or `mvn package` and `java -jar target/<artifactId>-<version>.jar` (matching the `Dockerfile`). Both take the datasource and `JWT_SECRET` from environment variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`).
   - **API documentation — three changes before it works, four with the response wrapper on.** The project has Swagger UI (`/swagger-ui/index.html`) and knife4j (`/doc.html` — the address its `README.md` gives), but as generated neither shows the endpoints (plugin 1.0.7, framework 1.1.3): Swagger UI says `Failed to load API definition` with security off and `Unable to render this definition` with security on, and once that is solved it opens an empty definition. Read `references/api-documentation.md` for the changes — a dependency (security off only), one class and one setting; with `fastddd.web.response-wrapper.enabled: true` a second class as well (Swagger UI then shows its built-in `Swagger Petstore` example) — and for the addresses that then work; with security on, knife4j's `/doc.html` also needs `/webjars/**` in the public list (step 4).
9. **Business code**: replace the sample fields and implement the aggregates — hand over to the `fastddd-development` skill.

### Opt-in response switches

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

**`Could not find artifact ... fastddd-maven-plugin`** — the plugin cannot be resolved: no Maven Central access (proxy/mirror settings), or an offline machine. Online, fix `settings.xml` and retry. Offline or intranet-only, install both repositories from source — two steps, because the framework repository alone does not produce the plugin:

```bash
git clone -b v1.1.3 https://github.com/gallop/fastddd-framework.git
cd fastddd-framework && ./mvnw -B -Drevision=1.1.3 clean install -DskipTests && cd ..
git clone -b v1.0.7 https://github.com/gallop/fastddd-tooling.git
cd fastddd-tooling && ./mvnw -B -Drevision=1.0.7 -Dfastddd-framework.version=1.1.3 clean install -DskipTests
```

`-Dfastddd-framework.version=1.1.3` in the second step is required: without it the build keeps the tooling repository's default (Framework 1.0.2) inside the plugin, and every project it generates silently depends on 1.0.2. An internal release server configured in `settings.xml` replaces the local build. Building the tooling repository needs Maven 3.9.x and JDK 21; on Windows PowerShell use `.\mvnw.cmd` instead of `./mvnw`.

**`目标 Framework 版本 1.1.3 未在兼容矩阵登记…`** — expected with plugin 1.0.7; see "Before generating". Keep `init.fastdddVersion` unchanged.

**The application does not start: placeholder `JWT_SECRET` cannot be resolved** — the environment variable is not set; set it before starting (only when security is enabled).

**The application does not start with a `fastddd.security.jwt.secret …` message** — the secret is unusable; one of three messages: `… must be configured with a random secret (env JWT_SECRET); refusing to start with no JWT key` (blank), `… must contain at least 64 UTF-8 bytes for HS512` (too short), `… looks like an example/placeholder value (contains '…')` (contains a placeholder word such as `example` or `changeme`). Set a random value of at least 64 bytes: `export JWT_SECRET=$(openssl rand -hex 48)`.

**`generate-code` fails with `代码生成时发生错误: null` / `代码生成失败: NullPointerException`** — `-Dcodegen.driverClassName` is missing; add it (see Route B).

**`generate-code` fails with `Communications link failure` / `Access denied for user`** — `codegen.url`, user or password do not reach the database.

**`generate-code` wrote classes for tables that are not in the database, or a PO has duplicated / foreign fields** — MySQL, an account that sees other databases: the goal read them too. Add `nullCatalogMeansCurrent=true` to `codegen.url` and always pass `codegen.tables` (Route B).

**`generate-doc` is missing tables, or documents tables of other databases** — tables with a `sys` / `user_` / `all_` / `system` / `mysql` / `pg_` / `dba_` prefix are always skipped, and `-Dfastdoc.includeSystemTables` / `-Dfastdoc.tablePattern` have no effect; on MySQL the other databases come from the account's reach — `nullCatalogMeansCurrent=true` on `fastdoc.url` keeps the document to one database.

**`init-data.sql` fails with `ERROR: type "idx_user_id" does not exist` (PostgreSQL) or `Index "IDX_ROLE_ID" already exists` (H2)** — MySQL-style index definitions in a script for another database; see step 2 of "After generation" for the edit and the cleanup.

**`sys_audit_log` stays empty; the log shows `审计日志入库失败，fallback到日志输出`** — the table cannot take the row: `Data too long for column 'method'` means `method` is still `VARCHAR(10)`; on PostgreSQL `column "success" is of type smallint but expression is of type boolean` means `success` is still `SMALLINT`. The `ALTER TABLE` statements are in step 2 of "After generation".

**`POST /api/…` answers HTTP 500 with `Failed to store batch of 1 events to outbox` right after switching to `fastddd.event.mode=outbox`** — the event was raised before the aggregate id existed and `outbox_events.aggregate_id` is `NOT NULL`; raise the event after the insert in `RepositoryImpl.save()` (step 5, and "Domain events" in the `fastddd-development` skill).

**The API documentation shows no endpoints** — Swagger UI: `Failed to load API definition` (`Fetch error response status is 500`), `Unable to render this definition` (`… does not specify a valid version field`) or `No operations defined in spec!`; knife4j: `Knife4j文档请求异常`. Three defects of the project as generated, each with its change: the missing `spring-security-core` dependency (security off only), `ApiDocsConfig.java`, and `fastddd.web.openapi.enabled: false`. With the response wrapper on (`fastddd.web.response-wrapper.enabled: true`) Swagger UI shows its built-in `Swagger Petstore` example instead, and `ResponseWrapperConfig.java` is the fourth change — `references/api-documentation.md` (step 8).

**`/swagger-ui.html` (or the `/doc.html` address from the generated `README.md`) answers 401 or shows a blank page** — security is on and the address is not in the public list; the page that is public is `/swagger-ui/index.html`. To open the others, add `/swagger-ui.html` and `/webjars/**` to `fastddd.security.http.permit-all-paths` — together with every default entry, because the property replaces the list.

**An address that does not exist answers HTTP 500 `系统内部错误` instead of 404** — every request that gets past authentication and finds no handler does; check the path first.

**The run fails with `modelType 必须是 ANEMIC 或 RICH`, `databaseType 必须是 mysql, postgresql 或 h2` or `init.language 不支持的语言: '…'（可选值: zh、en）`** — a parameter value outside the allowed set; the message lists the allowed values.

**Startup fails with `expected single matching bean but found 2` for a Repository** — MyBatis registered a proxy for the Repository interface because `@MapperScan` lost its `annotationClass = Mapper.class` filter or was widened over the domain package. Restore the generated form; add `@Primary` to the `RepositoryImpl` only as a last resort.

**Re-running the goal fails with `目标目录已存在`** — the goal never merges into an existing project. Delete the directory or choose another `artifactId`.

## Related documentation

- Plugin reference (`init-project`, `generate-code`, `generate-doc`): https://github.com/gallop/fastddd-tooling
- Framework docs: https://github.com/gallop/fastddd-framework/tree/main/docs — `guides/QUICK_START`, `guides/USAGE_GUIDE`, `guides/SPI_REFERENCE`, `docs/security/INTEGRATION_GUIDE.md`; `UPGRADE_GUIDE.md` is for existing systems only. Some guides still show older versions in their commands — the baseline above wins.
- `fastddd-development` skill — patterns and review checklists for the code written after scaffolding.

## Using this skill

Activate when the user says:
- "创建一个 FastDDD 项目" / "create a FastDDD project"
- "初始化 FastDDD 项目" / "initialize a FastDDD project"
- "fastddd init" / "用 FastDDD 起一个新项目" / "scaffold a FastDDD project"
- "表已经设计好了，怎么开始" / "the tables already exist — how do I start with FastDDD"

On activation:
1. Check the environment and collect the missing decisions; recommend defaults for the rest.
2. Give the complete command for the user's case.
3. List the after-generation steps that apply to the options they chose.
4. Hand business coding over to the `fastddd-development` skill.

Shape of the reply, in this order: the command; what will be generated (only what differs from the default); the after-generation steps that apply; the hand-off. The offline install path, the existing-tables routes and the security/event details each appear only when their condition is met.
