# Architecture notes

This document explains *why* the system is built the way it is. It is meant to be read next to the code.

## 1. Why three microservices?

The three services have **different reasons to change, different load profiles and different failure tolerance**:

| Service | Nature of its work | If it is down... |
|---|---|---|
| Inventory | Correctness-critical, contended writes on shared rows (stock) | No new reservations are possible. This is the heart of the system. |
| Request | Mostly CRUD about organizations and requests; orchestrates calls | Organizations cannot file requests; existing stock is unaffected. |
| Notification | Background, tolerant of delay; consumes events | Nothing user-visible breaks; messages wait in the queue and are processed later. |

Splitting them also gives a **clear ownership rule** that is easy to teach: *only Inventory may change stock*. Request Service
cannot "accidentally" decrement a quantity because it has no access to that data.

Honest trade-off: for a real-world system of this size, a well-structured *monolith* would be simpler and perfectly adequate.
The split is chosen here because the project's purpose is to learn service boundaries, network calls, messaging and independent
scaling. Each service pays a cost for that (more deployment, network failure modes, eventual consistency), and the code
deliberately shows how to handle those costs (timeouts, idempotency keys, dead-letter queues).

Exactly three services were requested; Inventory/Request/Notification map to three bounded contexts (what exists, who wants
it, who needs to be told).

## 2. Why are the databases separated?

* **Ownership and encapsulation.** A table is an implementation detail of its service. If Request Service read
  `inventory_db.donations` directly, Inventory could never rename a column or change its stock model without breaking it.
  A REST API is a *contract* that can evolve deliberately.
* **Independent evolution and scaling.** Each service can change its schema, move to a different database engine, or scale its
  database independently.
* **Fault isolation.** A slow query in Notification's database cannot lock Inventory's rows.
* **Enforced, not just promised.** One MySQL server hosts three databases here (cheap for development), but each has its own
  user (`inventory_user`, `requests_user`, `notifications_user`) with privileges only on its own database. A coding mistake that
  tried to cross the boundary would be rejected by MySQL itself.

Consequences you have to accept: no cross-service joins and no cross-service foreign keys. Request Service stores `donationId` and
`reservationId` as plain numbers that *refer* to Inventory data; consistency between them is maintained by the application protocol
(REST calls, idempotency keys, events), not by the database.

## 3. Why REST for reservation requests?

When an NGO requests a quantity, the answer is needed **now**, because the user must know whether they got the goods:
*reserved*, *not enough stock*, or *expired*. That is a request/response interaction, which suits synchronous REST:

* The caller gets a definitive result (201 / 409 / 404) in one round trip.
* The operation is naturally a command on one resource ("reserve N units of donation X").
* It is easy to test, debug (curl, Swagger) and reason about.

Costs and how they are mitigated:

* **Temporal coupling** - Inventory must be up. Mitigated by timeouts (no thread waits forever) and a clear failure outcome:
  503 and the request stays `PENDING`.
* **Unknown outcome on timeout** - the reservation might have happened. Mitigated by an **idempotency key**: Request Service sends a
  UUID `requestReference`; replaying the same call can never reserve twice. (A reconciliation job that looks up reservations by
  reference is a listed future improvement.)
* **No DB transaction across the call.** Request Service saves `PENDING` first (short transaction), calls Inventory *without*
  holding a connection, then saves the outcome (another short transaction). Holding a transaction open across a network call would
  tie up pooled connections whenever Inventory is slow.

REST status mapping: Inventory 4xx = a definite "no" → request recorded as `REJECTED` with the reason; timeout/5xx/connection error =
unknown → `PENDING` + HTTP 503. The two cases are different exception types in `InventoryClient` so they cannot be confused.

`POST /api/requests` returns 201 even for `REJECTED`, because a request record *was* created and the business outcome is data in that
record. If you prefer, return 409 for rejected requests; that is a one-line change in the controller/handler and a good discussion point.

## 4. Why RabbitMQ for notifications?

A notification is a **side effect**, not part of the reservation's success:

* The NGO's reservation must not fail or slow down because an email provider is slow.
* Inventory should not know who wants to be notified (decoupling). It announces facts ("reservation 7 was created"); any number of
  consumers can react (today: notifications; tomorrow: analytics, SMS, a dashboard) without changing Inventory.
* The broker buffers messages while Notification Service is down or restarting.

Design details:

* **Topic exchange** `crp.reservation.exchange` with routing keys `reservation.created|confirmed|cancelled`; the queue binds `reservation.*`.
* **Durable** exchange/queues, **JSON** payloads (readable in the management UI).
* **Publish after commit** so we never announce a rolled-back reservation.
* **Publisher confirms and returns** tell Inventory whether the broker accepted/routed each message (logged).
* **Consumer acknowledgements:** ack after successful handling; on exceptions 3 retries with backoff, then reject-without-requeue so the
  message lands in a **dead-letter queue** instead of looping forever. Poison messages (invalid JSON, missing `eventId`) skip retries.
* **Idempotent consumer.** RabbitMQ gives *at-least-once* delivery: duplicates happen (redelivery after a lost ack, republish after a
  crash). Each event has a UUID `eventId`; Notification stores it under a `UNIQUE` constraint. The cheap `existsByEventId` check handles
  the normal case; the constraint handles two consumers racing. Delivery failure is *data* (status `FAILED`, retriable via the API), not
  a reason to reject the message.

**What this design does not give you:** it is *not exactly-once* and the "write to DB then publish" pair is *not atomic*. If Inventory
crashes after commit but before publish, the event is lost (logged). The **transactional outbox** pattern fixes it: write the event to an
`outbox` table in the *same* transaction as the reservation, and have a relay publish and mark it sent (at-least-once, then deduplicated by
the consumer's `eventId` check, which is already in place).

## 5. How concurrency is handled

The danger: two NGOs ask for the last 5 units at the same instant. Naive code (`find` → `if (available >= q)` → `save`) lets both read
"5", both pass the check, both save: 10 units promised from 5 (a *lost update* / *check-then-act race*).

The solution moves the check **into the database statement**:

```sql
UPDATE donations SET available_quantity = available_quantity - :q, reserved_quantity = reserved_quantity + :q
 WHERE id = :id AND available_quantity >= :q AND withdrawn = false
   AND collection_deadline > :now AND (expiry_date IS NULL OR expiry_date > :now)
```

* InnoDB locks the matching row for the duration of the update; competing updates queue behind it and, when they run, evaluate the
  `WHERE` against the *latest committed* value (an `UPDATE` uses a "current read", even under REPEATABLE READ). Only as many updates succeed
  as there is stock.
* The return value (rows changed) is the verdict: 1 = reserved, 0 = refused. The service then re-reads the donation *only to explain* the
  refusal (insufficient / expired / withdrawn), never to decide.
* The stock change and the `reservations` row are written in **one transaction**. If the insert fails (e.g. duplicate `requestReference`),
  the stock change rolls back with it.
* **Idempotency:** `UNIQUE(request_reference)` plus a pre-check make retries safe; a second identical request returns the original
  reservation without touching stock.
* **State transitions** (confirm/cancel) use the same pattern: `UPDATE reservations SET status=? WHERE id=? AND status='RESERVED'`; exactly one
  caller wins the transition and adjusts stock; the loser sees 0 rows and gets an idempotent success or a 409.
* **Guarding against stale overwrites:** the `Donation` entity has no setters for stock fields and uses `@DynamicUpdate`, so editing a donation's
  description can never write back an old quantity.
* **Why not alternatives?** *Pessimistic locking* (`SELECT ... FOR UPDATE`) also works but holds locks longer and needs more code. *Optimistic
  locking* (`@Version`) is correct but makes callers retry on conflicts under contention. A single conditional UPDATE is the simplest correct
  option for a counter.

How it is demonstrated: `ReservationIntegrationTest.concurrentReservations_neverOverAllocateStock` (60 threads, 20 units, in-memory H2) and
`scripts/concurrency-demo.sh` (100 parallel HTTP calls against the MySQL stack). **Neither has been executed by the author of this ZIP** (see README).

## 6. How independent scaling works

Each service is a stateless process (all state lives in MySQL or RabbitMQ), so you scale by running more copies:

* **Inventory** (hot, write-contended): add replicas behind the Kubernetes Service / a load balancer. This is safe *because* stock safety is
  enforced by the database, not by in-memory locks, so any replica may serve any reservation. Database contention on a single very popular
  donation row is the eventual bottleneck, not the number of application instances.
* **Request**: scale with API traffic; independent of Inventory's replica count.
* **Notification**: add replicas and they become **competing consumers** of the same queue (RabbitMQ distributes messages); the event-ID
  idempotency check keeps duplicates harmless. Replicas can be raised during bursts and lowered to 0-1 otherwise.
* In Kubernetes: `kubectl scale deployment/<name> --replicas=N -n crp` (replica counts are plain numbers in the manifests; no HPA is mandatory).
  Readiness probes keep traffic away from pods that are still starting.
* Docker Compose: `docker compose up -d --scale notification-service=2` works after removing that service's fixed host port mapping.

What scaling does *not* fix here: a single MySQL server and a single RabbitMQ node are shared single points of failure in the development
setup. Production would use replicated/managed versions of both.

## 7. Known limitations and future improvements

| Limitation | Improvement |
|---|---|
| DB commit and message publish are not atomic; event can be lost on crash | Transactional outbox + relay |
| RabbitMQ is at-least-once, so duplicates occur | Already handled by idempotent consumer; keep that discipline for new consumers |
| A request may stay `PENDING` with unknown Inventory outcome; cancelling it can leave an orphan reservation | Inventory endpoint "find reservation by requestReference" + scheduled reconciliation; or a saga with explicit compensation |
| Reservations are held forever until confirmed/cancelled | Reservation TTL + scheduled expiry releasing stock |
| No automatic retry / circuit breaker on REST calls | Resilience4j retry (safe because reserve is idempotent) and circuit breaker |
| No authentication/authorization | Spring Security with OAuth2/JWT; per-role rules (donor, organization, admin) |
| Schema managed by `ddl-auto=update` | Flyway migrations + `validate`; add DB-level `CHECK (available_quantity >= 0)` as a safety net |
| Stock fixed at creation | Add an explicit "adjust stock" operation implemented with the same atomic-UPDATE style |
| Location is text + optional lat/long | Bounding-box or Haversine filter first; spatial indexes only if truly needed |
| Notification goes to donor only, simulated | Recipient contact in event, real providers behind the sender class, templates |
| Derived donation status computed per read | Fine at this scale; add a scheduled job or DB view if filtering by status becomes hot |
| Each service duplicates DTO/contract classes | Intentional (independent services); consider contract tests (Spring Cloud Contract / Pact) to keep copies in sync |
| Observability limited to logs + health | Micrometer metrics, Prometheus/Grafana, distributed tracing (OpenTelemetry) with correlation IDs |
| No API gateway / service discovery | Fine for three services with fixed DNS names; add a gateway when a public edge is needed |
| Dev infrastructure in Kubernetes is single-replica | Use managed MySQL and a RabbitMQ operator/cluster |
