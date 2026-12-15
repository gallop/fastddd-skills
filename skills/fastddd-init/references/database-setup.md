# Database setup and schema-based generation

## Select the database path before executing SQL

Resolve the effective datasource using the active profile and environment overrides. The scaffold stores datasource settings in both `application.yml` and `application-dev.yml`. The latter wins under the default `dev` profile. Use environment variables for production credentials.

| Database state | Workflow |
|---|---|
| Fresh database dedicated to the new project | Review the SQL below, configure the datasource, and apply the generated script and seeds if the requested features require them (one column to change on PostgreSQL). |
| Existing database or schema | Inspect table definitions, constraints, migration history, and existing system rows using read-only access. Preserve existing users, roles, grants, menus, and audit history. Use the project's migration mechanism for any approved change, with a preflight and a rollback or recovery plan. |
| Initialization stopped partway | Identify what the client committed before the error. Inspect the existing objects and match seed rows by their unique business keys. Prepare a targeted migration for the missing objects and rows, using the IDs already assigned when linking grants and menus. Verify row counts and relationships before and after execution. |

The script of Tooling 1.0.9 can be run again on MySQL, PostgreSQL and H2: tables and indexes are created only when missing, and seed rows are inserted only when absent (run: applied twice to fresh databases of PostgreSQL 17.5 and MySQL 8.0.37 and three times to one H2 2.3.232 database; applied at every start of a packaged H2 project). A run that stops partway therefore needs no replay of what was committed. Inspect the current database and migration history all the same, and use the targeted migration workflow above for whatever is missing.

For a disposable, dedicated development environment, a confirmed and authorized reset can start with a separate fresh database and the generated script. If anything must be preserved or the target's state is uncertain, use the targeted migration workflow above.

Apply the full `init-data.sql` only to a confirmed fresh database for this project. Scope an approved retry to missing or explicitly corrected objects. An initialization request that creates project files does not authorize writing to an existing, shared or production database.

## Fresh database setup

`src/main/resources/init-data.sql` creates seven system tables (`sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_audit_log`, `sys_menu`) and one sample business table per context, named `init.tablePrefix` + the context name in snake_case (`t_order_item`), with the columns the generated POs start from: `id`, `name`, `status`, `deleted`, `create_time`, `update_time`, `create_user`, `update_user`. It is written for `init.databaseType`, so use the one of the right dialect. It seeds an `ADMIN` role, system permission codes, and menus, and creates no users. The scaffold applies it itself in one case only: a project generated for H2 runs it at every start of its in-memory database (`schema.sql` before it when the project has contexts). On MySQL and PostgreSQL nothing runs it: apply it to the project's database before the first login or business call; until the business tables exist, business endpoints answer 500. For local login, provision a development user with a BCrypt password hash and grant the role required for the intended smoke test.

- **MySQL 8.0**: the script runs as shipped and can be run again (its seeds end with `ON DUPLICATE KEY UPDATE`); audit rows are stored. Run: MySQL 8.0.37, applied twice.
- **PostgreSQL 17**: the tables and seeds run as shipped and the script can be run again (its indexes are separate `CREATE INDEX IF NOT EXISTS` statements, its seeds `INSERT … SELECT … WHERE NOT EXISTS`). One change is needed for audit logging: the script still declares `sys_audit_log.success` as `SMALLINT`, and Framework 1.1.4 writes a boolean, so every audit row is refused with `审计日志入库失败，fallback到日志输出`. Make it `success BOOLEAN DEFAULT TRUE` before running the script (run: PostgreSQL 17.5 — the script was applied twice; with the change the login's audit row was stored, without it every row was refused).
- **H2**: the script runs as generated — in the `dev` profile at the start of a packaged H2 project, with the business tables from `schema.sql` beside it, and in the integration test's own in-memory database. No URL mode and no index rename are needed.
- **Audit DDL**: `method` is `VARCHAR(200)` as generated, which fits the `SimpleClassName.methodName` the framework writes; `success` is the one column to change on PostgreSQL (above). An incompatible table produces `审计日志入库失败，fallback到日志输出` while the business request continues. For a live table, inspect types, existing data and dependencies and adjust through the agreed migration process. See the [audit pattern](../../fastddd-development/references/domain-and-implementation.md#auditing-the-frameworks-auditlog-or-a-project-level-audited) for example amendments.

The sample business tables are placeholders with the sample columns of the generated POs: the business endpoints work once they exist (run: a list and a create on `/api/afterSales` answered 200 on MySQL 8.0.37 and H2) and answer 500 while they do not. Replace them with the real table structure before real fields go into the code. Confirm that the selected database, schema and account are the intended ones before applying writes.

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
     mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:generate-code \
       "-Dcodegen.url=jdbc:mysql://localhost:3306/shop" \
       -Dcodegen.username=fastddd_codegen \
       "-Dcodegen.password=$DB_PASSWORD" \
       -Dcodegen.tablePrefix=t_ \
       -Dcodegen.tables=t_order_item,t_product
     ```
     ```powershell
     mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:generate-code `
       "-Dcodegen.url=jdbc:mysql://localhost:3306/shop" `
       "-Dcodegen.username=fastddd_codegen" `
       "-Dcodegen.password=$env:DB_PASSWORD" `
       "-Dcodegen.tablePrefix=t_" `
       "-Dcodegen.tables=t_order_item,t_product"
     ```
     - `codegen.url`, `codegen.username`, `codegen.password` are mandatory. Quote the password flag and source its value from the local environment or secret manager. The expanded value reaches the Maven process arguments and may be visible to process inspection or logging even when the history holds only the variable name. Use a short-lived, scoped credential and keep its value out of generated commands shown to the user, reports and version control.
     - `codegen.driverClassName` is optional in plugin 1.0.9: the driver is chosen from the URL prefix among the bundled MySQL, PostgreSQL, Oracle and SQL Server drivers. Pass it only to override the choice (`com.mysql.cj.jdbc.Driver`, `org.postgresql.Driver`). No H2 driver is bundled, so an `jdbc:h2:` URL fails with `数据库驱动类未找到: org.h2.Driver` whether or not the class is named. For SQL Server the URL needs `databaseName` and `encrypt=false` or `trustServerCertificate=true` (read in the plugin's 1.0.9 release notes; not run)
     - A database that cannot be reached, or a table named in `codegen.tables` that does not exist, fails the build with `无法连接数据库 (host=…, port=…, database=…): <reason>` or `以下表不存在于数据库 (…): <表名>；该数据库共 N 张表: …`.
     - **MySQL: name the database in the URL.** Plugin 1.0.9 reads the tables of the database the JDBC URL names (run: with two databases holding a same-named table, only the URL's database was read and the PO carried that table's columns alone). A URL without a database name is not restricted: it reads every database the account can see, and a table that exists in several of them becomes one class with the columns of all — duplicated or foreign fields that do not compile. `nullCatalogMeansCurrent=true` is no longer needed.
     - **PostgreSQL: every schema of the database is read.** Plugin 1.0.9 gives the driver no schema. `?currentSchema=` in the URL does not change that, and neither does an account without access to the other schemas. A table named in `codegen.tables` that exists in several schemas of the database becomes one class with the columns of all of them — foreign columns the table does not have, or the same field twice when a column name repeats, so the result does not compile or queries columns that are missing. Generate from such a database only when each listed name exists in one schema; otherwise copy that schema into an empty scratch database first and generate from there (`pg_dump -n <schema> --schema-only`, leaving out the `CREATE SCHEMA public` line that a dump of `public` contains, because PostgreSQL 15 and later create that schema themselves), or use Route A.
     - `codegen.tablePrefix` must equal `init.tablePrefix` (default `t_`). The generated `pom.xml` sets only `basePackage` (plus `modelType=RICH` and `enableCQRS=true` for RICH); without the prefix `t_order_item` becomes class `TOrderItem`. The prefix is stripped from class names only — it does not select tables.
     - `codegen.tables` — the business tables only. Without it every table of the database in the URL gets code, the project's own `sys_*` tables included; tables of system catalogs and schemas are skipped.
     - Optional: `codegen.overwrite=true` for disposable generated output, `codegen.language=en`, `codegen.idStrategy` (default `AUTO`; pass the project's strategy — `ASSIGN_ID` unless `init.idStrategy` was changed).
     - Output goes to `target/generated-sources/fastddd/backend/src/main/java/…` — not a source root. Move the wanted files under `src/main/java` (dropping the `backend/src/main/java` prefix), run `mvn compile`, and review them.
     - In a RICH project the pre-configured `modelType=RICH` + `enableCQRS=true` produce the CQRS shape — 14 files per table in flat packages: `domain` (`OrderItem`, `OrderItemCreatedEvent`), `application` (`OrderItemApplicationService`, `command/`, `query/`, `handler/`, and `controller/` with a `CommandController` and a `QueryController` under `/api/orderitem`), `infrastructure/persistence` (`OrderItemPO`, `OrderItemBaseMapper`, the MapStruct `OrderItemMapper`, the `OrderItemRepository` interface and its implementation). That is a different layout from the per-context packages — do not mix both for one aggregate.
   - To read the schema without generating code, `generate-doc` (same plugin) writes one database document plus one file per table, as `.md` and `.html`, to `target/fastdoc`. Use the same database-scoped read-only account and credential-handling rules. Pass the JDBC driver only to override the one chosen from the URL prefix: `mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:generate-doc -Dfastdoc.url=… -Dfastdoc.username=… -Dfastdoc.password=…` (`-Dfastdoc.format=markdown|html|both`; `md` is rejected with `不支持的输出格式: md，支持的格式: markdown, html, both`). A database that cannot be reached fails the build. In plugin 1.0.9:
     - Only the database named in `fastdoc.url` is documented, as with `generate-code`. System tables are recognised by where they live — MySQL's system catalogs, PostgreSQL's `pg_catalog` and the other system schemas — not by their name, so the project's own `sys_*` tables and any business table with such a prefix are written (run). Tables of system catalogs and schemas are left out unless `-Dfastdoc.includeSystemTables=true` is given.
     - `-Dfastdoc.tablePattern=…` keeps only the tables whose name matches: JDBC wildcards (`%` any number of characters, `_` one), several patterns separated by commas (run: `t_order%`). A run that finds no table prints the warning `没有可生成文档的表 (host=…, port=…, database=…)` — no business table in that database, or no name matching the pattern — and still succeeds.
     - On PostgreSQL it reads every schema of the database: a table that exists in several schemas gets one document, with the columns of one of them (run: `alpha.t_order_item` and `beta.t_order_item` gave one file that listed only `beta`'s column) — document one schema at a time, as with `generate-code`.
