# Future Architecture Roadmap: CQRS & Read/Write Database Splitting

> **Status:** Proposed / Future Evolution (Not yet required at current traffic scale)  
> **Prerequisites already implemented in FoodRush:** Redis Caching (`restaurants`, `restaurant_menu`, `users`), Composite Scalability Indexes (`V22`), Pagination (`Pageable`), and the **Transactional Outbox Pattern** (`V24__create_outbox_events_table.sql` + `OutboxRelayWorker` + RabbitMQ).

---

## 1. Context & Current Baseline

In a food delivery platform, traffic is heavily read-skewed (typically **~90% reads** for browsing restaurants, menus, and order timelines vs. **~10% writes** for placing orders, deducting stock, and confirming payments).

Today, FoodRush absorbs repetitive reads cleanly via:
- **PostgreSQL** (single ACID primary node with composite indexes from `V22`).
- **Redis Cache** (`@Cacheable` on `restaurants`, `restaurant_menu`, and `users`), acting as a lightweight read layer.
- **Transactional Outbox (`outbox_events`) + RabbitMQ**, guaranteeing atomic persistence + reliable *at-least-once* event delivery.

**Engineering rule:** Do **not** introduce eventual consistency until observability metrics (Prometheus/Grafana) justify it. Trigger the phases below when:
- PostgreSQL sustained CPU > 70% or read IOPS saturate despite Redis caching.
- `p95` latency on `/restaurants` or `/admin` reporting queries exceeds 200 ms.
- Product requires rich full-text + geo-radius search (e.g., *"vegan pizza under R$40 open now within 3km"*).

---

## 2. Target Architecture Overview

```mermaid
flowchart LR
    Client["Web / Mobile Clients"] --> API["FoodRush Spring Boot API"]

    subgraph WritePath["Write Path (Commands — Strong ACID Consistency)"]
        API -->|"INSERT / UPDATE / DELETE"| PGPrimary[("PostgreSQL Primary")]
        PGPrimary -->|"Same ACID TX"| Outbox[("outbox_events")]
    end

    subgraph Replication["Phase 1: Read/Write Splitting"]
        PGPrimary -.->|"WAL Streaming Replication"| PGReplica[("PostgreSQL Read Replica")]
        API -.->|"@Transactional(readOnly=true)"| PGReplica
    end

    subgraph CQRS["Phase 2: Polyglot CQRS Projections"]
        Outbox -->|"OutboxRelayWorker (SKIP LOCKED)"| RMQ[["RabbitMQ Topic Exchange"]]
        RMQ -->|"Projection Consumers (Idempotent)"| Search[("Elasticsearch / OpenSearch\n(Catalog & Geo Search)")]
        RMQ -->|"Projection Consumers"| Analytics[("Read-Optimized Store / Redis\n(Dashboards & Order Timelines)")]
        API -.->|"Search & Catalog Queries"| Search
    end
```

---

## 3. Phase 1 — PostgreSQL Read/Write Splitting (Low Effort)

Before introducing a second database technology, offload read-only queries to a **PostgreSQL Read Replica**:

1. **Infrastructure:** Provision a managed PostgreSQL Read Replica (WAL streaming replication from Primary).
2. **Spring Boot DataSource Routing:**
   - Configure two `HikariDataSource` beans (`primaryDataSource` and `replicaDataSource`).
   - Implement a custom `AbstractRoutingDataSource` inspecting `TransactionSynchronizationManager.isCurrentTransactionReadOnly()`.
   - Wrap with `LazyConnectionDataSourceProxy` so Spring acquires the JDBC connection *after* `@Transactional(readOnly = true)` is evaluated.
3. **Strict Routing Rules (Eventual Consistency Guardrails):**
   - **Safe for Replica (`@Transactional(readOnly = true)`):** `GET /restaurants`, `GET /restaurants/{id}/menu`, `GET /orders/customer/{id}/paged`, `GET /admin/metrics`, historical reports.
   - **MUST ALWAYS hit Primary (`readOnly = false`):**
     - Order creation & stock deduction (`menu_item_sizes.stock_quantity`)
     - Payment creation, Mercado Pago webhook confirmation & refunds
     - Authentication (`/auth/login`, `/auth/refresh`), password reset OTP verification, and CPF uniqueness checks
     - `OutboxRelayWorker` (`SELECT ... FOR UPDATE SKIP LOCKED`)

---

## 4. Phase 2 — Full CQRS with Polyglot Read Models (High Scale)

When relational `JOIN`s or full-text/geo search become a bottleneck, split the **Write Model** from the **Read Model**:

### 4.1. Write Model (Commands — PostgreSQL)
- Remains strictly normalized (`orders`, `order_items`, `order_item_complements`, `payments`, `restaurants`, `menu_items`, `menu_item_sizes`).
- Every state change writes a domain event to `outbox_events` in the same ACID transaction (`OrderStatusChangedEvent`, and in the future `RestaurantUpdatedEvent`, `MenuItemUpdatedEvent`).

### 4.2. Read Model (Queries — Denormalized Projections)
- **Catalog & Geo Search (Elasticsearch / OpenSearch):**
  - Stores a denormalized JSON document per restaurant containing its open schedule, delivery fee, geo-point (`lat/lon`), rating, and searchable dish names/tags.
  - Updated asynchronously by a dedicated RabbitMQ consumer listening to `restaurant.*` and `menu.*` routing keys.
- **Order History & Admin Analytics (Materialized Views / Denormalized Read Tables or Redis):**
  - Pre-aggregated daily revenue, commission totals, and denormalized order summary cards updated via `order.*` events.

### 4.3. Non-Negotiable CQRS Checklist
- [ ] **Idempotent Consumers:** Because the Transactional Outbox guarantees *at-least-once* delivery, every projection consumer must handle duplicate `event_id`s safely (upsert by `aggregate_id` + version/timestamp check).
- [ ] **Rebuildable Projections:** Treat read models as disposable caches — keep a CLI/admin re-indexer capable of rebuilding the entire read store from PostgreSQL at any time.
- [ ] **Monitor Replication Lag:** Export `outbox_pending_count` and projection lag metrics to Prometheus/Grafana with alerts if lag exceeds 10 seconds.
- [ ] **UI Handling of Eventual Consistency:** After a mutation (e.g., creating an order or editing a dish), return the updated DTO directly from the Command response so the frontend reflects the change immediately without waiting for the async read model.
