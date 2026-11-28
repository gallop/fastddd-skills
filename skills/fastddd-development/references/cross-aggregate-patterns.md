# Cross-aggregate patterns

> Queries and orchestration that span aggregates. Part of the `fastddd-development` skill.

### CQRS read-only model (cross-aggregate queries)

Create a standalone `reporting/` package containing application + interfaces only, no domain/infrastructure. The QueryService injects each aggregate's Mapper directly — the declared exception to the write-side layer rules of REV-001: a read model never serves a write path and is never called from a write-side Service.

### BFF API facade (frontend-friendly endpoints)

Create facade endpoints in the Controller layer for the frontend: request fields limited to what the frontend can supply, userId taken from the SecurityContext, amount etc. back-filled from queries. Domain Service interfaces stay untouched.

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
- **Dispatch, retries and crash recovery belong to the dispatcher.** A project that turns it off (`fastddd.event.outbox.dispatcher.enabled=false`) and polls `outbox_events` itself takes all of it over: claim with `OutboxEventService.claimBatch(limit, leaseTimeout)`, mark with `markAsPublished(eventId)` / `markAsFailed(eventId, errorMessage)` in their own transactions, and start every round with `reclaimExpiredLeases(now, limit)`.

### The Admin QueryService trio

Mapper (`selectPage` / `selectList` with a MyBatis-Plus wrapper) → QueryService → AdminController. List endpoints use `fromPO(PO)` to avoid N domain hydrations; detail endpoints use `from(Domain)`.
