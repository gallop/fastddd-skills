# Module selection (for Phase 4)

> Checked on Framework 1.1.4 + Tooling 1.0.9. The switch column is what `init-project` 1.0.9 offers; the descriptions come from the public module list of the Framework (`README.md`, `docs/FASTDDD_REFERENCE.md`) at tag v1.1.4 and from the `fastddd-init` skill. The five switched modules were run — generated with the switch on, the dependencies resolve and the application starts. The identity, AI and analyzer modules have no switch; they were read, and were run once as a dependency added by hand on a project generated with Tooling 1.0.8.

## Module catalog and decision matrix

| Module | Switch | Provides | Enable when (choose it if…) | When not enabled |
|---|---|---|---|---|
| `fast-ddd-model` / `fast-ddd-web` / `fast-ddd-crud` | always generated | BasePO, Repository and CRUD infrastructure, controller base classes, unified response, global exception handling | Always present — no decision | — |
| `fast-ddd-application` | generated for `modelType=RICH` | Command, Query and Handler contracts | Follows the model decision (Phase 3). The scaffold's RICH shape is the plain Controller + Service + Repository trio; the Command / Query shape comes from `generate-code` with `enableCQRS=true` | ANEMIC project |
| `fast-ddd-security-starter` | `init.enableSecurity` | JWT authentication + CORS + audit logging + multi-end channels | The system needs login, or serves several ends (back office / customer / merchant) | No authentication capability; the project brings its own Spring Security configuration |
| `fast-ddd-event` | `init.enableEvent` | Domain events: synchronous, asynchronous, transactional Outbox | State changes have to reach other contexts decoupled, or with eventual consistency | Contexts can only call each other synchronously — in one transaction, through the domain layer |
| `fast-ddd-cache` | `init.enableCache` | Two-level cache: Caffeine (L1) + Redis (L2) | Read-heavy, write-light hot data (dictionaries, configuration, top lists) | No cache |
| `fast-ddd-search` | `init.enableSearch` | Full-text search with two back ends: SQL (LIKE / FULLTEXT) and Meilisearch | Keyword search is a requirement | No search |
| `fast-ddd-monitor` | `init.enableMonitor` | SQL performance monitoring + Prometheus metrics | Production needs slow-query observability | No SQL observability, and no `/actuator/health` — liveness is checked on the documentation pages (the gates of the template), so the health address is no reason to enable the module |
| `fast-ddd-identity-*` (core / reference-pg / spring-boot-starter / feishu) | none — an addition to the POM | Enterprise identity: directory sync, login, stable principals, local sessions; an optional subsystem that runs inside the host | Users come from an enterprise identity provider and the system adopts the shipped adapters (Feishu; PostgreSQL as the reference storage) | Identity stays off — but the starter brings Spring Security along (see below) |
| `fast-ddd-ai-spring-boot-starter` | none — an addition to the POM | Spring AI integration (**Incubating**) | Only when the system itself is an AI application | Not loaded |
| `fast-ddd-analyzer-spring-boot-starter` | none — an addition to the POM | Data-structure analysis: table relationships, aggregate detection (**Incubating**) | Only when the user asks for it | Not loaded |

Four things the table does not show:

- **`fast-ddd-starter` is not a scaffold module.** The all-in-one starter also brings Druid as its connection pool (read from its POM at tag v1.1.4). The generated POM lists the core modules one by one; a design does not add `fast-ddd-starter` on top of them.
- **A module without a switch changes no generated file.** It is a line in the document's list of POM additions, and its configuration belongs in the configuration baseline (Phase 8). Added by hand with default configuration, all three resolve and the application starts (run on Framework 1.1.4).
- **AI and analyzer switch on by presence.** Both starters are active as soon as they are on the class path — the log says so at startup — through `fastddd.ai.enabled` and `fastddd.analyzer.enabled`, both on by default. The AI starter leaves the model dependency to the project: `spring-ai-starter-model-openai` is optional in it.
- **The identity starter brings Spring Security with it.** Its POM declares `spring-security-config` and `spring-security-web`; the FastDDD security starter is only optional in it. Added to a scaffold generated without security, Spring Boot's default chain secures every address and nothing can log in — every probe answered 401 (run on Framework 1.1.4). A design that adopts identity therefore turns security on in the same command (`init.enableSecurity=true`); on top of such a scaffold the starter changes nothing while `fastddd.identity.enabled` is off (run). The enabled state — login mode, directory source, schema migrations — was read, not run.

## Cost of enablement (record alongside each decision)

- **security**: the project must implement the two identity and permission SPIs — the scaffold generates two skeletons with TODOs (`AppIdentityService`, `AppPermissionService`). `JWT_SECRET` comes from an environment variable. `permit-all-paths` is maintained item by item. Local password login needs the two login templates and the `sys_*` system tables — seven in `init-data.sql` (the `fastddd-init` skill's `database-setup.md`), five of them read by the templates (the `fastddd-development` skill's `local-rbac-login.md`)
- **event**: `local` mode (the default) publishes in process and needs no table. `outbox` mode needs the `outbox_events` table — its DDL ships in the `fast-ddd-event` jar under `sql/` — and a connection pool, which the generated POM already brings through `spring-boot-starter-jdbc`. An event module in a non-web consumer passes along no pool and needs its own `ObjectMapper` (read from the Framework reference). The `rocketmq` transport additionally needs `rocketmq-spring-boot-starter`, optional in `fast-ddd-event` — a POM addition with its own version, because the generated POM sets no RocketMQ version property (read at tag v1.1.4; the transport was not run)
- **cache**: local as generated; Redis as the second level takes a client dependency plus configuration
- **search**: SQL-backed as generated; Meilisearch takes a client dependency, a Meilisearch deployment and its address
- **monitor**: the threshold under `fastddd.monitor.sql` (`slow-query-threshold`: milliseconds, 1000 as generated — read at tag v1.1.4). With the module on, the actuator exposes `health` over HTTP as generated (`/actuator` lists `self`, `health` and `health-path` — run). The Prometheus endpoint is not exposed until `management.endpoints.web.exposure.include` names it, and with security on it also has to be reachable — the public list has `/actuator/health` and `/actuator/info` only. Whatever scrapes the metrics is set up on the operations side
- **identity**: opt-in through `fastddd.identity.enabled` (default off) plus the mode and feature switches (`fastddd.identity.login.mode`, `fastddd.identity.worker`, `fastddd.identity.directory.*`, `fastddd.identity.admin.enabled`). With the reference PostgreSQL adapter the host owns the schema migrations. The support boundary is fixed in the Framework's `docs/architecture/adr/ADR-008-identity-positioning-and-support-boundary.md`: an optional subsystem that runs inside the host; PostgreSQL is the only reference platform and other databases are a non-goal; the Framework is responsible for its reference implementations, and an implementation of the host's own is the host's responsibility. The design records these decisions; the implementation is in the Framework's `docs/security/INTEGRATION_GUIDE.md`

## Typical combinations

Starting points for the decision table — the criteria above decide, not the shape:

| Project shape | Switches on |
|---|---|
| Pure back-office management (ANEMIC CRUD) | `enableSecurity` |
| Core business system (RICH contexts) | `enableSecurity`, `enableEvent` |
| Full enterprise system | `enableSecurity`, `enableEvent`, `enableCache`, `enableSearch`, `enableMonitor` |
| Unauthenticated internal tool | none |

## Output specifications

1. **Decision table**: | Module | enabled? | switch or POM addition | rationale (one sentence) | cost of enabling confirmed |
2. **Additions to the generated POM**, each with its reason: a driver or pool the scaffold does not bring, the client of an external system, an identity or Incubating module. No full POM — the generated one is the base ([baseline](baseline.md))
3. Incubating modules (ai / analyzer) are not selected by default; when the user explicitly requests one, mark it in the design document as "experimental capability; major-incompatible-change risk accepted"
