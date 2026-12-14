<div align="center">

# NOVARA

### Commerce, operations, and intelligence in one platform

A customer storefront and an administration workspace, connected by five Java microservices.

![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?style=flat-square)
![React 19](https://img.shields.io/badge/React-19-61DAFB?style=flat-square)
![MySQL](https://img.shields.io/badge/MySQL-8.4-4479A1?style=flat-square)
![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square)
![PayPal Checkout](https://img.shields.io/badge/PayPal-Checkout-003087?style=flat-square)

[Screenshots](#screenshots) · [Features](#features) · [Architecture](#architecture) · [Run locally](#run-locally) · [Project report](02-Documentation/NOVARA%20PROJECT%20REPORT.docx) · [Presentation](04-Presentation/Novara_Presentation.pptx)

</div>

![NOVARA storefront](02-Documentation/screenshots/github/storefront.png)

NOVARA follows the commerce lifecycle from product discovery and checkout to inventory, fulfilment, returns, customer care, and business reporting. Its two React applications share an API gateway while the backend services retain clear domain and database ownership.

Built by **Youssef Jebbour** as a Software Engineering academic project at **China University of Petroleum (East China)**.

## Screenshots

These captures come from the running application. Dashboard figures and customer records are demonstration data.

### Administration workspace

Orders, inventory, payments, fulfilment, and reporting in one operational view.

![Administration dashboard](02-Documentation/screenshots/github/administration.png)

### AI customer support

The floating **Ask NOVARA** bubble is accessible across storefront pages. It answers catalog questions using product names and prices, and provides authenticated customers with context about their own orders and returns.

![Floating AI customer support listing catalog products](02-Documentation/screenshots/github/ai-support.png)

### AI business analyst

Administrators can ask questions about store activity, choose a reporting period, and revisit private saved conversations. Replies support readable Markdown and tables.

![AI analyst reporting commerce metrics in a table](02-Documentation/screenshots/github/ai-analyst.png)

### PayPal Checkout

NOVARA creates an order using the server-calculated total, then hands the customer over to PayPal for approval. The backend captures and verifies payment before recording it as paid.

<table>
  <tr>
    <td width="50%"><strong>NOVARA checkout</strong></td>
    <td width="50%"><strong>PayPal approval handoff</strong></td>
  </tr>
  <tr>
    <td valign="top"><img src="02-Documentation/screenshots/github/paypal-checkout.png" alt="NOVARA checkout showing PayPal and the server-calculated order total" width="100%"></td>
    <td valign="top"><img src="02-Documentation/screenshots/github/paypal-approval.png" alt="Actual PayPal Sandbox sign-in page reached from NOVARA checkout" width="100%"></td>
  </tr>
</table>

The integration uses the official **PayPal Orders API** in Sandbox. The screenshots show checkout and the approval handoff; they are not evidence of a completed buyer payment. Creation, redirect, cancellation, ownership, and duplicate handling are verified; buyer-approved capture, a provider-declined payment, and a provider refund still require buyer-side verification. See the [verification record](01-Source-Code/Novara/docs/PAYPAL_VERIFICATION.md).

<details>
<summary>View the cancellation return screen</summary>

![Returning from PayPal without completing payment](02-Documentation/screenshots/github/paypal-return.png)

The customer can resume checkout, check payment status, or cancel the unpaid order. The temporary order used for these screenshots was cancelled afterwards.

</details>

## Features

| Customer storefront | Administration workspace |
|---|---|
| Catalog search, categories, filters, sorting, and product details | Product, category, media, inventory, and stock-movement management |
| Shopping bag, quantity changes, coupons, and PayPal Checkout | Order lifecycle, payment records, shipments, returns, and refunds |
| Accounts, address history, owned orders, and tracking | Customers, staff roles, access controls, and audit logs |
| PDF receipts, return requests, and refund history | Suppliers, purchase orders, receiving, and replenishment |
| Saved bags, support tickets, and loyalty rewards | Cart recovery, ticket replies, internal notes, loyalty, and promotions |
| Floating AI support and product recommendations | Business analytics, notification delivery state, and AI tools |

### Five AI experiences

| Experience | Purpose |
|---|---|
| Business analyst | Questions about revenue, orders, product performance, and inventory |
| Customer support | Catalog discovery and help with the signed-in customer's orders and returns |
| Recommendations | Product suggestions informed by needs, catalog, and purchase context |
| Demand forecasting | Historical-demand and stock context for replenishment suggestions |
| Marketing drafts | Catalog-grounded content with editable, saved drafts |

The AI Assistant service gathers authorized context through service APIs, calls **Groq**, and stores conversation history in its own schema. Generated analysis and drafts require human review; publishing remains manual.

### Four interface languages

Both applications support **English** by default, **Arabic** with right-to-left layout, **Simplified Chinese**, and **French**. Language selection persists locally. Localization covers interface text; stored product descriptions, existing messages, and currency are not automatically translated or converted.

### Event-based email notifications

The Order service queues eligible purchase/payment, shipment/delivery, return, support-ticket, and abandoned-cart events in a persisted notification outbox. Dispatch uses **Gmail OAuth**, customer preferences, and recipient eligibility rules. Administrators can review delivery state and retry failed events.

Email sending requires your own OAuth configuration. Reserved demo/test domains are excluded from delivery. Abandoned-cart reminders follow the configured inactivity threshold rather than sending immediately.

## Architecture

```mermaid
flowchart TB
    Shop[Customer storefront<br/>React + Nginx] --> Gateway[API Gateway]
    Admin[Administration workspace<br/>React + Nginx] --> Gateway
    Gateway --> User[User service]
    Gateway --> Product[Product service<br/>2 replicas]
    Gateway --> Order[Order service]
    Gateway --> Analytics[Analytics service]
    Gateway --> AI[AI Assistant service]
    User --> UDB[(novara_user)]
    Product --> PDB[(novara_product)]
    Order --> ODB[(novara_order)]
    AI --> ADB[(novara_assistant)]
    Order -->|Authenticated APIs| User
    Order -->|Quote and reserve stock| Product
    Analytics -->|Compose reports via APIs| User
    Analytics -->|Compose reports via APIs| Product
    Analytics -->|Compose reports via APIs| Order
    AI -->|Authorized context| Analytics
    AI -->|Catalog context| Product
    AI -->|Owned-order context| Order
    Order --> PayPal[PayPal Orders and Payments APIs]
    Order --> Gmail[Gmail OAuth]
    AI --> Groq[Groq API]
    Product --> Redis[(Redis category cache)]
    Nacos[Nacos discovery and configuration] -.-> Gateway
    Nacos -.-> User
    Nacos -.-> Product
    Nacos -.-> Order
    Nacos -.-> Analytics
    Nacos -.-> AI
```

There are **five business microservices plus a gateway**. The two Product instances are replicas of one logical service. The Common module is a shared library. Four service-owned MySQL schemas store durable data; Analytics is stateless and composes reports through APIs instead of cross-schema joins.

| Service | Owns |
|---|---|
| User | Accounts, roles, authentication, and refresh sessions |
| Product | Catalog, inventory, reservations, suppliers, and stock receipts |
| Order | Checkout, PayPal, fulfilment, returns, notifications, support, and loyalty |
| Analytics | Report composition through domain APIs |
| AI Assistant | Conversations, model context, feature settings, and drafts |

### Checkout and consistency

```mermaid
sequenceDiagram
    actor Customer
    participant Store as Storefront
    participant Order as Order service
    participant Stock as Product service
    participant PayPal
    Customer->>Store: Review bag and checkout
    Store->>Order: Checkout with idempotency key
    Order->>Stock: Quote prices and reserve inventory
    Order->>PayPal: Create order with authoritative USD total
    PayPal-->>Order: Provider order and approval URL
    Order-->>Store: Checkout response
    Store->>PayPal: Redirect buyer for approval
    PayPal-->>Store: Return after approval or cancellation
    Store->>Order: Request capture / synchronization
    Order->>PayPal: Capture and verify provider response
    PayPal-->>Order: Capture status, amount, and currency
    Order-->>Store: PAID only after verified COMPLETED capture
```

Persisted operation records, request hashes, idempotency keys, database locking, reservation compensation, and scheduled recovery handle retries and interrupted work. A cancelled unpaid order restores reserved stock once. Captured cancellations and eligible returns coordinate provider refund state before completing their workflows.

### Security and resilience

- BCrypt password hashing, JWT access, live session/role validation, and rotating hashed refresh sessions.
- Customer ownership checks and role-controlled administrative operations.
- Separate internal service tokens and gateway blocking of internal routes.
- Validated, re-encoded image uploads and server-side provider credentials.
- Redis category caching, Spring Cloud LoadBalancer, and Sentinel protection for selected reads.

## Technology

| Layer | Technologies |
|---|---|
| Interfaces | React 19, React Router, Vite, Axios, Lucide, local translation dictionaries |
| Backend | Java 21, Spring Boot 3.5, Spring Cloud, OpenFeign, Spring Cloud Alibaba |
| Coordination | Nacos discovery/configuration, LoadBalancer, Sentinel |
| Persistence | MySQL 8.4, Flyway migrations, Redis 7.4 |
| Integrations | PayPal Checkout, Gmail OAuth, Groq |
| Packaging | Docker Compose, multistage Maven/Node builds, Nginx |

## Run locally

### Prerequisites

- Docker Desktop with Linux containers and Docker Compose v2.
- **PowerShell 7** for the environment-generation script.
- Git. Docker builds provide Java, Maven, and Node inside containers.

### 1. Clone and enter the application directory

```powershell
git clone https://github.com/youssefjebbour/Novara.git
Set-Location .\Novara\01-Source-Code\Novara
```

### 2. Generate local configuration

```powershell
pwsh -NoProfile -File .\scripts\init-env.ps1
```

This creates an ignored `.env` with generated database passwords, JWT/internal secrets, a local demo password, and default ports. Review `.env.example` for optional integration settings. Keep `.env` private.

### 3. Configure the integrations you want to use

Add your own values to the application’s `.env`:

| Integration | Configuration |
|---|---|
| AI | `GROQ_API_KEY`; optionally `GROQ_MODEL` and `GROQ_BASE_URL` |
| PayPal Sandbox | `PAYPAL_CLIENT_ID`, `PAYPAL_CLIENT_SECRET`, `PAYPAL_STOREFRONT_URL=http://localhost:15174` |
| Gmail | `GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN`; enable `MAIL_DELIVERY_ENABLED` and configure delivery settings |

PayPal requires a merchant Sandbox app and a separate buyer Sandbox account for approval. Credentials stay in the Order service environment. Email defaults to disabled; consult the [operations guide](01-Source-Code/Novara/docs/OPERATIONS.md) before enabling delivery. Unconfigured integrations do not provide their external functionality.

### 4. Build and start

```powershell
docker compose -p novara-ms -f compose.yml up -d --build --wait --wait-timeout 300
```

The first build downloads dependencies and images. Flyway applies the service migrations during startup. Compose starts **12 persistent containers** plus a one-time Nacos initializer.

| Application | Default local address |
|---|---|
| Storefront | http://localhost:15174 |
| Administration | http://localhost:15175 |
| Gateway | http://localhost:18080 |
| Nacos | http://localhost:18848/nacos |

Ports can be changed in `.env`. Keep the PayPal storefront return URL aligned with the storefront port.

### Demo accounts

With `DEMO_SEED=true`, the User service seeds local demonstration accounts:

| Role | Email | Password |
|---|---|---|
| Administrator | `admin@novara.demo` | The generated `DEMO_PASSWORD` in your local `.env` |
| Customer | `customer@novara.demo` | The same local `DEMO_PASSWORD` |

The catalog is seeded by Product service. Screenshots include pre-existing demonstration orders; a fresh database will not contain the same transaction history. The legacy `seed-demo.py` script creates CARD/COD orders and is not compatible with new PayPal checkout. Use the storefront and Sandbox buyer flow for new orders.

### Useful commands

Run these from `01-Source-Code/Novara`:

```powershell
# Container state
docker compose -p novara-ms -f compose.yml ps

# Order-service logs
docker compose -p novara-ms -f compose.yml logs --tail 100 order

# Stop the platform while retaining persistent volumes
docker compose -p novara-ms -f compose.yml down
```

## Repository contents

```text
Novara/
├── 01-Source-Code/Novara/     Application, services, configuration, scripts, and tests
├── 02-Documentation/        Project report and screenshots
├── 03-Database/             Submission database reference files
├── 04-Presentation/         Editable PowerPoint presentation
├── 05-Demonstration/         Demonstration materials, when supplied
└── README.md
```

Runtime migrations are maintained in each backend service’s `src/main/resources/db/migration` directory. Files in `03-Database` are submission references; the service migrations are authoritative.

- [Project report](02-Documentation/NOVARA%20PROJECT%20REPORT.docx)
- [PowerPoint presentation](04-Presentation/Novara_Presentation.pptx)
- [Feature inventory](01-Source-Code/Novara/docs/FEATURES.md)
- [Architecture](01-Source-Code/Novara/docs/ARCHITECTURE.md)
- [API guide](01-Source-Code/Novara/docs/API.md)
- [PayPal verification scope](01-Source-Code/Novara/docs/PAYPAL_VERIFICATION.md)

## Implementation scope

PayPal Checkout and Gmail OAuth are external integrations that require local configuration. Carrier events are simulated. AI responses are advisory and depend on the configured provider. The public repository excludes local credentials, OAuth tokens, private runtime files, generated build outputs, and dependency directories; `.env.example` provides configuration placeholders.
