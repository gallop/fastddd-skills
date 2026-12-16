# Bounded contexts and domain model strategy (for Phase 2/3)

> Sources: the Framework's `docs/architecture/DDD_LAYERING_BEST_PRACTICES.md`, and the two published skills — `fastddd-init` for [what a context name produces](../../fastddd-init/references/scaffold.md#bounded-contexts-rich), `fastddd-development` for the [cross-context protocol](../../fastddd-development/references/domain-and-implementation.md#cross-context-access-protocol) and the two RICH layouts.

## 1. Context identification method (Phase 2)

1. Cluster the **data entity** nouns from Phase 0: entities that require strong consistency and usually change together belong to the same context (one aggregate, one transaction).
2. Split along **core scenarios**: one context corresponds to one cohesive set of business capabilities; cross-context collaboration happens only via domain events or domain-layer interfaces.
3. Recommended context count: 3-6 for small and mid-sized systems; beyond 8, first question whether the split is excessive.
4. Remember what the scaffold does with a context: `init.contexts` gives **one starter aggregate per name** — the four layers built on the sample fields `name` and `status`, in RICH projects only. A real context that owns several aggregates gets one of them from the scaffold and the others by hand or from `generate-code` (whose RICH output has the flat layout — one layout per aggregate). The design states which.
5. **An entry of `init.contexts` is the name of one starter aggregate.** Its classes, its table and its endpoint derive from it, so name the entry after the aggregate that should start the context — `inbound_parcel`, not the area's name. A different name for the area itself lives in the document; renaming generated classes afterwards is a refactor of every file of that context.
6. An ANEMIC project gets no business code from the scaffold: its contexts are written by hand or generated from the database with `generate-code`. Two facts about hand-written ANEMIC code: the startup class of an ANEMIC project scans `<base>.mapper` for Mapper interfaces (RICH scans the whole base package with a `Mapper` filter), so the Mappers go there; everything else follows the four-layer structure of the `fastddd-development` skill. In a RICH project, ANEMIC modules are written by hand: `generate-code` is configured there for the flat RICH/CQRS shape.

## 2. Naming rules (the scaffold enforces some of them silently)

- **Context names** are lowercase `snake_case` Java identifiers (`order_item` → `OrderItem`). Convert the user's wording to that form yourself: the plugin rejects only kebab-case and the like; camelCase, upper-case and reserved-word names pass and are mangled or fail later (the cases and the plugin's messages: the `fastddd-init` skill, [Bounded contexts](../../fastddd-init/references/scaffold.md#bounded-contexts-rich))
- **What a name produces** (`order_item` under `com.example.shop`): package `com.example.shop.orderItem` · classes `OrderItem`, `OrderItemRepository`, `OrderItemService`, `OrderItemController`, `OrderItemPO`, … · table `t_order_item` (`init.tablePrefix` + the name) · endpoint `/api/orderItems` — the context name in camelCase plus `s`, as the scaffold's controller template writes it (`generate-code` writes `/api/<entity name in lower case>`, without the `s`).
- **The `artifactId` names the startup class** (`returns-service` → `ReturnsService`), the project directory, `spring.application.name` and the database name in the datasource URL. It must not produce the name of a class the scaffold generates from a context: `return-request-service` with a context `return_request` would give two `ReturnRequestService` classes — the startup class and the generated application service. `init-project` refuses the command before generating anything (`启动类的名字不能与上下文生成的类同名：…`), so fix the name at that point. Name the project after the system, not after a context plus a layer word.

## 3. Dependency DAG rules (must validate)

The full protocol is in the `fastddd-development` skill ([Cross-context access protocol](../../fastddd-development/references/domain-and-implementation.md#cross-context-access-protocol)). For the DAG it comes down to two sentences:

- **An edge goes into another context's domain layer only** — its Repository interfaces and aggregate roots — never into its `application`, `interfaces` or `infrastructure` packages. It makes no difference which layer of the depending context uses it.
- **The graph is acyclic.**
- **An ANEMIC module has neither an aggregate root nor a Repository.** When another context needs its data, the module provides a read interface in its own `domain` package and implements it inside the module — the edge still ends in a domain layer, and nothing imports the module's Service, Controller or Mapper.

**Reference DAG shape**: typically one core context is depended on by several downstream contexts (`product ← order_item ← delivery`). How one use case writes through two contexts — one transaction through an application coordinator, or durable steps through the Outbox — is an implementation decision with its own patterns ([Write transaction boundary](../../fastddd-development/references/cross-aggregate-patterns.md#write-transaction-boundary), [Outbox-first cross-aggregate orchestration](../../fastddd-development/references/cross-aggregate-patterns.md#outbox-first-cross-aggregate-orchestration)). The design records which of the two the scenario needs.

## 4. Shared components (only for a use case that needs them)

Add `shared/` packages when a use case actually needs them — not on Day 1 for every multi-context project:

- **Shared domain services**: validation logic reused across contexts (e.g. an ownership check), injecting each party's domain Repository
- **Shared error codes**: one constants class (`XXX_NOT_FOUND`, `CONCURRENCY_CONFLICT`); the same code defined in two contexts is a defect
- **Current-user helpers**: only when two or more contexts need the same one

The patterns are in the `fastddd-development` skill ([Shared domain service pattern](../../fastddd-development/references/domain-and-implementation.md#shared-domain-service-pattern), [Shared error-code convention](../../fastddd-development/references/domain-and-implementation.md#shared-error-code-convention)). The design lists the candidates, each with the use case that needs it; a candidate is built with that use case.

## 5. ANEMIC / RICH decision tree (Phase 3, run per context)

```
Does this context's core entity satisfy any of the following?
├─ Complex business invariants (e.g. cumulative amount caps, stock-deduction constraints)
├─ State-machine lifecycle (CREATED→PAID→CANCELLED etc. with Guard-checked transitions)
├─ A use case that modifies multiple entities within one consistent transaction boundary
│  (strong consistency inside the aggregate)
├─ State changes that must publish domain events to drive other contexts
└─ Business rules expected to change frequently, needing high testability (pure-logic unit tests)
   → any "yes": RICH (rich domain model)
   → all "no":  ANEMIC (PO → Mapper → Service → Controller)
```

Typical mapping: dictionary/config/log tables and simple back-office CRUD → ANEMIC; orders/payments/approvals/contracts and other core business objects → RICH.

**Dual-track mixing is the norm**: rich contexts and anemic modules coexist in one project. `init.modelType` is a project-level parameter — pick RICH when rich contexts dominate (`init.contexts` scaffolds the four layers for RICH contexts only); the ANEMIC modules of that project are written by hand.

**Two RICH layouts exist — the design picks one per aggregate** (the `fastddd-development` skill): the scaffold's per-context four-layer layout (`domain` / `application` / `infrastructure` / `interfaces` under `<base>.<context>`), and the flat RICH/CQRS layout that `generate-code` produces (`<base>.domain|.application|.infrastructure`, command/query handlers, split Controllers).

## 6. Two base-class tracks at a glance (quote in the design document's "model strategy" section)

| Layer | ANEMIC track | RICH track (scaffold) |
|---|---|---|
| Interfaces | `BaseAdminCrudController<S,T,ID>` / `BaseReadOnlyController<S,T,ID>` | plain `@RestController` with explicit endpoints |
| Application | `IService<T,ID>` + `BaseServiceImpl<M,T,ID>` | plain `@Service` with use cases as service methods |
| Domain | `BasePO<ID>` (logic lives in Service) | `AggregateRoot<ID>` (logic lives in the domain) |
| Infrastructure | MyBatis Mapper (`BaseRepository<T>`) | Repository interface + Converter + RepositoryImpl trio, over PO and Mapper (`BaseRepository<T>`) |

The generic base controllers and `IService` work on a PO — the shape of ANEMIC projects; the RICH scaffold does not use them (the `fastddd-development` skill, `framework-api.md`).

Four-layer dependency direction: `interfaces → application → domain ← infrastructure`; the domain layer depends on no outer layer.

## 7. Output specifications

1. **Context inventory table**: | Context | one-line responsibility | key entities | model (ANEMIC/RICH) | generated by the scaffold (yes/no) |
2. **DAG diagram** (mermaid `graph TD` or textual arrows) with self-check conclusions: acyclic ✓ / domain-only dependencies ✓
3. **Shared component candidates**: domain services, error codes, current-user helpers — each with the use case that needs it
