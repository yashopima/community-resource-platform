# Community Resource Redistribution Platform

A learning-oriented **Spring Boot microservices** starter project. Donors (event organizers, colleges, businesses) list
surplus food and reusable items; NGOs, schools and community groups request them. Three small services cooperate through
REST and RabbitMQ.

> **Read this first - verification status.** The code in this ZIP was written and statically checked in an environment
> that could **not download Maven dependencies and had no Docker**. It has **not** been compiled with Maven, its tests
> have **not** been executed, and Docker Compose / Kubernetes have **not** been started. See
> [Verification status](#verification-status-what-was-and-was-not-checked) for exactly what was checked. Your first
> step should be `mvn verify` (below); if something fails, the error messages will point to the cause and it is a
> good debugging exercise.

---

## 1. What is in the box

| Service | Port | Database | Responsibility |
|---|---|---|---|
| **inventory-service** | 8081 | `inventory_db` | Donation listings, stock, reservations. **Only owner of stock.** Publishes reservation events. |
| **request-service** | 8082 | `requests_db` | Organizations and their requests. Calls Inventory over REST. |
| **notification-service** | 8083 | `notifications_db` | Consumes reservation events from RabbitMQ, records them once, tracks simulated delivery status. |

Infrastructure: **MySQL 8.4** (one server, three databases, three users) and **RabbitMQ 3.13** (with management UI).

Stack: Java 21, Spring Boot 3.3.5, Maven, Spring Web, Spring Data JPA, MySQL, Bean Validation, Spring AMQP, Actuator,
springdoc OpenAPI (Swagger UI), Docker, Docker Compose, Kubernetes manifests.

Requirements: **JDK 21** (Spring Boot 3.3 needs 17+, but this project is set to 21), **Maven 3.9+**, Docker with Compose v2.

## 2. Architecture at a glance

```
                        REST (sync)                           RabbitMQ (async)
 Swagger UI /  ┌──────────────────┐  POST /api/donations/{id}/reservations  ┌───────────────────┐
 curl ───────► │  request-service │ ───────────────────────────────────────►│ inventory-service │
               │      :8082       │ ◄─────────────────────────────────────── │       :8081       │
               └────────┬─────────┘        201 / 409 / 404                   └────┬─────────┬────┘
                        │                                                         │         │ after DB commit:
                   requests_db                                              inventory_db    │ publish event
                                                                                            ▼
                                                              [crp.reservation.exchange]  (topic)
                                                                            │ "reservation.*"
                                                                            ▼
                                                              [notification.reservation.queue] ──fail──► DLX ► [.dlq]
                                                                            │
                                                                            ▼
                                                                ┌──────────────────────┐
                                                                │ notification-service │──► notifications_db
                                                                │        :8083         │    (UNIQUE event_id)
                                                                └──────────────────────┘
```

Key ideas (details in [docs/architecture.md](docs/architecture.md)):

* **Database per service.** Each service has its own database *and* its own MySQL user that can only see that database.
  No cross-service joins, no shared repositories. Request Service stores a plain `donationId` number, not a foreign key.
* **Stock safety.** Reservation is one atomic SQL `UPDATE ... WHERE available >= :qty AND not expired ...`, never
  "read, check in Java, save".
* **Idempotency everywhere.** Reservations carry a caller-supplied `requestReference` (UNIQUE). Notifications carry an
  `eventId` (UNIQUE). Retries and duplicate deliveries are harmless.

## 3. Folder structure

```
community-resource-platform/
├── pom.xml                       Aggregator: `mvn verify` builds all three (not a parent POM)
├── docker-compose.yml            Whole stack: MySQL, RabbitMQ, 3 services
├── .env.example                  Optional overrides for compose
├── docker/mysql/01-init-databases.sh   Creates 3 databases + 3 users on first start
├── scripts/
│   ├── concurrency-demo.sh       Repeatable over-reservation demo against the real stack
│   └── create-local-databases.sql   Only if you use your own local MySQL
├── k8s/                          Namespace, ConfigMaps, Secrets (placeholders), 3 Deployments+Services,
│   └── infrastructure/           dev-only MySQL + RabbitMQ
├── docs/architecture.md
├── inventory-service/
│   ├── Dockerfile, pom.xml
│   └── src/main/java/com/crp/inventory/
│       ├── controller/   HTTP only (DonationController, ReservationController)
│       ├── service/      Business logic (DonationService, ReservationService)
│       ├── repository/   Spring Data + the atomic UPDATE queries, filter Specifications
│       ├── entity/       JPA entities + enums (Donation, Reservation, ...)
│       ├── dto/          API request/response records, event record, ErrorResponse
│       ├── exception/    Custom exceptions + GlobalExceptionHandler
│       ├── config/       RabbitConfig (topology), ClockConfig, OpenApiConfig
│       └── messaging/    ReservationEventPublisher (after-commit publish)
├── request-service/      same layout; `client/` holds InventoryClient (REST) instead of `messaging/`
└── notification-service/ same layout; `messaging/` holds the @RabbitListener and the simulated sender
```

`messaging/` and `client/` are small additions to the required package list so that infrastructure code has an obvious home.

## 4. How to run

### 4.1 Run the tests first (no Docker, no MySQL, no RabbitMQ needed)

```bash
mvn verify            # from the project root: builds and tests all three services
# or one service:
mvn -f inventory-service/pom.xml verify
```

Integration tests use an in-memory **H2** database in MySQL-compatibility mode and mock out RabbitMQ / the REST client.

### 4.2 Run everything with Docker Compose (recommended)

```bash
docker compose up --build            # first run builds three images; takes a few minutes
# wait until `docker compose ps` shows every service as healthy
```

| What | URL |
|---|---|
| Inventory Swagger UI | http://localhost:8081/swagger-ui.html |
| Request Swagger UI | http://localhost:8082/swagger-ui.html |
| Notification Swagger UI | http://localhost:8083/swagger-ui.html |
| RabbitMQ management | http://localhost:15672  (user `crp_user`, password `crp_pass`) |
| MySQL from your host | `localhost:3307` (user `root`, password `root_pass`) |

Stop: `docker compose down`. Stop **and delete all data**: `docker compose down -v`.
Passwords are development defaults; copy `.env.example` to `.env` to change them
(if you change DB passwords after the MySQL volume exists, run `docker compose down -v` first).

### 4.3 Run services from your IDE / Maven, infrastructure in Docker

```bash
docker compose up -d mysql rabbitmq          # only the infrastructure
# in three terminals:
mvn -f inventory-service/pom.xml    spring-boot:run
mvn -f request-service/pom.xml      spring-boot:run
mvn -f notification-service/pom.xml spring-boot:run
```

The `application.yml` defaults already point at `localhost:3307` (MySQL) and `localhost:5672` (RabbitMQ), and Request
Service defaults to `http://localhost:8081` for Inventory. Using your own MySQL instead? Run
`scripts/create-local-databases.sql` and set `DB_URL` (see the file's header).

### 4.4 Kubernetes (minikube / kind / Docker Desktop)

The manifests are intentionally plain. Replica counts are set in each Deployment (`replicas:`) or with `kubectl scale`;
no HPA is included.

```bash
# 1. Build the images (names must match the manifests)
docker build -t crp/inventory-service:1.0.0    ./inventory-service
docker build -t crp/request-service:1.0.0      ./request-service
docker build -t crp/notification-service:1.0.0 ./notification-service

# 2. Make the images visible to the cluster (pick the one for your tool)
minikube image load crp/inventory-service:1.0.0 crp/request-service:1.0.0 crp/notification-service:1.0.0
#   kind load docker-image crp/inventory-service:1.0.0 crp/request-service:1.0.0 crp/notification-service:1.0.0
#   (Docker Desktop's Kubernetes sees local images automatically)

# 3. Review k8s/secrets.yaml: replace the CHANGE_ME values (keep matching pairs identical!)
# 4. Apply in this order
kubectl apply -f k8s/namespace.yaml
kubectl apply -f k8s/secrets.yaml
kubectl apply -f k8s/configmaps.yaml
kubectl apply -f k8s/infrastructure/mysql-rabbitmq.yaml     # dev-only MySQL + RabbitMQ
kubectl apply -f k8s/inventory-service.yaml -f k8s/request-service.yaml -f k8s/notification-service.yaml

kubectl get pods -n crp -w
kubectl port-forward -n crp svc/inventory-service 8081:8081      # then open Swagger as usual
kubectl scale deployment/inventory-service --replicas=3 -n crp   # change replica count
```

Secrets pairs that must match: `infra-secret.INVENTORY_DB_PASSWORD` = `inventory-secret.DB_PASSWORD` (same for requests/
notifications), and `infra-secret.RABBITMQ_DEFAULT_PASS` = `*-secret.RABBITMQ_PASSWORD`.
Note: the MySQL init script only runs on an empty volume; if you change DB passwords later, delete the PVC.
Each Deployment has startup, liveness (`/actuator/health/liveness`) and readiness (`/actuator/health/readiness`) probes.

## 5. Configuration (environment variables)

| Variable | Used by | Default (local) | Meaning |
|---|---|---|---|
| `SERVER_PORT` | all | 8081 / 8082 / 8083 | HTTP port |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | all | `localhost:3307`, service-specific user | JDBC connection to **that service's own** database |
| `JPA_DDL_AUTO` | all | `update` | `update` auto-creates tables (learning convenience); use migrations + `validate` in production |
| `RABBITMQ_HOST/PORT/USERNAME/PASSWORD` | inventory, notification | `localhost:5672`, `crp_user/crp_pass` | Broker connection |
| `INVENTORY_SERVICE_URL` | request | `http://localhost:8081` | In Compose/K8s: `http://inventory-service:8081` |
| `INVENTORY_CONNECT_TIMEOUT_MS`, `INVENTORY_READ_TIMEOUT_MS` | request | 2000, 5000 | REST timeouts |
| `NOTIFICATION_FAILURE_RATE` | notification | 0.0 | Fraction of simulated deliveries that fail (try `0.5`) |

## 6. API reference

All timestamps are ISO-8601 instants in UTC (e.g. `2026-12-01T16:00:00Z`). Errors always look like:
`{"timestamp":"...","status":409,"error":"Conflict","message":"...","path":"/api/..."}` (plus `validationErrors` on 400s).
Lists return `{"content":[...],"page":0,"size":20,"totalElements":N,"totalPages":M}` and accept `page` and `size` (max 100).
Interactive docs: Swagger UI of each service.

### Inventory Service (8081)

| Method & path | Purpose | Success | Notable errors |
|---|---|---|---|
| `POST /api/donations` | Create a donation | 201 | 400 validation (FOOD needs `expiryDate`; deadlines must be future) |
| `GET /api/donations/{id}` | Get one | 200 | 404 |
| `GET /api/donations?category=&city=&area=&availableOnly=true&page=&size=` | List/filter, newest first. `availableOnly` (default **true**) hides donations that cannot be reserved now (no stock, withdrawn, expired, past deadline) | 200 | 400 bad enum |
| `PUT /api/donations/{id}` | Edit descriptive fields (not category/unit/quantity) | 200 | 400, 404 |
| `POST /api/donations/{id}/withdraw` | Donor withdraws listing | 200 | 409 if reservations pending |
| `POST /api/donations/{id}/reservations` | **Reserve stock** (atomic). Body: `requestReference`, `recipientName`, `quantity` | 201 | 409 insufficient stock / expired / withdrawn / reference reused with different data; 404 |
| `GET /api/reservations/{id}` | Get reservation | 200 | 404 |
| `POST /api/reservations/{id}/confirm` | Goods collected (idempotent) | 200 | 409 if already cancelled |
| `POST /api/reservations/{id}/cancel` | Release stock (idempotent) | 200 | 409 if already confirmed |

Donation `status` is derived: `AVAILABLE`, `FULLY_RESERVED`, `EXPIRED`, `WITHDRAWN`. Categories: `FOOD, BOOKS, STATIONERY, FURNITURE, ELECTRONICS, OTHER`.

### Request Service (8082)

| Method & path | Purpose | Success | Notable errors |
|---|---|---|---|
| `POST /api/organizations` | Register organization | 201 | 400, 409 duplicate email |
| `GET /api/organizations/{id}`, `GET /api/organizations` | Retrieve | 200 | 404 |
| `POST /api/requests` | Create request + reserve stock via Inventory | **201** (check `status`) | 404 unknown organization; **503** Inventory unreachable (request stays `PENDING`) |
| `GET /api/requests/{id}` | Get request | 200 | 404 |
| `GET /api/requests?organizationId=&donationId=&status=` | List/filter | 200 | 400 bad enum |
| `PATCH /api/requests/{id}/status` | Body `{"status":"CONFIRMED"}` or `"CANCELLED"` (calls Inventory) | 200 | 409 invalid transition or Inventory refused; 503 Inventory unreachable |

Request statuses: `PENDING → RESERVED → CONFIRMED`, `RESERVED/PENDING → CANCELLED`, `REJECTED` (Inventory said no).
Design note: `POST /api/requests` returns **201 even when the outcome is `REJECTED`**, because the request *record* was
created; the business outcome is in `status`/`failureReason`. Alternatives are discussed in architecture.md.

### Notification Service (8083)

| Method & path | Purpose |
|---|---|
| `GET /api/notifications?status=&eventType=&donationId=` | List processed events (`PENDING`, `SENT`, `FAILED`) |
| `GET /api/notifications/{id}` | One notification |
| `POST /api/notifications/{id}/retry` | Re-attempt a `FAILED` delivery (409 if not failed) |

## 7. Communication flows

### 7.1 REST: creating a request (Request Service → Inventory Service)

1. Client `POST /api/requests` to Request Service.
2. Request Service loads the organization (own DB), saves the request as `PENDING` with a fresh UUID `reference`.
3. It calls `POST http://inventory-service:8081/api/donations/{donationId}/reservations` with that UUID as
   `requestReference` (the idempotency key). Timeouts: 2 s connect, 5 s read.
4. Inventory runs the atomic reservation (section 8) and answers 201 or 4xx.
5. Request Service stores `RESERVED` (+ `reservationId`) or `REJECTED` (+ `failureReason`). If Inventory is unreachable, the
   request stays `PENDING` and the client receives 503.

No database transaction is held open during the HTTP call (deliberate; see architecture.md).

### 7.2 RabbitMQ: reservation events (Inventory → Notification)

| Element | Name |
|---|---|
| Exchange (topic, durable) | `crp.reservation.exchange` |
| Routing keys | `reservation.created`, `reservation.confirmed`, `reservation.cancelled` |
| Queue (durable) | `notification.reservation.queue`, bound with pattern `reservation.*` |
| Dead-letter exchange / queue | `crp.reservation.dlx` → `notification.reservation.dlq` (key `notification.reservation.dead`) |
| Event types | `RESERVATION_CREATED`, `RESERVATION_CONFIRMED`, `RESERVATION_CANCELLED` |

* **Publish:** Inventory publishes **after the database transaction commits** (`@TransactionalEventListener(AFTER_COMMIT)`),
  using publisher confirms + returns callbacks (logged). Each event has a UUID `eventId`.
* **Consume:** `@RabbitListener` with auto-ack. Success → ack. Exception → 3 in-process retries (1 s, 2 s, ...) → rejected
  without requeue → dead-letter queue. Invalid messages (no `eventId`, unparseable JSON, unknown event type) go straight
  to the dead-letter queue.
* **Idempotency:** Notification Service checks `existsByEventId` and relies on `UNIQUE(event_id)`; a duplicate is
  acknowledged and ignored.
* **Both services declare the same topology**, so start order does not matter. If you edit one copy, edit the other
  (the consistency of the two copies was checked by script).

**Known limitation - not atomic, not exactly-once.** The database commit and the message publish are two separate steps.
If Inventory crashes (or RabbitMQ is unreachable) between them, the reservation exists but no event is sent; this is logged
at ERROR level. Conversely RabbitMQ delivers *at least once*, so consumers must tolerate duplicates (ours does). The standard
cure for the first problem, the *transactional outbox*, is listed under future improvements. This project **does not claim
exactly-once delivery**.

## 8. Concurrency: how over-reservation is prevented

```sql
UPDATE donations
   SET available_quantity = available_quantity - :q,
       reserved_quantity  = reserved_quantity  + :q
 WHERE id = :id
   AND available_quantity >= :q          -- enough stock?
   AND withdrawn = false
   AND collection_deadline > :now        -- not past deadline
   AND (expiry_date IS NULL OR expiry_date > :now)   -- not expired
```

The rule and the change happen in one statement, so MySQL (InnoDB) takes a row lock and concurrent reservations run one
after another, each re-checking the latest committed stock. The result is the number of rows changed: **1** = reserved,
**0** = refused (the service then re-reads the row only to build a precise 409 message). The reservation row insert and the
stock change are one transaction, so they succeed or fail together. The entity has no setters for stock fields and uses
`@DynamicUpdate`, so an ordinary "edit donation" save cannot overwrite stock with a stale value.

### Concurrency demonstration

* **Automated:** `ReservationIntegrationTest.concurrentReservations_neverOverAllocateStock` - 60 threads race for 20 units on H2;
  exactly 20 must succeed and stock must end at 0.
* **Against real MySQL, repeatable:** with the stack running, `./scripts/concurrency-demo.sh` creates a donation of 20 units,
  fires 100 parallel reservation calls via curl, and prints PASS/FAIL (expects 20×201, 80×409, available = 0, reserved = 20).
  Tune with `STOCK=50 ATTEMPTS=500 PARALLEL=50 ./scripts/concurrency-demo.sh`.

## 9. Sample requests and responses

(Use dates in the future, otherwise validation correctly rejects them.)

**Create a donation**
```bash
curl -s -X POST http://localhost:8081/api/donations -H 'Content-Type: application/json' -d '{
  "title": "Cooked rice and dal packets",
  "category": "FOOD",
  "donorName": "St. Mary'"'"'s College Canteen",
  "donorEmail": "canteen@stmarys.example",
  "unit": "meal packets",
  "quantity": 50,
  "city": "Bengaluru",
  "area": "Koramangala",
  "addressLine": "Gate 2, Block C",
  "latitude": 12.9352, "longitude": 77.6245,
  "expiryDate": "2027-01-15T18:00:00Z",
  "collectionDeadline": "2027-01-15T16:00:00Z"
}'
```
Response `201`:
```json
{"id":1,"title":"Cooked rice and dal packets","description":null,"category":"FOOD","status":"AVAILABLE",
 "donorName":"St. Mary's College Canteen","donorEmail":"canteen@stmarys.example","donorPhone":null,
 "unit":"meal packets","totalQuantity":50,"availableQuantity":50,"reservedQuantity":0,
 "city":"Bengaluru","area":"Koramangala","addressLine":"Gate 2, Block C","latitude":12.9352,"longitude":77.6245,
 "createdAt":"2026-11-14T10:00:00.123456Z","expiryDate":"2027-01-15T18:00:00Z","collectionDeadline":"2027-01-15T16:00:00Z"}
```

**Filter donations**
```bash
curl -s 'http://localhost:8081/api/donations?category=FOOD&city=Bengaluru&area=Koramangala'
```

**Register an organization**
```bash
curl -s -X POST http://localhost:8082/api/organizations -H 'Content-Type: application/json' -d '{
  "name":"Hope Foundation","type":"NGO","contactPerson":"Asha Rao",
  "email":"contact@hopefoundation.example","city":"Bengaluru","area":"Koramangala"}'
```
Response `201`: `{"id":1,"name":"Hope Foundation","type":"NGO","contactPerson":"Asha Rao","email":"contact@hopefoundation.example","phone":null,"city":"Bengaluru","area":"Koramangala","addressLine":null,"createdAt":"..."}`

**Request 20 packets (this calls Inventory, which publishes an event)**
```bash
curl -s -X POST http://localhost:8082/api/requests -H 'Content-Type: application/json' \
  -d '{"organizationId":1,"donationId":1,"quantity":20,"notes":"Sunday community kitchen"}'
```
Response `201`:
```json
{"id":1,"reference":"5f1c1d0e-2a77-4d0a-9d3b-0d6a2f0a9b11","organizationId":1,"organizationName":"Hope Foundation",
 "donationId":1,"quantity":20,"reservationId":1,"status":"RESERVED","failureReason":null,
 "notes":"Sunday community kitchen","createdAt":"...","updatedAt":"..."}
```

**Request more than is left** → still `201`, but:
```json
{"id":2,"status":"REJECTED","failureReason":"Requested 500 meal packets but only 30 available","reservationId":null, "...":"..."}
```

**Check the notification** (a second or two later)
```bash
curl -s 'http://localhost:8083/api/notifications?donationId=1'
```
```json
{"content":[{"id":1,"eventId":"c0a8...","eventType":"RESERVATION_CREATED","reservationId":1,"donationId":1,
 "recipientEmail":"canteen@stmarys.example",
 "message":"Hello St. Mary's College Canteen, Hope Foundation has reserved 20 meal packets of \"Cooked rice and dal packets\". Please keep it ready for collection.",
 "status":"SENT","attempts":1,"lastError":null,"eventOccurredAt":"...","receivedAt":"...","deliveredAt":"..."}],
 "page":0,"size":20,"totalElements":1,"totalPages":1}
```
Also look at the `[SIMULATED EMAIL]` line in `docker compose logs notification-service`.

**Confirm collection**
```bash
curl -s -X PATCH http://localhost:8082/api/requests/1/status -H 'Content-Type: application/json' -d '{"status":"CONFIRMED"}'
```

**Direct reservation error from Inventory (409)**
```json
{"timestamp":"2026-11-14T10:05:00Z","status":409,"error":"Conflict","message":"Requested 60 meal packets but only 30 available","path":"/api/donations/1/reservations"}
```

## 10. Experiments to learn from

1. Stop Inventory (`docker compose stop inventory-service`) and create a request → 503, request stays `PENDING`. Start it again.
2. Start the stack with `NOTIFICATION_FAILURE_RATE=0.5`, make several reservations, list `?status=FAILED`, call `/retry`.
3. In the RabbitMQ UI stop notification-service, create reservations, watch messages queue up, restart it.
4. Publish a malformed message to the exchange from the RabbitMQ UI and find it in `notification.reservation.dlq`.
5. Run `docker compose up -d --scale notification-service=2`... (remove the fixed host port mapping first) and observe competing consumers.
6. Replace `reserveStock` with "read, check, save" and watch the concurrency test fail.

## 11. Known limitations (honest list)

* DB-commit + publish are not atomic (section 7.2). No outbox.
* A request can stay `PENDING` if Inventory times out after having actually reserved (outcome unknown). Cancelling a `PENDING` request does not
  release such an orphan reservation. A reconciliation job (look up reservations by `requestReference`) is the fix.
* Reservations never expire automatically (no TTL / scheduled release).
* Donation stock cannot be increased after creation; `quantity` is fixed.
* No authentication/authorization, rate limiting, circuit breaker or REST retry.
* Schema is generated by Hibernate (`ddl-auto=update`), not versioned migrations.
* Location is plain city/area text (+ optional lat/long); there is no distance search.
* Notifications go to the donor's email only, and are simulated.
* Kubernetes MySQL/RabbitMQ are single-replica development helpers.
* Docker Compose publishes MySQL on host port 3307 and fixed ports for each service.

## Verification status: what was and was not checked

Environment used to produce this ZIP: JDK 21 and Maven 3.8 were available, but **Maven Central was unreachable** (host not
resolvable) and Docker was not installed.

**Checked (and passing):**
* Every Java file (95 files, incl. tests) was parsed with `javac` from JDK 21: **no syntax errors**. The only compiler messages were
  "package/symbol not found" for Spring/JPA/JUnit/Mockito classes (their jars could not be downloaded). No unresolved symbol referred
  to a project-defined class.
* All `pom.xml` files are well-formed XML; all 14 YAML files parse.
* A consistency script verified: RabbitMQ exchange/queue/DLQ/routing-key constants and queue arguments are identical in Inventory and
  Notification; the event record fields and enum values match between publisher and consumer; every environment variable set in
  `docker-compose.yml` is read by the corresponding `application.yml`; Compose/K8s DB URLs point to the right database on the `mysql`
  service; `INVENTORY_SERVICE_URL` is `http://inventory-service:8081` in both Compose and Kubernetes and matches the Service name/port;
  DB users/passwords agree between the YAML defaults, Compose, the init script and the local SQL script; K8s Deployments reference
  existing ConfigMaps/Secrets and have startup/liveness/readiness probes; **no service imports another service's code or mentions
  another service's database**.
* `scripts/concurrency-demo.sh` passes `bash -n` (syntax only).

**NOT verified - please do these yourself:**
* `mvn compile` / `mvn verify` - **no Maven build or test run was executed.** This includes the unit tests, the H2 integration tests and
  the concurrency test. In particular I could not confirm H2's row-locking behaviour under the 60-thread test; if it is flaky on your
  machine, rely on `scripts/concurrency-demo.sh` against MySQL instead.
* Exact behaviour of the pinned library versions (Spring Boot 3.3.5, springdoc 2.6.0), Hibernate's handling of the JPQL bulk updates,
  and the Spring AMQP JSON type-mapping configuration.
* `docker compose build/up`, container health checks, the MySQL init script, RabbitMQ connectivity, and message flow end to end.
* Kubernetes manifests (`kubectl apply`), probes, and the dev MySQL/RabbitMQ pods.
* Swagger UI rendering, and the sample JSON in this README (written by hand from the code, not captured from a running system).
