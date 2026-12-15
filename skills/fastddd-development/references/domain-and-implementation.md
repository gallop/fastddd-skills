# Domain model and implementation patterns

Use this reference after identifying the project's layout. Framework-specific examples describe version 1.1.4. Check the project's dependencies and configuration before applying them.

## Starting from the init-project scaffold

Per context — `order_item` lives in package `<base>.orderItem`, maps to table `t_order_item`, is served under `/api/orderItems`:

| Layer | Generated | What you add |
|---|---|---|
| `domain` | `OrderItem` (`extends AggregateRoot<Long>`; `create(String name)`, `restore(Long id, String name, String status)`, `updateName`), `OrderItemRepository` (`save`, `findById`, `findAll`), `OrderItemStatus` (`CREATED/ACTIVE/CLOSED`, `fromDbValue`), `event/OrderItemCreatedEvent` (events enabled) | Real fields, business methods with Guards, events, new query methods on the Repository |
| `application` | `OrderItemService` (`@Service @Transactional(rollbackFor = Exception.class)`; `create`, `findById`, `findAll`) | Use cases as service methods |
| `infrastructure/persistence` | `OrderItemPO` (`@TableName("t_order_item")`, `extends BasePO<Long>`), `OrderItemMapper` (`extends BaseRepository<OrderItemPO>`), `OrderItemConverter` (static `toPO` / `toDomain`), `OrderItemRepositoryImpl` (`@Repository`) | Fields in PO and Converter, queries in Mapper and Repository |
| `interfaces` | `OrderItemController` (`/api/orderItems`: `POST`, `GET /{id}`, `GET`), `dto/OrderItemResponse` (record with `from`), inner `CreateOrderItemRequest(String name)` | Request/response DTOs, explicit business endpoints, permission annotations |

Rules that follow from the generated code:

- **The Repository publishes events when `init.enableEvent=true`.** `OrderItemRepositoryImpl.save()` publishes the aggregate's pending events after the write and clears them. A service calls `repository.save(aggregate)` only — it never publishes again. Generated without events, `save()` only writes: when the project adds `fast-ddd-event` later, add the publishing call yourself (see "Domain events").
- **Events are registered with `addDomainEvent(...)`** on the aggregate, as the generated `create()` does.
- **`save()` already back-fills the id** (`((Number) po.getId()).longValue()`) and treats an update of 0 rows as a concurrent-update conflict (`new BusinessException("Concurrent update conflict for OrderItem: " + id)` — message only; prefer `(code, message)` for codes you add) — keep both when editing.
- **`@MapperScan`** on the startup class scans the base package filtered by `annotationClass = Mapper.class` (RICH; ANEMIC scans `<package>.mapper`). Keep the filter; it stops MyBatis from proxying the domain-layer Repository interfaces.
- **Sample-field sync list**: replacing `name` / `status` means changing, together: aggregate fields + `create()` + `restore()`, PO fields, Converter `toPO`/`toDomain`, `Response` record + `from()`, the request record, the status enum, and the table DDL.
- **ANEMIC projects** have no sample classes: write them per feature, or generate them from the database with the plugin's `generate-code` (see the `fastddd-init` skill). Its RICH output is a second shape — flat `<base>.domain|.application|.infrastructure` packages, Repository interface under `infrastructure.persistence`, CQRS command/query handlers. Pick one shape per aggregate.

## Architecture patterns

### Four-layer package structure

Apply this layout to per-context RICH code from `init-project` or a project with the same convention. Dependency direction: interfaces → application → domain ← infrastructure. For ANEMIC or flat RICH/CQRS, use the [layout table in the skill](../SKILL.md#identify-the-project-layout) and the existing package contracts.

```
order/
├── domain/                  # aggregate root, value objects, domain events, Repository interface, strategy interfaces
│   └── event/
├── application/             # application services, PayloadBuilder
├── infrastructure/
│   ├── persistence/         # PO, Mapper, Converter, RepositoryImpl
│   └── signature/           # implementations of strategy interfaces
└── interfaces/
    ├── Controller.java
    └── dto/
```

**Key constraints**:
- `interfaces` never imports `infrastructure` types (Controllers never see PO/Mapper)
- `application` never imports `infrastructure` types (Services never see PO)
- `domain` depends on no outer layer
- Converter always lives in `infrastructure/persistence/`
- The first two rules are for the write side. Read-side query services built for cross-aggregate views ([cross-aggregate patterns](cross-aggregate-patterns.md)) are the declared exception: they live in their own read-model package, inject Mappers, and are never called from a write-side Service
- **Auxiliary services follow the same rules**: "non-core" services such as audit logging, message storage, evidence management, and file attachments must go through the full Repository interface + Converter + RepositoryImpl trio and must not use a Mapper directly in the application layer

### Aggregate-root standard template

```java
public class Order extends AggregateRoot<Long> {
    Order() {}  // package-private no-arg constructor
    // create() static factory — validation + defaults + fire CreatedEvent
    public static Order create(String name) { ... }
    // restore() static factory — rebuilds from the PO with the id + domain fields (audit fields stay on the PO).
    // This is the scaffold's signature; grow the parameter list as the sample fields are replaced
    public static Order restore(Long id, String name, String status) { ... }
    // business methods — check state → mutate → fire Event; idempotent targets early-return
    public void revoke() { if (!status.canRevoke()) throw ...; ... }
}
```

- **One ID type through every layer**: BIGINT keys are `Long` throughout — `BasePO<Long>` / `VersionedPO<Long>`, the aggregate root (`AggregateRoot<Long>`), the Repository and the DTOs; in ANEMIC and `generate-code` projects also `IService<T, ID>` → `BaseServiceImpl<M, T, ID>` → Controller `<S, T, ID>`. Do not hide type errors behind raw generics or casts
- **PO base class**: default `extends BasePO<Long>`; use `extends VersionedPO<Long>` (which brings `@Version` optimistic locking) only when the table **actually has** a `version` column. Do not add optimistic-lock fields to every table "for generality"
- When a PO extends VersionedPO, the aggregate root declares `private Long version` manually (domain objects carry no MyBatis annotations directly)
- Idempotent methods early-return when already in the target state; do not re-fire events
- **Controller selection**: the `init-project` scaffold writes explicit endpoints with request/response DTOs — extend that Controller. The framework's generic base controllers (`BaseReadOnlyController<S,T,ID>`, `BaseAdminCrudController<S,T,ID>`) work on a PO through `IService<T, ID>`: they fit ANEMIC and `generate-code` projects, not the RICH scaffold's aggregate + plain Service. In either shape, sensitive APIs such as funds, approvals, and cross-aggregate writes define explicit endpoints + permissions and **do not inherit generic write endpoints**. API requests/responses use DTOs; a PO is never the outward contract

### The Repository trio

1. `domain/XxxRepository.java` — interface: save + findByXxx
2. `infrastructure/persistence/XxxConverter.java` — static toPO/toDomain
3. `infrastructure/persistence/XxxRepositoryImpl.java` — `@Repository` implementation, as generated (no `@Primary`; see the note below)

```java
@Repository
@RequiredArgsConstructor
public class OrderRepositoryImpl implements OrderRepository {
    private final OrderMapper mapper;
    private final EventPublisher eventPublisher;   // present only when the project has fast-ddd-event

    @Override
    public Order save(Order order) {
        OrderPO po = OrderConverter.toPO(order);
        if (order.getId() == null) {
            mapper.insert(po);
            // Number bridge: prevents the CCE when ASSIGN_ID reflectively writes back an Integer
            // (under BasePO<Long>, getId() is declared to return Long, but MP reflection may land an Integer)
            order.setId(((Number) po.getId()).longValue());
        } else {
            int rows = mapper.updateById(po);
            if (rows == 0) {
                throw new BusinessException("CONCURRENCY_CONFLICT",
                    "Update matched no row for order id=" + order.getId());
            }
        }
        if (!order.getDomainEvents().isEmpty()) {   // generated only with init.enableEvent=true
            eventPublisher.publishEvents(order.getDomainEvents());
            order.clearDomainEvents();
        }
        return order;
    }
}
```

save() pattern: `id == null → insert + id back-fill; else updateById, 0 rows → throw` + publishing the pending events when the project has `fast-ddd-event`.

> **@Primary note**: the framework does **not** auto-register domain-layer Repository interfaces as Beans, and the generated `RepositoryImpl` carries no `@Primary`. When `expected single matching bean but found 2` appears, MyBatis registered a proxy Bean for the Repository interface because `@MapperScan` lost its `annotationClass = Mapper.class` filter or was widened over the domain package — restore the filter (the generated form) or narrow the scan to `infrastructure.persistence`; add `@Primary` only if neither is possible.

### Strategy interfaces in domain, implementations in infrastructure

The domain layer defines the interface (e.g. `DocumentSigner`); the infrastructure layer provides the implementation. Keeps the domain layer pure.

### Cross-context access protocol

In multi-context projects, dependencies between contexts must obey:

**Allowed dependencies** (one-directional, domain layer only):
- Context A's application layer may import Context B's **domain layer** (Repository interfaces + aggregate roots)
- Context A's infrastructure layer may import Context B's domain layer

**Forbidden dependencies**:
- Context A importing Context B's **application layer** (Service, QueryService)
- Context A importing Context B's **interfaces layer** (Controller, DTO)
- Context A importing Context B's **infrastructure layer** (PO, Mapper, Converter)
- circular dependencies (A→B and B→A)

**Violation example**:
```java
// delivery/application/DeliveryService.java — ❌ cross-context + cross-layer
import com.example.shop.order.application.OrderService;
import com.example.shop.order.interfaces.dto.OrderResponse;
```

**Correct form**:
```java
// delivery/application/DeliveryService.java — ✅ depends on the domain layer only
import com.example.shop.order.domain.Order;
import com.example.shop.order.domain.OrderRepository;
```

Combine independent reads in a query or BFF facade when the response needs multiple contexts. Put write use cases behind one application entry point with explicit transaction semantics. For an atomic same-resource write, coordinate through a transaction managed by the application entry point and use ports with the same transaction manager. For independent resources or eventual consistency, use the project's transactional Outbox or workflow with idempotent steps and an explicit failure or compensation path. See [cross-aggregate patterns](cross-aggregate-patterns.md).

### Shared domain service pattern

Logic reused across contexts (e.g. ownership validation) is extracted into a shared domain service:

```java
// shared/domain/OrderOwnershipService.java
@Component
public class OrderOwnershipService {
    private final OrderRepository orderRepository;

    public Order loadAndVerifyOwnership(Long orderId, String userId) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", "Order not found: " + orderId));
        if (!userId.equals(order.getOwnerUserId())) {
            throw new BusinessException("ORDER_FORBIDDEN", "No permission to access this order");
        }
        return order;
    }
}
```

Each context's application services inject this shared service instead of copy-pasting the same logic.

### Shared error-code convention

Error codes reused across contexts are defined as constants or an enum:

```java
// shared/ErrorCode.java
public final class ErrorCode {
    public static final String ORDER_NOT_FOUND = "ORDER_NOT_FOUND";
    public static final String ORDER_FORBIDDEN = "ORDER_FORBIDDEN";
    public static final String CONCURRENCY_CONFLICT = "CONCURRENCY_CONFLICT";
    public static final String JSON_PROCESSING_ERROR = "JSON_PROCESSING_ERROR";
}
```

Define an error code once when several contexts share its meaning. Keep codes with different meanings independent.

## Domain modeling

### State-machine Guard methods

1. The enum defines Guard sets: `PAYABLE={CREATED}`, `TERMINAL={REFUNDED,FAILED,EXPIRED}`
2. Enum methods: `canPay()`, `isTerminal()`
3. Aggregate-root methods start with a Guard check; idempotent methods early-return on the target state

Common omissions: TERMINAL missing a final state; fail() not checking the already-FAILED idempotency.

**Every lifecycle method must have a Guard**: state-transition methods like `markXxx()`, `complete()`, `fail()`, `cancel()` must each check the precondition state. Unconditional state assignment is not allowed.

```java
// ✅ correct
public void ship() {
    if (this.status != OrderStatus.PAID) {
        throw new BusinessException("INVALID_STATUS", "Cannot ship from status: " + this.status);
    }
    this.status = OrderStatus.SHIPPED;
}

// ❌ wrong — no Guard
public void ship() {
    this.status = OrderStatus.SHIPPED;
}
```

### Money mutations must accumulate-and-check

refund() adds to the historical refund total before checking the cap; never overwrites. `newTotal = (existing != null ? existing : ZERO).add(amount)`

### Domain events

Event classes `extend DomainEvent`, constructor `super(aggregateId, "AggregateType")`. Events carry the minimal necessary information (aggregateId, related IDs). `Repository.save()` publishes the aggregate's pending events after the write — in-process in the default `local` mode, through the transactional Outbox when `fastddd.event.mode=outbox`. A write inside `save()` can still be rolled back after the event is published.

**What a listener receives depends on the mode** (FastDDD 1.1.4):

| Mode | Delivered object | Listener that works |
|---|---|---|
| `local` | The event wrapped in `SpringDomainEventAdapter` (`com.gallop.fastddd.event`) | `@EventListener void on(SpringDomainEventAdapter e)` — then `e.getDomainEvent()` and an `instanceof` check per event type |
| `outbox` | An `OutboxEvent` envelope (`com.gallop.fastddd.event.outbox`): `getEventType()` is the event's **fully-qualified** class name, `getAggregateId()` the id as a String, `getEventData()` the event as JSON — for the scaffold's event `{"aggregateId":"2126197065306894337","eventId":"…","createdAt":"…","aggregateType":"OrderItem","eventType":"OrderItemCreatedEvent"}` | `@EventListener void onOutbox(OutboxEvent e)` — compare `getEventType()` with `OrderItemCreatedEvent.class.getName()`, read the payload through a minimal record |

- A listener typed on the concrete event class (`@EventListener void on(OrderItemCreatedEvent e)`, or the framework's `@DomainEventListener` on such a method) is **never called in `local` mode**: the published object is the adapter, not the event.
- A regular `@EventListener` in `local` mode can run before the write commits. Bind commit-dependent in-process work to `@TransactionalEventListener(phase = AFTER_COMMIT)` when publishing inside an active transaction. Use a separate transaction for follow-up database writes and a durable Outbox when delivery must survive a process restart.
- Outbox delivery is at-least-once — handlers must be idempotent. Dispatch, retries and crash recovery are done by the built-in `OutboxDispatcher` (see "Outbox crash recovery").
- The scaffold's `create()` registers its `CreatedEvent` before the id is assigned, so `getAggregateId()` is `null` there. In `local` mode the listener merely gets a null id — carry a business key in the event if it needs one. In `outbox` mode the `outbox_events` insert is rejected because `aggregate_id` is `NOT NULL`. On MySQL and PostgreSQL the create request fails with it: HTTP 500 with `message: 系统运行时异常`, the log line `Runtime exception occurred at /api/orderItems: Failed to store batch of 1 events to outbox`, and the business row rolled back. On H2 (`MODE=MySQL`) the request succeeds and the event is dropped without a row; its only trace is the INFO line `Outbox event already stored (idempotent skip, wrapped)`. A business key does not help in `outbox` mode. Raise the event after the id is assigned: a method on the aggregate, called from `RepositoryImpl.save()` right after the insert.

## Implementation patterns

### Idempotency: application check + DB unique constraint, both layers

The application layer's `findByOrderId` blocks the common duplicate; the DB `UNIQUE INDEX` blocks the concurrent race. Neither can be omitted.

### Signature payload: all fields, always

TreeMap + every field always included (nulls included). Paired with Jackson `ORDER_MAP_ENTRIES_BY_KEYS`. Conditional field exclusion is forbidden.

### On-read status override without touching the DB

Override status in the DTO-conversion layer at query time (e.g. expiry checks); do not mutate the aggregate/DB. Expiry is time-derived, not a business event.

### @Lazy self-injection / cross-Bean calls

Spring AOP does not intercept same-class method calls. Anything needing @Transactional(REQUIRES_NEW) or @Async must go through the proxy:
- `@Lazy` self-injection: `this.self = self; self.method()`
- cross-Bean: afterCommit callbacks must call a method on another Bean, never this

### afterCommit + @Async to trigger async processing

```java
TransactionSynchronizationManager.registerSynchronization(
    new TransactionSynchronization() {
        @Override public void afterCommit() { targetBean.asyncMethod(recordId); }
    });
```

targetBean must be another Bean, never this.

### Batch aggregate queries (N-query pattern)

A fixed N queries + Java groupingBy assembly; no cross-aggregate JOINs.
- Empty-list guard on batch queries: `if (ids.isEmpty()) return List.of()`
- Null-filter related IDs: `filter(Objects::nonNull).distinct()`
- Group one-to-many rows by their parent key into lists, for example `groupingBy(OrderItemPO::getOrderId)`. Return an empty list for parents without children and preserve the intended ordering. Verify a parent with two or more distinct children retains every row.

### Enum fromDbValue() read-path tolerance

In read paths (list queries), try-catch `fromDbValue()` and degrade on exception (return null / skip) instead of crashing the whole page. Write paths stay fail-fast.

### Outbox crash recovery

FastDDD 1.1.4 ships the dispatcher (`OutboxDispatcher`, on by default in `outbox` mode): it claims a batch with a time-limited lease in one transaction, delivers outside the transaction, and marks each event `PUBLISHED` when the transport returns successfully, or `FAILED` when delivery throws — the listener's failure never fails the API call that created the event. For required handlers, verify routing before recording successful delivery. A local Spring publish can return with no matching listener. If the selected transport cannot report this, check handler registration and dispatch outcomes separately. Keep failures observable and recoverable rather than treating an unknown required type as success. A `FAILED` event is delivered again at `next_retry_at`: after 2 minutes, then after 4; the third failure moves it to `DEAD_LETTER`, after which it is not delivered again (`max_retry_count` is 3). The dispatcher also resets `PROCESSING` rows whose lease has expired back to `PENDING` on every reclaim cycle. A project that disables it (`fastddd.event.outbox.dispatcher.enabled=false`) and polls `outbox_events` itself must do the same: start each round with `OutboxEventService.reclaimExpiredLeases(now, limit)` — without it, events claimed by a crashed instance stay `PROCESSING` forever.

### Minimal event deserialization

Do not attempt to deserialize into DomainEvent (no no-arg constructor). Define an inner record extracting just the needed fields — the stored JSON carries the `DomainEvent` base fields, and the id arrives as a String:
```java
record EventPayload(String aggregateId) {}
Long id = Long.valueOf(objectMapper.readValue(event.getEventData(), EventPayload.class).aggregateId());
```
Events are triggers only; full data is loaded from the aggregate root.

### REQUIRES_NEW for Outbox state updates

markAsPublished/markAsFailed run in independent transactions. Orchestration rollback does not affect status marking.

### DTO fromPO/from dual mapping

List endpoints use `fromPO(PO)` skipping the domain layer; detail endpoints use `from(Domain)`. fromPO must include the on-read status override.

### ConditionalOnProperty dual-implementer pattern

When exactly one implementation must be registered, use two mutually exclusive `@ConditionalOnProperty` conditions. vs ObjectProvider: the latter allows the Bean to be absent — for genuinely optional dependencies.

### Auditing: the framework's `@AuditLog`, or a project-level `@Audited`

**`@AuditLog`** (framework, `fast-ddd-security-starter`) is the first choice when that starter is in the project: put it on a method (`@AuditLog(value = "create order", type = OperationType.INSERT)`; also `logParams` (default on), `logResult` (default off) and `async` (default on)). The built-in aspect masks sensitive parameters — a `password` field is stored as `***` — and writes success and failure records to `sys_audit_log` through `AuditLogService`: `operation`, `operation_type`, `method` as `SimpleClassName.methodName`, `request_url`, `request_params`, `result` (only with `logResult = true`), `username` (`anonymousUser` without a token), `success` and `error_message`. The business request is never affected by the audit write. When the table exists but rejects the row, the record goes to the application log instead: WARN `审计日志入库失败，fallback到日志输出`, then an INFO line `Audit Log: User[...] performed [<operation>] on [<url>], IP: ..., Success: ...` per record. When the table does not exist, the service creates it on first use with `method VARCHAR(200)` — usable on H2 and MySQL; on PostgreSQL the created table has `success SMALLINT` and rejects the rows the same way. Its INFO line `自动创建 sys_audit_log 表成功` is written whenever the create statement runs without error, so also when `init-data.sql` has already created the table: it does not tell whether the columns are right. The scaffold's table of Tooling 1.0.9 declares `method VARCHAR(200)`, which fits; on PostgreSQL it still declares `success SMALLINT` while the framework writes a boolean, so make it `BOOLEAN DEFAULT TRUE` before the script runs.

For an existing database, check the current column types, defaults, numeric success values and dependencies. Use the project migration process to preserve existing audit rows. The examples below target tables created from the script of a project generated with Tooling 1.0.8 or earlier (`method VARCHAR(10)`), or by the framework's own create statement, and a PostgreSQL success column containing 0/1 values:

```sql
ALTER TABLE sys_audit_log MODIFY COLUMN method VARCHAR(200);         -- MySQL
ALTER TABLE sys_audit_log ALTER COLUMN success DROP DEFAULT,          -- PostgreSQL: the default has to go before the type change
    ALTER COLUMN success TYPE BOOLEAN USING (success::int::boolean),
    ALTER COLUMN success SET DEFAULT TRUE,
    ALTER COLUMN method TYPE VARCHAR(200);
```

In `init-data.sql` itself only PostgreSQL needs a change: `success BOOLEAN DEFAULT TRUE`.

**`@Audited(action, resourceType)`** (project-level pattern, not a FastDDD annotation) is for projects without the starter: an annotation plus an Aspect with dual advice (@Around for success + @AfterThrowing for failure).
**@Audited and try-catch cannot coexist** — a catch swallows the exception so @AfterThrowing never fires, and the failure is recorded as a success.

### BusinessException error codes

```java
throw new BusinessException("ORDER_NOT_FOUND", "Order not found: " + orderId);
```
`BusinessException(String code, String message)` + the `getCode()` getter. The single-arg `new BusinessException("msg")` stays compatible.

What the client receives: `GlobalExceptionHandler` turns the exception into the `ApiResponse` envelope (`code`, `message`, `data`, `timestamp`, `success`, `failure` — plus `errCode` for business errors; see [framework API reference](framework-api.md)). The HTTP status follows the numeric `errorCode` — absent means 400; `404` and `500` are honoured (constructors 4 and 5); any other number falls back to 400. The string code goes into `errCode`, so the frontend can branch on it; with the string-code constructor the numeric `code` carries the HTTP status.

The infrastructure layer uniformly uses `BusinessException`:
- an update that matched no row: `new BusinessException("CONCURRENCY_CONFLICT", "Update matched no row for xxx id=" + id)` — an optimistic-lock conflict under `VersionedPO`, a missing or deleted row under `BasePO`
- JSON processing: `new BusinessException("JSON_PROCESSING_ERROR", "Failed to parse: " + e.getMessage())`
- `RuntimeException` in the infrastructure layer is forbidden
