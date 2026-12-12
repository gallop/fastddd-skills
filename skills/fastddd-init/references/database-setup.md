# Database setup and schema-based generation

## Select the database path before executing SQL

Resolve the effective datasource using the active profile and environment overrides. The scaffold stores datasource settings in both `application.yml` and `application-dev.yml`. The latter wins under the default `dev` profile. Use environment variables for production credentials.

| Database state | Workflow |
|---|---|
| Fresh database dedicated to the new project | Review the dialect-specific SQL below, configure the datasource, and apply the corrected schema and seeds if the requested features require them. |
| Existing database or schema | Inspect table definitions, constraints, migration history, and existing system rows using read-only access. Preserve existing users, roles, grants, menus, and audit history. Use the project's migration mechanism for any approved change, with a preflight and a rollback or recovery plan. |
| Initialization stopped partway | Identify what the client committed before the error. Inspect the existing objects and match seed rows by their unique business keys. Prepare a targeted migration for the missing objects and rows, using the IDs already assigned when linking grants and menus. Verify row counts and relationships before and after execution. |

On a fresh PostgreSQL database with statement-by-statement autocommit, the original script can leave `sys_user`, `sys_role` and `sys_permission` committed before the first error. A client that keeps going can commit additional tables and seed rows, causing `sys_role_role_name_key` conflicts on replay. A transaction that rolls back the script can leave none of those changes. Inspect the current database and migration history to determine which case applies.

For a disposable, dedicated development environment, a confirmed and authorized reset can start with a separate fresh database and the corrected seed. If anything must be preserved or the target's state is uncertain, use the targeted migration workflow above.

Apply the full `init-data.sql` only to a confirmed fresh database for this project. Scope an approved retry to missing or explicitly corrected objects. An initialization request that creates project files does not authorize writing to an existing, shared or production database.

## Fresh database setup

`src/main/resources/init-data.sql` creates seven system tables (`sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_audit_log`, `sys_menu`). It seeds an `ADMIN` role, system permission codes, and menus. The scaffold runs none of this automatically and creates no users. For local login, provision a development user with a BCrypt password hash and grant the role required for the intended smoke test.

- **MySQL 8.0**: the generated DDL can run as shipped after the audit fix below. Its upsert-style seeds are repeatable on the fresh-project schema.
- **PostgreSQL 17**: before running, move the seven inline `INDEX` lines out of the `CREATE TABLE` blocks for `sys_user_role`, `sys_role_permission` and `sys_audit_log`. Create them after their tables with `CREATE INDEX IF NOT EXISTS <table>_<name> ON <table> (columns)`. The two `idx_role_id` indexes need distinct names because index names are unique per schema. The scaffold's plain seed `INSERT`s are meant for a fresh database. After partial execution, inspect the committed state and use the targeted recovery workflow above.
- **H2**: with the generated inline indexes, add `;MODE=MySQL` to the effective H2 JDBC URL and rename one duplicate `IDX_ROLE_ID` index referenced by `sys_user_role` and `sys_role_permission`. The in-memory database starts empty each time, so configure `spring.sql.init.*` to apply corrected system and business schemas on startup when needed. The system seed uses plain inserts and expects an empty schema.
- **Audit DDL**: change `method` to `VARCHAR(200)` before running the generated script and use `success BOOLEAN DEFAULT TRUE` on PostgreSQL. Framework 1.1.4 writes `SimpleClassName.methodName` and a boolean. An incompatible table produces `审计日志入库失败，fallback到日志输出` while the business request continues. For a live table, inspect types, existing data and dependencies and adjust through the agreed migration process. See the [audit pattern](../../fastddd-development/references/domain-and-implementation.md#auditing-the-frameworks-auditlog-or-a-project-level-audited) for example amendments.

The plugin generates no business DDL. Create or align the business tables needed by the generated POs before testing their endpoints. Confirm that the selected database, schema and account are the intended ones before applying writes.

## When the database tables already exist

`init-project` never connects to a database — it generates sample-shaped code. Align tables and code in this order:

1. **Check the tables against the conventions** the generated POs rely on:
   - one table per aggregate, named `t_<context>` (`init.tablePrefix` + snake_case name); the `sys_*` tables are the project's system tables — created by its `init-data.sql`, read by login, permissions and audit — they are not aggregates: never name a context after them and never pass them to `codegen.tables`
   - standard columns on every business table: `id`, `create_time`, `update_time`, `create_user`, `update_user`, `deleted` (logic delete, 0/1); `version` only when optimistic locking is wanted
   - `snake_case` column names (mapped to camelCase fields)
   - a table that lacks the standard columns needs a compatible PO and mapping or an approved migration. Treat the current schema as the source of truth while inspecting it.

2. **Initialize** with the model type of your choice and `init.tablePrefix` set to the real prefix when it is not `t_`. Route A: for RICH, choose starter context names based on the domain. Use `-Dinit.contexts=order_item,product` when these names fit the domain and map to `t_order_item` and `t_product`. Otherwise adapt the PO table mapping by hand and avoid renaming existing tables just to satisfy the generator. Route B: leave `init.contexts` out — the sample contexts would otherwise map the same tables a second time.

3. **Fill in the real fields** — two routes; pick one per table, never both:
   - **Route A — edit the generated context (default).** Keeps the four-layer shape. Replace the sample fields everywhere they occur — aggregate root (`create()`, `restore()`), status enum, `PO`, `Converter`, `Response` record, the Controller's inner `Create…Request` record, and the table mapping/DDL contract. Propose any schema differences through the project's migration workflow, then add the business methods (the `fastddd-development` skill has the sync list and the patterns).
   - **Route B — `generate-code` from the live schema** (many tables, boilerplate first). Run inside the generated project using a dedicated read-only account restricted to the selected database. Start with an explicit allowlist of business tables and review the generated files before copying them into the application:
     ```bash
     mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8:generate-code \
       "-Dcodegen.url=jdbc:mysql://localhost:3306/shop?nullCatalogMeansCurrent=true" \
       -Dcodegen.username=fastddd_codegen \
       "-Dcodegen.password=$DB_PASSWORD" \
       -Dcodegen.tablePrefix=t_ \
       -Dcodegen.tables=t_order_item,t_product
     ```
     ```powershell
     mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8:generate-code `
       "-Dcodegen.url=jdbc:mysql://localhost:3306/shop?nullCatalogMeansCurrent=true" `
       "-Dcodegen.username=fastddd_codegen" `
       "-Dcodegen.password=$env:DB_PASSWORD" `
       "-Dcodegen.tablePrefix=t_" `
       "-Dcodegen.tables=t_order_item,t_product"
     ```
     - `codegen.url`, `codegen.username`, `codegen.password` are mandatory. Quote the password flag and source its value from the local environment or secret manager. The expanded value reaches the Maven process arguments and may be visible to process inspection or logging even when the history holds only the variable name. Use a short-lived, scoped credential and keep its value out of generated commands shown to the user, reports and version control.
     - `codegen.driverClassName` is optional in plugin 1.0.8: the driver is chosen from the URL prefix among the bundled MySQL, PostgreSQL, Oracle and SQL Server drivers. Pass it only to override the choice (`com.mysql.cj.jdbc.Driver`, `org.postgresql.Driver`). No H2 driver is bundled, so an `jdbc:h2:` URL fails with `数据库驱动类未找到: org.h2.Driver` whether or not the class is named.
     - A database that cannot be reached, or a table named in `codegen.tables` that does not exist, fails the build with `无法连接数据库 (host=…, port=…, database=…): <reason>` or `以下表不存在于数据库 (…): <表名>；该数据库共 N 张表: …`.
     - **MySQL: keep the run inside one database.** Plugin 1.0.8 has no catalog or schema parameter and gives the driver none, which the MySQL driver reads as *every database the account can see*. With an account that sees other databases (a developer's `root` on a shared server), a run without `codegen.tables` generates code for their tables too, and a table named in `codegen.tables` that also exists in another database gets that table's columns merged into its PO — duplicated or foreign fields that do not compile. Append `nullCatalogMeansCurrent=true` to the JDBC URL (`?` as above, `&` when the URL already has parameters), or use an account restricted to that one database. PostgreSQL stays inside the database of the URL, but reads every schema of it — see the next point.
     - **PostgreSQL: every schema of the database is read.** Plugin 1.0.8 gives the driver no schema. `?currentSchema=` in the URL does not change that, and neither does an account without access to the other schemas. A table named in `codegen.tables` that exists in several schemas of the database becomes one class with the columns of all of them — foreign columns the table does not have, or the same field twice when a column name repeats, so the result does not compile or queries columns that are missing. Generate from such a database only when each listed name exists in one schema; otherwise copy that schema into an empty scratch database first and generate from there (`pg_dump -n <schema> --schema-only`, leaving out the `CREATE SCHEMA public` line that a dump of `public` contains, because PostgreSQL 15 and later create that schema themselves), or use Route A.
     - `codegen.tablePrefix` must equal `init.tablePrefix` (default `t_`). The generated `pom.xml` sets only `basePackage` (plus `modelType=RICH` and `enableCQRS=true` for RICH); without the prefix `t_order_item` becomes class `TOrderItem`. The prefix is stripped from class names only — it does not select tables.
     - `codegen.tables` — the business tables only. Without it every table the connection can see gets code, the `sys_*` tables included.
     - Optional: `codegen.overwrite=true` for disposable generated output, `codegen.language=en`, `codegen.idStrategy` (default `AUTO`; pass the project's strategy — `ASSIGN_ID` unless `init.idStrategy` was changed).
     - Output goes to `target/generated-sources/fastddd/backend/src/main/java/…` — not a source root. Move the wanted files under `src/main/java` (dropping the `backend/src/main/java` prefix), run `mvn compile`, and review them.
     - In a RICH project the pre-configured `modelType=RICH` + `enableCQRS=true` produce the CQRS shape — 14 files per table in flat packages: `domain` (`OrderItem`, `OrderItemCreatedEvent`), `application` (`OrderItemApplicationService`, `command/`, `query/`, `handler/`, and `controller/` with a `CommandController` and a `QueryController` under `/api/orderitem`), `infrastructure/persistence` (`OrderItemPO`, `OrderItemBaseMapper`, the MapStruct `OrderItemMapper`, the `OrderItemRepository` interface and its implementation). That is a different layout from the per-context packages — do not mix both for one aggregate.
   - To read the schema without generating code, `generate-doc` (same plugin) writes one database document plus one file per table, as `.md` and `.html`, to `target/fastdoc`. Use the same database-scoped read-only account and credential-handling rules. Pass the JDBC driver only to override the one chosen from the URL prefix: `mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.8:generate-doc -Dfastdoc.url=… -Dfastdoc.username=… -Dfastdoc.password=…` (`-Dfastdoc.format=markdown|html|both`; `md` is rejected with `不支持的输出格式: md，支持的格式: markdown, html, both`). A database that cannot be reached fails the build. Limits of plugin 1.0.8:
     - Tables whose name starts with `sys`, `user_`, `all_`, `system`, `mysql`, `pg_`, `dba_`, `information_schema` or `performance_schema` are skipped without a message — the project's own `sys_*` tables never appear, and neither does a business table with such a prefix. `-Dfastdoc.includeSystemTables=true` and `-Dfastdoc.tablePattern=…` are accepted but change nothing: there is no switch that gets those tables in, so take their structure from `init-data.sql` or a database client.
     - On MySQL only the database named in `fastdoc.url` is documented. On PostgreSQL it reads every schema of the database: a table that exists in several schemas becomes one document with the columns of both.
