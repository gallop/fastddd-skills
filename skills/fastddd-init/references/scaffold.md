# Scaffold commands, parameters and output

Verified baseline: Tooling 1.0.9 and Framework 1.1.4. See the [initialization workflow](../SKILL.md) for when to run these commands.

## Commands

Replace the sample values with the current request's values. Supply `init.groupId`, `init.artifactId` and `init.package` independently whenever the corresponding values were given, including when `groupId` and the Java package are identical.

```bash
# Minimal — ANEMIC + MySQL, all optional modules off
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:init-project "-Dinit.fastdddVersion=1.1.4" "-Dinit.fastdddToolingVersion=1.0.9"

# RICH + PostgreSQL + Event + Security + two bounded contexts
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:init-project \
  -Dinit.groupId=com.example \
  -Dinit.artifactId=shop \
  -Dinit.package=com.example.shop \
  -Dinit.modelType=RICH \
  -Dinit.databaseType=postgresql \
  -Dinit.enableEvent=true \
  -Dinit.enableSecurity=true \
  -Dinit.contexts=order_item,product \
  -Dinit.fastdddVersion=1.1.4 \
  -Dinit.fastdddToolingVersion=1.0.9
```

Run it from the chosen parent directory. The project is created in `<current dir>/<artifactId>` (or `<init.outputDir>/<artifactId>`). The target project directory must be absent. If it exists, inspect it and either use the existing project or select a different target.

PowerShell — every `-D` argument must be quoted, or PowerShell splits it (`-Dinit .groupId=…`); continuation is a backtick:

```powershell
mvn io.github.gallop.fastddd:fastddd-maven-plugin:1.0.9:init-project `
  "-Dinit.groupId=com.example" `
  "-Dinit.artifactId=shop" `
  "-Dinit.package=com.example.shop" `
  "-Dinit.modelType=RICH" `
  "-Dinit.databaseType=postgresql" `
  "-Dinit.enableEvent=true" `
  "-Dinit.enableSecurity=true" `
  "-Dinit.contexts=order_item,product" `
  "-Dinit.fastdddVersion=1.1.4" `
  "-Dinit.fastdddToolingVersion=1.0.9"
```

## Parameters

| Parameter | Default | Notes |
|---|---|---|
| `init.groupId` | `com.gallop.project` | |
| `init.artifactId` | `my-app` | Also the project directory name, the startup class name (`my-app` → `MyApp.java`), `spring.application.name` and the database name in the datasource URL. The startup class must not share its name with any class a context generates — `<Context>`, `<Context>Repository`, `<Context>Status`, `<Context>CreatedEvent`, `<Context>Service`, `<Context>PO`, `<Context>Mapper`, `<Context>Converter`, `<Context>RepositoryImpl`, `<Context>Controller`, `<Context>Response`; `order-item-service` with the context `order_item` fails the build |
| `init.version` | `1.0.0` | |
| `init.package` | `com.gallop.project` | Base package; falls back to `groupId` when blank |
| `init.modelType` | `ANEMIC` | `ANEMIC` or `RICH` |
| `init.databaseType` | `mysql` | `mysql`, `postgresql` or `h2` |
| `init.idStrategy` | `ASSIGN_ID` | MyBatis-Plus id type rendered into the config: `ASSIGN_ID` snowflake, `AUTO` auto-increment, `INPUT`, `NONE`. Case and surrounding blanks do not matter (`auto` renders as `AUTO`); any other value fails the build before anything is generated |
| `init.enableSecurity` | `false` | Adds the security starter, JWT config and two skeletons: `AppIdentityService` and `AppPermissionService` |
| `init.enableCache` | `false` | Cache module (local cache by default) |
| `init.enableEvent` | `false` | Event module, a `XxxCreatedEvent` per context, publishing in `RepositoryImpl.save()` |
| `init.enableSearch` | `false` | Search module |
| `init.enableMonitor` | `false` | Monitor module |
| `init.contexts` | none | Comma-separated context names — **RICH only** |
| `init.tablePrefix` | `t_` | Prefix of the generated `@TableName` values and of the sample business tables in `init-data.sql` |
| `init.language` | `zh` | `zh` or `en`: language of generated comments, README, Swagger text, messages, config comments and seed display names. Console output of the plugin itself is always Chinese |
| `init.fastdddVersion` | `1.1.4` | Framework version pinned in the generated `pom.xml` |
| `init.fastdddToolingVersion` | `1.0.9` | Plugin version declared in the generated `pom.xml` for `generate-code` |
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

- **Names**: lowercase `snake_case` Java identifiers, one generated starter aggregate per entry — convert the user's wording to that form yourself. The plugin rejects only names that are not Java identifiers and silently mangles the rest: `orderItem` becomes class `Orderitem` in package `orderitem`, `ORDER_ITEM` becomes table `t_o_r_d_e_r__i_t_e_m`. Java reserved words pass as identifiers: `class`, `return`, `interface`, `int`, `null`, `true`, `enum` and `void` are accepted, and the project then fails to compile on the `package` line of every file of that context — rename such a context (`school_class`, `sales_return`). Two names that differ only in case (`OrderItem`, `Orderitem`) are rejected as duplicates as well: their package names would differ only in case, which Windows and macOS file systems cannot tell apart.
- Each context name given to the generator produces one starter aggregate. Use the business boundaries already chosen for the project. A generated aggregate or a database table represents a starter mapping; a real bounded context may own multiple aggregates and tables.
- **What a name produces** (example `order_item` under `com.example.shop`):

  | Artifact | Value |
  |---|---|
  | Package | `com.example.shop.orderItem` — the sub-package is camelCase |
  | Classes | `OrderItem`, `OrderItemRepository`, `OrderItemService`, `OrderItemController`, `OrderItemPO`, … |
  | Table | `t_order_item` (`init.tablePrefix` + context name) |
  | Endpoint | `/api/orderItems` — the resource name is the aggregate's variable name plus `s`; a name that already ends in `s` gets no second one (`after_sales` → `/api/afterSales`) |

- **Messages the plugin prints** — translate them for the user:
  - `无效的 context 名称: 'user-profile'。必须是合法 Java 标识符。` — the name is not a Java identifier
  - `重复的 context 名称: 'Order'。请检查 -Dinit.contexts 参数。` — two names give the same class name (`order,Order`, `order_item,orderItem`)
  - `contexts 参数需要 modelType=RICH。ANEMIC 模型不支持限界上下文生成。`
  - `目标目录已存在: <path>` / `请删除该目录或使用不同的 artifactId` — the target directory already exists
  - `重复的 context 名称: 'Orderitem'。请检查 -Dinit.contexts 参数。它和 'OrderItem' 只差大小写，…` — two names differ only in case
  - `init.idStrategy 必须是 AUTO, ASSIGN_ID, INPUT, NONE（不区分大小写）。当前值: '…'` — `init.idStrategy` outside the four values
  - `启动类的名字不能与上下文生成的类同名：artifactId '…' 的启动类叫 …，context '…' 生成的 … 与它同名。…` — the startup class shares its name with a class a context generates: change `init.artifactId` or the context name

- **Plan the dependency direction before generating.** Context A may use context B's `domain` layer only (Repository interface + aggregate root) — never its `application`, `interfaces` or `infrastructure` packages — and dependencies must be acyclic. Usually one core context is depended on by the others:
  ```
  product (core) ← order_item ← delivery
  ```
  ✗ `order_item → product → order_item` (cycle)  ✗ `delivery` importing `order_item.application.OrderItemService` (cross-layer)

## Verify the generated project

Verify these artifacts against the values selected before executing the scaffold command.

| Requested value | Evidence |
| --- | --- |
| `groupId`, `artifactId` and version pins | The top-level Maven coordinates and the `fastddd.version` and `fastddd-tooling.version` properties in the generated `pom.xml`. |
| Java base package and output | The generated directory and the startup class's path and `package` declaration. |
| Model and contexts | The generated Java model. For each requested RICH starter context, check its package and its `domain`, `application`, `infrastructure` and `interfaces` directories. |
| Database and modules | The JDBC URL in the effective scaffold profile and the corresponding dependencies or configuration for requested module settings. The `dev` configuration overrides the base datasource. |

Resolve discrepancies before applying capability changes or reporting the scaffold as verified. Keep the actual values for the handoff.

## What gets generated

**Base files (always, 9)**: `pom.xml`, `README.md`, `Dockerfile`, `.gitignore`, `init-data.sql`, `application.yml`, `application-dev.yml`, `application-prod.yml`, and the startup class named after the artifactId (`shop` → `Shop.java`). A project generated for H2 with at least one context has a tenth, `schema.sql`; its `application.yml` lists it before `init-data.sql` under `spring.sql.init.schema-locations`, so the `dev` profile creates the business and system tables at startup. With `init.enableSecurity=true` add `security/AppIdentityService.java` and `security/AppPermissionService.java` (11). Both compile and the application starts with them; the identity skeleton throws `UnsupportedOperationException` from its two methods and the permission skeleton returns empty lists, so every login answers `认证失败` until `AppIdentityService` is implemented — see [Security: `init.enableSecurity=true`](post-generation.md#security-initenablesecuritytrue).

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

Every context starts from the **sample fields `name` and `status`** (`create(String name)`, `restore(Long id, String name, String status)`). `init-data.sql` holds a matching sample table per context — `id`, `name`, `status`, `deleted`, `create_time`, `update_time`, `create_user`, `update_user` — so the endpoints work once the script has run; replace both with the real fields. They are placeholders to replace — the `TODO` markers show where. The Controller's inner `CreateOrderItemRequest(String name)` record and the `OrderItemStatus` enum carry the same sample fields and change with them.

Worth knowing in the generated files:

- **Startup class**: `@SpringBootApplication` + `@MapperScan` + `@EnableApiResponseWrapper`. That last annotation is deprecated and inert (it makes the first `mvn compile` print a deprecation note) — the only switch for the wrapper is `fastddd.web.response-wrapper.enabled`; the annotation may stay or be deleted. RICH scans the whole base package filtered by `annotationClass = Mapper.class`; ANEMIC scans `<package>.mapper`. Keep the filter — it stops MyBatis from proxying the domain-layer Repository interfaces.
- **`RepositoryImpl.save()`** back-fills the id with `((Number) po.getId()).longValue()` and treats an update of 0 rows as a concurrent-update conflict. Keep both when editing; a raw `(Long)` cast can fail at runtime.
- **`pom.xml`**: `fast-ddd-model/web/crud` (+ `fast-ddd-application`, MapStruct for RICH) and the module starters referenced through `${fastddd.version}`, one dependency per enabled module, and the `fastddd-maven-plugin` referenced through `${fastddd-tooling.version}` and pre-configured for `generate-code` (`basePackage`; RICH also sets `modelType=RICH` and `enableCQRS=true`; `tables` and `tablePrefix` are not set). Change a version by editing the two properties at the top.
- **Console lines that need no action**: `RICH 模型自动启用 CQRS 模式` on every RICH run — only the `generate-code` configuration gets `enableCQRS=true`; the scaffold itself is the plain Controller + Service + Repository trio. With security: `Security SPI 骨架生成完成 (AppIdentityService + AppPermissionService，TODO 模式，完整 RBAC 请通过 Studio 生成)` — the skeletons compile as generated; FastDDD Studio is a separate design tool and is not required (the [login prerequisites](post-generation.md#security-initenablesecuritytrue) are).
- **Config**: port 8080, profile `dev` active, springdoc and knife4j for the API documentation — both pages list the endpoints as generated, security on or off ([addresses and switches](api-documentation.md)). The datasource sits in **both** `application.yml` and `application-dev.yml` — the `dev` file wins under the default profile, so edit it and keep `application.yml` in sync. Defaults by `init.databaseType`: `mysql` → `jdbc:mysql://localhost:3306/<artifactId>?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai` (user `root`; the time zone is hard-coded); `postgresql` → `jdbc:postgresql://localhost:5432/<artifactId>` (user `postgres`); `h2` → in-memory `jdbc:h2:mem:testdb` (user `sa`, empty password, H2 console on). For `h2` with at least one context, the generated `application.yml` also runs `schema.sql` and `init-data.sql` there at startup (Spring Boot's default `spring.sql.init.mode=embedded`). `application-prod.yml` only tunes the pool and logging and turns API docs off — it does not contain the datasource.
- **`README.md`**: quick start and configuration notes. Its "generate code" section shows the `generate-code` RICH layout (flat layer packages), which differs from the per-context layout above. Its step "建业务表" ("Create the business tables" in the English scaffold) names the sample business tables and says how they are created.
