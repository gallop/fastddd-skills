# Cross-aggregate patterns

> Queries and orchestration that span aggregates. Part of the `fastddd-development` skill.

### CQRS read-only model (cross-aggregate queries)

Create a standalone `reporting/` package containing application + interfaces only, no domain/infrastructure. The QueryService injects each aggregate's Mapper directly — the declared exception to the write-side layer rules of REV-001: a read model never serves a write path and is never called from a write-side Service.

### BFF API facade (frontend-friendly endpoints)

Combine independent reads in a query or BFF facade for the frontend. Derive the user ID from the SecurityContext and trusted attributes such as amounts from the server. Send state-changing requests through one application use case.

### Write transaction boundary

For an atomic write to one transactional resource, keep the application coordinator and participating writes under one transaction manager. Have the coordinator call collaborators through the project's ports without introducing cyclic context dependencies. A Controller delegates to this use case. If the writes use independent resources or allow eventual consistency, coordinate durable steps through the project's Outbox or workflow and define idempotency, durable failure state and any compensation the business requires.

### Outbox-first cross-aggregate orchestration

```
AggregateRoot.method() → addDomainEvent(...)
     ↓ Repository.save(): write the aggregate, then publish
TransactionalEventPublisher → outbox_events row (PENDING), in the caller's transaction
     ↓ OutboxDispatcher — built into fast-ddd-event, on by default in outbox mode
claimBatch → PROCESSING (leased) → delivery through the OutboxTransport, outside the transaction
     ↓ handler is idempotent — delivery is at-least-once
markAsPublished / markAsFailed → PUBLISHED | retried | DEAD_LETTER
```

Key points:

- **The handler is an `OutboxEvent` listener**: `@EventListener void onOutbox(OutboxEvent e)`. `getEventType()` is the event's fully-qualified class name, `getAggregateId()` the id as a String, `getEventData()` the event as JSON — read it through a minimal record, then load what the step needs from the aggregate. With the default `local` transport the envelope is re-published in-process; `RocketMqOutboxTransport` ships for RocketMQ.
- **Every step is idempotent** (`findByOrderId`-style guards plus a DB unique constraint); driving parameters come from configuration or a query, never from constants.
- **Required handlers need verified routing.** Use an explicit route for event types that require processing. A missing required handler needs a failed or quarantined outcome and an alert. Record an ignored outcome only for deliberately unsupported or irrelevant types. When the stock transport reports publication rather than consumption, verify consumer registration and monitor processing separately.
- **Dispatch, retries and crash recovery belong to the dispatcher.** A project that turns it off (`fastddd.event.outbox.dispatcher.enabled=false`) and polls `outbox_events` itself takes all of it over: claim with `OutboxEventService.claimBatch(limit, leaseTimeout)`, mark with `markAsPublished(eventId)` / `markAsFailed(eventId, errorMessage)` in their own transactions, and start every round with `reclaimExpiredLeases(now, limit)`.

### The Admin QueryService trio

Mapper (`selectPage` / `selectList` with a MyBatis-Plus wrapper) → QueryService → AdminController. List endpoints use `fromPO(PO)` to avoid N domain hydrations; detail endpoints use `from(Domain)`.
