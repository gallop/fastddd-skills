# Optional capability evaluation and configuration baseline (for Phase 7/8)

> Sources: the Framework's `docs/FASTDDD_REFERENCE.md` and the modules' sources at tag v1.1.4, and the configuration of a project generated with `init-project` 1.0.9 (security, cache, event and monitor on). How the modules behave at run time is in the `fastddd-init` skill's [post-generation reference](../../fastddd-init/references/post-generation.md); how they are used in code — the cache annotations and `CacheService`, `SearchService`, `EventPublisher` — is in the Framework's `docs/FASTDDD_REFERENCE.md`. This file keeps the decisions.

## 1. Capability enablement evaluation (Phase 7, per capability)

| Capability | Enable criterion (only when met) | What the design decides |
|---|---|---|
| cache | Read-heavy, write-light hot data exists | Local as generated (`fastddd.cache.local`: `max-size` 1000, `expire-after-write` 30m). Redis as the second level: `fastddd.cache.redis.enabled: true`, a client dependency and its connection configuration |
| event | Cross-context decoupling / cross-aggregate eventual consistency | The mode. `local` is the default: publishes in process, needs no table. `outbox` (`fastddd.event.mode: outbox`) needs the `outbox_events` table — its DDL is in the `fast-ddd-event` jar under `sql/` — and delivers at least once, so handlers are idempotent. The `rocketmq` transport (`fastddd.event.outbox.transport`) needs a message-queue installation and the optional RocketMQ client dependency ([module selection](module-selection.md)) |
| search | Keyword search is a requirement | The back end, `fastddd.search.backend`: `sql` (as generated, with `fastddd.search.enabled: true` and `sql.full-text-enabled: auto`), `meilisearch` (needs the SDK dependency, an instance and its configuration) or `disabled` |
| monitor | Production needs slow-query observability | The threshold under `fastddd.monitor.sql` (`slow-query-threshold`: milliseconds, 1000 as generated). Prometheus metrics are not exposed over HTTP as generated — `management.endpoints.web.exposure.include` is a change the design lists, together with what scrapes the metrics |

Three facts from the published skills decide whether `local` mode is enough for a scenario: in `local` mode a listener typed on the concrete event class is never called, and a listener may run before the write commits; in `outbox` mode an event raised before the aggregate id is assigned is rejected (the `fastddd-development` skill: [Domain events](../../fastddd-development/references/domain-and-implementation.md#domain-events); the `fastddd-init` skill's [post-generation reference](../../fastddd-init/references/post-generation.md)).

**Anti-pattern**: a disabled capability must not keep connection configuration. A Meilisearch address with search off is a startup failure waiting to happen; Redis addresses written while only the local cache is in use turn into a hidden dependency once the second level is switched on.

## 2. The two default-off opt-in switches (Phase 8 must decide explicitly)

The generated `application.yml` contains neither key. Both are off by default, and nothing reports that.

| Switch | Default | Effect when on | Consequence when off |
|---|---|---|---|
| `fastddd.web.response-wrapper.enabled` | **off** | Controller methods that return a bare object, collection, Map, number or String are wrapped into the `ApiResponse` envelope. Never wrapped: `ApiResponse` / `ResponseEntity` / `Result` returns, `byte[]`, `void`, the API documentation endpoints | Nothing visible at first — the generated Controllers wrap explicitly with `ApiResponse.success(...)`. The switch matters for code that returns bare objects |
| `fastddd.jackson.enabled` (with `long-to-string`) | **off** | Long → String, the envelope's own `timestamp` included; sets the date-time format (`yyyy-MM-dd HH:mm:ss` by default) | 19-digit snowflake ids lose precision in browser `JSON.parse` |

**Neither switch shows on the bare scaffold**: its Controllers wrap explicitly, and with the security module on every business endpoint answers 401 before login works — the 401 body is the same with the switch on and off (run on Framework 1.1.4). Their verification belongs to the gates after implementation. Where the keys go, and what is not wrapped: the `fastddd-init` skill's [Opt-in response switches](../../fastddd-init/references/post-generation.md#opt-in-response-switches).

## 3. Configuration baseline (Phase 8): changes to the generated files

The generated configuration is the base — three files:

- **`application.yml`**: port 8080, `spring.profiles.active: dev`, the datasource with literal values (`jdbc:postgresql://localhost:5432/<artifactId>`, `postgres`, `your_password` for `postgresql`; a `mysql` URL with `serverTimezone=Asia/Shanghai`, `root` and the same password placeholder), MyBatis-Plus (`id-type` from `init.idStrategy`, logic delete on `deleted`), springdoc, a block under `fastddd:` for each enabled module that has configuration — security, cache, search and monitor; the event module writes none — and no `fastddd:` key at all when every switch is off, logging levels; for `h2` with at least one context also `spring.sql.init.schema-locations` with `schema.sql` and `init-data.sql`, which the `dev` profile runs at startup
- **`application-dev.yml`**: the datasource once more — this file wins under the default profile —, DEBUG logging, documentation on
- **`application-prod.yml`**: pool sizes, logging to a file, documentation off

The design is a table of **changes**, not a replacement: | file | key | generated value | designed value | reason |. It covers:

1. **Secrets and the datasource through the environment.** The generated files hold literals. Spring maps `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_PROFILES_ACTIVE` and `JWT_SECRET` onto the properties, whatever the profile files say. The design lists the variables of each environment in a `.env.example` with empty values, and decides whether the literals in the dev file stay for local development or become placeholders
2. **The active profile.** `dev` is active as generated. A deployment does not run with DEBUG logging and the documentation pages on
3. **CORS.** It comes with the security module only — read from the security starter at tag v1.1.4. With that module on, the generated keys are `fastddd.security.cors.enabled`, `allowed-origins` (`http://localhost:3000` and `http://localhost:5173`), `allowed-methods` and `max-age`: write the real origins and methods as YAML list items — the Framework's reference lists a comma-separated string for `allowed-methods` as a pitfall (read; the binding was not run). One key is not written as generated: `fastddd.security.cors.dev-disable-cors` is `true` by default, and under the `dev` and `development` profiles it switches CORS off, so a front end on another origin in local development needs it set to `false` (read; not run). Without that module the scaffold has no CORS configuration, and a browser front end on another origin is blocked: the design says what replaces it — the project's own CORS configuration, or the front end served from the same origin
4. **The two opt-in switches** of section 2
5. **The public list**, when security is on: one complete list under `fastddd.security.http.permit-all-paths`. The key replaces the framework's default list as a whole — an entry left out answers 401 afterwards ([data, ID and security](data-id-security.md))
6. **The keys of the enabled modules**: copy them from the generated file, do not hand-type them. Three spellings fail silently: `security.permit-all-paths` (the `http:` level is missing), `cache.local.maximum-size` (it is `max-size`), `event.outbox.enabled` (it is `event.mode`)
7. **The interface documentation.** The generated files use the library names (`springdoc.api-docs.enabled`, `springdoc.swagger-ui.enabled`). The Framework's own switches (`fastddd.web.openapi.enabled`, `fastddd.web.knife4j.*`) take effect on 1.1.4: write one name per switch, with `true` or `false` — the same switch under both names with different values stops the startup (the `fastddd-init` skill: [Switches that disagree stop the startup](../../fastddd-init/references/api-documentation.md#switches-that-disagree-stop-the-startup))

## 4. Configuration hard rules (write into the design document's "configuration rules")

1. **Durations carry units**: `5m` / `30s` / `1h` — a bare number on a `Duration` property fails the startup. A property declared as a plain number is the exception: `fastddd.monitor.sql.slow-query-threshold` is a `long` in milliseconds (read at tag v1.1.4)
2. **Top-level YAML keys are unique**: never a second top-level `fastddd:` key — the application then does not start with `found duplicate key fastddd`
3. **Environment variable placeholders + `.env.example`**: every secret in `${VAR}` form; the variable list is committed with empty values
4. **A condition that matches a missing property**: for a switch whose condition is "on unless the property says otherwise", a misspelled key means "on" — the feature looks configured and behaves by default. Check every new key against the Framework's property class before it enters the baseline

## Output specifications (Phase 7 + 8)

1. Capability decision table (enabled? / rationale / cost confirmed) — reconciled with the Phase 4 module decisions
2. The change table for the generated configuration + the `.env.example` variable list
3. Explicit decision records for the two opt-in switches
