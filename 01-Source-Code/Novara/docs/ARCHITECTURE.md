# Architecture

```mermaid
flowchart LR
  Customer --> Store[React storefront / Nginx :15174]
  Team --> Admin[React OMS / Nginx :15175]
  Store --> Gateway[Spring Cloud Gateway :18080]
  Admin --> Gateway
  Gateway -->|lb://novara-user| User[User Service :8082]
  Gateway -->|lb://novara-product| P1[Product instance 1 :8083]
  Gateway -->|lb://novara-product| P2[Product instance 2 :8084]
  Gateway -->|lb://novara-order| Order[Order Service :8085]
  Order -->|OpenFeign| User
  Order -->|OpenFeign + LoadBalancer| P1
  Order -->|OpenFeign + LoadBalancer| P2
  P1 -->|Live session verification| User
  P2 -->|Live session verification| User
  User --> UDB[(novara_user)]
  Order --> ODB[(novara_order)]
  Order -->|HTTPS OAuth email| Gmail[Gmail API]
  Gateway -->|lb://novara-analytics| Analytics[Analytics Service :8086]
  Gateway -->|lb://novara-assistant| Assistant[AI Assistant Service :8087]
  Analytics -->|Internal reporting projections| Order
  Analytics --> User
  Analytics --> P1
  Assistant --> Analytics
  Assistant --> Order
  Assistant --> P1
  Assistant -->|Live session verification| User
  Assistant --> ADB[(novara_assistant)]
  Assistant -->|HTTPS, bounded business context| AI[External AI provider]
  P1 --> PDB[(novara_product)]
  P2 --> PDB
  P1 --> Redis[(Shared category cache)]
  P2 --> Redis
  P1 --> Media[(Shared uploaded media volume)]
  P2 --> Media
  Nacos[Nacos registry + refreshable configuration] -.-> Gateway
  Nacos -.-> User
  Nacos -.-> Order
  Nacos -.-> Analytics
  Nacos -.-> Assistant
  Nacos -.-> P1
  Nacos -.-> P2
```

All five business services have independent entry points, POMs, configuration, executable JARs, tests and Dockerfiles. User, Product, Order and Assistant each own a schema and Flyway history. Analytics is stateless: it owns report composition and ranking enrichment, reads source services through internal APIs, and has no database credentials. Assistant uses JDBC for chat records; the original commerce services use JPA. There is no legacy backend and no service dependency on another service's JAR. Common contains only transport records, page/error envelopes and correlation normalization.

| Service | Owns | Remote dependencies |
|---|---|---|
| User | Users, BCrypt credentials, access tokens, hashed refresh sessions, rotation/revocation, current roles/status, profile, team/customer directory, newsletter | None |
| Product | Catalog, categories, images, uploads, available inventory, movement audit, reservation/allocation ledger | User for live authentication and staff attribution |
| Order | Durable checkout, snapshots, orders, payments, cancellation, fulfillment, shipments and internal reporting projections | User and Product through logical-name Feign clients |
| Analytics | Period reports, daily-series completion, dashboard aggregation, enriched seller rankings and storefront best sellers | Order, User and Product over authenticated Feign; no database |
| AI Assistant | Private conversations/messages, usage leases, business context and external answer generation | User for sessions; Analytics, Order and Product for context; external provider over HTTPS |
| Gateway | Discovery routing, correlation IDs, stripping untrusted identity/service headers, consistent routing failures | Nacos discovery |

Customer detail and address endpoints are aggregated in Order to avoid a User → Order dependency. `/api/products/best-sellers` routes to Analytics; it combines Order sales projections with Product metadata through internal APIs. There are no cross-schema joins or JPA relationships. Historical customer and item images are snapshots.

## Checkout and recovery

```mermaid
sequenceDiagram
  participant Browser
  participant Gateway
  participant Order
  participant User
  participant Product
  Browser->>Gateway: Checkout + customer-scoped idempotency key
  Gateway->>Order: Discovered route, correlation ID
  Order->>Order: Commit NEW operation + request hash/payload
  Order->>User: Feign customer validation
  Order->>Product: Feign idempotent reservation and authoritative quote
  Product->>Product: Lock products in ascending ID order, update stock + ledger atomically
  Order->>Order: Commit RESERVED checkpoint
  Order->>Order: Persist historical snapshots and pending payment
  Order->>Order: Commit ORDER_CREATED checkpoint
  alt Approved card / COD
    Order->>Product: Finalize reservation
  else Declined card / compensation
    Order->>Product: Idempotent release
  end
  Order->>Order: Commit payment/order state + COMPLETED operation together
  Order-->>Browser: Aggregated order, customer, items, address, payment, history
```

`NEW → RESERVED → ORDER_CREATED → COMPLETED` is the normal operation progression. Validation rejection moves to `COMPENSATING → FAILED`. Network errors leave an unresolved durable state; they never assert that inventory was not reserved. A scheduler retries unresolved work every five seconds. Product reservation and release are idempotent. A release of an unknown ID creates a tombstone, preventing a delayed reserve from allocating after compensation.

Operations have 60-second crash leases and MySQL session-scoped execution locks in a separate bounded pool. These serialize live executors across Order instances; dead connections relinquish their lock. Recovery detects orders committed before the coordinator recorded their ID. Order/payment state and terminal coordinator state commit together. Cancellation and payment retry use their own durable mutation ledger and prevent concurrent fulfillment while pending. Authorized cancellation actor details are captured so recovery does not depend on a subsequently deactivated actor account.

No database transaction spans services. Each service atomically changes only its own schema. An API timeout produces an error while the original operation remains recoverable; a retry must retain the same key. The storefront retains the key in per-user session storage and polls the ownership-protected checkout-status endpoint.

## Preserved business rules

- Server-side prices; duplicate product lines consolidated; maximum 99 units per product; BigDecimal money.
- Free shipping at $100; otherwise $9.95; no simulated additional tax.
- Failed card payment creates a pending order with no allocated stock. Retry revalidates availability; repeated paid retries are rejected.
- COD allocates stock and remains unpaid until delivery.
- `PENDING → CONFIRMED → PROCESSING → SHIPPED → DELIVERED`; dispatch requires a shipment.
- Customer cancellation only before processing; manager/admin cancellation before dispatch. Staff cannot cancel. Paid cancellation refunds the simulated payment and restores stock once; unused shipment labels are removed with history retained.
- Current account activity, session revocation and role changes are checked on every protected request.

## Fault tolerance and configuration

The protected read operation `/api/demo/catalog` uses Sentinel QPS protection and an exception-count circuit breaker. Provider failures yield `{degraded:true,reason:"PROVIDER_UNAVAILABLE",products:[]}`; an open circuit yields `SENTINEL_BLOCKED`. No mutation uses a success fallback. Its 60-second observation interval accommodates the five-second Feign read timeout; the circuit tests recovery after ten seconds.

Blocked responses include `protection:CIRCUIT_OPEN` or `RATE_LIMIT`, so a rate-limited request cannot be mistaken for evidence of an open circuit. Provider exceptions are recorded against the explicit resource entry. `SENTINEL_CIRCUIT` logs show CLOSED → OPEN → HALF_OPEN → CLOSED transitions. Demonstrations wait for the observed circuit state because timed-out requests may straddle a statistics-window boundary.

Nacos uses an explicit `novara-ms` namespace for both registry and configuration. A one-shot Compose initialization job creates it. This avoids ambiguity between older server and newer client interpretations of the default `public` namespace. `novara-product.yml` controls a nonsecret `demo.message` read by a refresh-scoped bean in both Product instances.

## Dependency selection

Java 21, Spring Boot 3.5.16, Spring Cloud BOM 2025.0.0 and Alibaba BOM 2025.0.0.0 preserve the reference version family. No compatibility verifier is disabled. Boot's Flyway 11.7.2 is explicitly restored in dependency management because the Alibaba import otherwise selected a 9.x line that warned MySQL 8.4 was untested. MySQL 8.4 migrations and Hibernate validation run in the real integration environment. Nacos 2.5.1 is verified with the BOM-resolved client using an explicit namespace; Redis 7.4 is shared between providers.

Primary dependency references: `https://spring.io/projects/spring-cloud`, `https://github.com/alibaba/spring-cloud-alibaba/releases/tag/2025.0.0.0`, and the official Maven Central BOM POMs recorded by the build. The repository's Maven settings use HTTPS Central and are supplied as both global and user settings to avoid the host's unavailable HTTP mirror.

## AI Business Analyst

The December 5 extraction gives NOVARA five business services: User, Product, Order, Analytics and AI Assistant, plus Gateway. Assistant owns its own schema; Analytics has no persistent state or database access. Existing public URLs are retained. The Gateway routes `/api/admin/assistant/**` to `lb://novara-assistant`, and `/api/admin/analytics/**` plus `/api/products/best-sellers` to `lb://novara-analytics`.

```mermaid
sequenceDiagram
  participant Admin as OMS administrator
  participant Gateway
  participant Assistant
  participant User
  participant Analytics
  participant Order
  participant Product
  participant AI as External AI provider
  Admin->>Gateway: Authenticated question and request UUID
  Gateway->>Assistant: Assistant route
  Assistant->>User: Verify current ADMIN session
  Assistant->>Assistant: Check ownership/usage and save question
  Assistant->>Analytics: Internal period overview
  Analytics->>Order: Order-owned reporting projections
  Analytics->>User: Customer count
  Analytics->>Product: Inventory and product metadata
  Analytics-->>Assistant: Composed business report
  Assistant->>Order: All-time counts and recent orders
  Assistant->>Product: Low-stock details
  Assistant->>AI: Bounded conversation and fresh snapshot
  AI-->>Assistant: Analysis text
  Assistant->>Assistant: Save answer or safe failure
  Assistant-->>Admin: Persisted result through Gateway
  Note over Admin: Reveal successful new reply progressively
```

Internal reporting routes require the service credential and are not exposed by Gateway. Source SQL stays in the owning Order service; Analytics owns series completion, enrichment, selection and report assembly. Assistant's own credentials cannot read commerce schemas. No database transaction spans the external provider call. See [cutover and verification](FIVE_SERVICES.md).

The snapshot carries period/currency definitions and marks unavailable sources explicitly. Paid revenue, ranked item value and unpaid COD are different measures. Customer contact details and payment credentials are excluded from automatic context. The assistant has no business-action tools and cannot update orders, payments, products or stock.

Chat transactions finish before the provider request; no database transaction stays open across that call. The per-administrator admission lease coordinates concurrent requests across replicas. A request UUID prevents duplicate messages, and attempt IDs prevent an expired response from completing a newer retry. Clearing or deleting a conversation prevents late answers from recreating it.

The OMS loads the assistant route separately, renders safe Markdown and restores history from authenticated APIs. Typing is a client-side reveal of an already persisted reply, with reduced-motion and manual-scroll handling. See [feature behavior and limits](AI_ASSISTANT.md) and [persistence](DATABASE.md#assistant-history).

## Current feature ownership

The December 2026 commerce extensions retain the five-service architecture. Product owns suppliers, purchase orders, receipts and stock thresholds. Order owns returns/refunds, receipt archives, notification outbox/preferences, promotions, saved carts, support, loyalty, shipment events and audit records. User and Product submit audit events through an authenticated Order API. Analytics composes business reports through Order projections. Assistant owns all five AI experiences, feature associations and marketing drafts; customer context is retrieved through ownership-controlled paths.

Order dispatches eligible notification events to Gmail over OAuth-authenticated HTTPS. This external side effect is separate from simulated payment and carrier integrations. Credentials remain backend-only. Both React frontends share local translation dictionaries and a persisted language selector, including RTL Arabic; localization does not change API identifiers or database values.

The diagram uses the default Gateway host port. This working installation sets GATEWAY_PORT=18081. See [FEATURES.md](FEATURES.md) and [OPERATIONS.md](OPERATIONS.md) for current behavior.
