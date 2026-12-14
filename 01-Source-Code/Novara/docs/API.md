# API contracts

Default public base: `http://localhost:18080/api`; use the configured `GATEWAY_PORT` when it differs. Both React applications use same-origin `/api` and `/media` through Nginx → Gateway. Business services have no public ports in the development stack. JSON resource shapes preserve the reference UI contract. Commerce lists use `{content,page,size,totalElements,totalPages}`; assistant lists use the shapes documented below; errors use `{message,status,path,timestamp,fields}`. Filter-level authentication errors preserve `{message,status}`. Pages start at zero; maximum page size is 100.

Send `Authorization: Bearer <accessToken>` for protected operations. `X-Correlation-ID` accepts 1–80 letters, digits or hyphens; otherwise a fresh ID is generated. Gateway removes untrusted user/role/identity/internal-service headers. Services independently verify the bearer token and live session with User Service.

## Public/customer APIs

| Method | Path | Owner / behavior |
|---|---|---|
| POST | `/auth/register` | User: `{name,email,password}` → access/refresh tokens and profile, 201 |
| POST | `/auth/login` | User: `{email,password}` → access/refresh tokens and profile |
| POST | `/auth/refresh` | User: `{refreshToken}` → rotated token/session pair |
| POST | `/auth/logout` | User: revoke refresh session and its access token |
| GET/PATCH | `/me` | User: profile; patch `{name,phone}` |
| GET | `/me/sessions` | User: current user's active sessions; hashes/tokens never returned |
| DELETE | `/me/sessions/{id}` | User: ownership-checked revocation |
| GET | `/me/addresses` | Order: previous shipping snapshots |
| GET | `/products`, `/products/search` | Product: catalog filters and pagination |
| GET | `/products/{id}` | Product: active catalog detail and current available stock |
| GET | `/products/best-sellers` | Analytics: Order ranking + Product metadata through internal APIs |
| GET | `/categories` | Product: five-minute shared Redis cache |
| GET | `/categories/{id}/products` | Product: active products in category |
| POST | `/newsletter` | User: `{email}`, repeat subscription supported |
| POST | `/orders` | Order: distributed checkout, 201 only after known settlement |
| GET | `/orders/my-orders` | Order: current customer's orders |
| GET | `/orders/{id}`, `/orders/{id}/tracking` | Order: owned aggregate; another customer's ID yields 404 |
| GET | `/orders/checkout-status/{key}` | Order: ownership-protected durable checkout state and resulting order ID |
| POST | `/orders/{id}/cancel` | Order: `{reason}`, durable release/refund and idempotent completion |
| POST | `/orders/{id}/payment` | Order: `{simulation:"SUCCESS"|"DECLINE"}`, durable failed-payment retry |

Catalog query parameters: `q`, `category`, `minPrice`, `maxPrice`, `featured`, `page`, `size`, `sort`. Supported sorting: `name`, `price`, `createdAt`, `id`, with `,asc` or `,desc`. Inactive products are hidden publicly. Media upload URLs are local `/media/...` or HTTPS. Uploaded PNG/JPEG is validated, size/dimensions bounded and re-encoded to PNG.

```json
{
  "items": [{"productId":10,"quantity":1}],
  "address": {
    "recipient":"Demo Customer","phone":"4155550100",
    "line1":"120 Market Street","line2":"Apt 4","city":"San Francisco",
    "region":"California","postalCode":"94103","country":"United States"
  },
  "paymentMethod":"CARD",
  "simulation":"SUCCESS",
  "idempotencyKey":"a-unique-key-retained-until-the-outcome-is-known"
}
```

No client price, total, card number or CVV is accepted. Unknown request fields are rejected. A key reused with a changed request returns 409. A concurrent request while its same-key execution is running may return 409; retry the same key. A provider timeout returns 503, never a synthetic successful mutation. The original operation is still recoverable. `operationPending` on the order makes unresolved settlement visible. Poll checkout status or retrieve order history instead of submitting a new key.

## Administration

`A` = admin, `M` = manager, `S` = staff. The API enforces these independently of UI visibility.

| Method | Path | Roles |
|---|---|---|
| GET | `/admin/orders`, `/admin/orders/{id}` | A M S |
| PATCH | `/admin/orders/{id}/status` | A M S |
| POST | `/admin/orders/{id}/cancel` | A M |
| GET/POST | `/admin/products` | A M |
| GET/PUT/DELETE | `/admin/products/{id}` | A M |
| POST | `/admin/categories` | A M |
| PUT/DELETE | `/admin/categories/{id}` | A M; deletion requires an empty category |
| POST | `/admin/uploads` (`multipart/form-data`, `file`) | A M |
| GET | `/admin/inventory`, `/admin/inventory/movements` | A M |
| POST | `/admin/inventory/adjustments` | A M |
| GET | `/admin/customers`, `/admin/customers/{id}` | A M |
| GET | `/admin/payments`, `/admin/payments/{id}` | A M |
| GET/POST | `/admin/shipments` | A M S |
| PATCH | `/admin/shipments/{id}/status` | A M S |
| GET | `/admin/analytics/overview`, `/admin/analytics/revenue`, `/admin/analytics/orders` | A M |
| GET/POST/PATCH/DELETE | `/admin/assistant/conversations` and nested routes | A; ownership required for a conversation |
| GET/POST | `/admin/users` | A |
| PATCH | `/admin/users/{id}` | A |
| GET | `/demo/config`, `/demo/catalog` | A M |

Order filters: `q,status,paymentStatus,from,to,page,size,sort`; inclusive end dates. Analytics: `days=1..365`. Inventory: `q,lowStock`; movements: `productId,page,size`. Customer directory: `q`. Payments: `status`. Product DELETE deactivates while retaining history.

Mutation bodies preserve the original `Requests.java` DTOs. Product: SKU, name, description, price, optional compareAtPrice, categoryId, active, featured, specifications and 1–8 image URLs. Stock: `{productId,delta,reason}`. Fulfillment: `{status,note}`. Shipment: `{orderId,carrier,estimatedDelivery}`; update: `{status}`. Team creation: `{name,email,password,role}`; update: `{role,active}`. Team self-deactivation/role change and customer-to-staff conversion are rejected.

## Internal contracts

Only trusted service requests with `X-Internal-Token` can use these paths. They have no Gateway route; providing the header at Gateway does not create access.

| Service | Contract |
|---|---|
| User | `POST /internal/identity/verify` — live JWT/session/account verification |
| User | `GET /internal/users/{id}` — minimal active identity; `GET /internal/users/customer-count` |
| Product | `POST /internal/products/batch` — up to 100 product IDs in one metadata call |
| Product | `POST /internal/products/quote` — read-only authoritative quote, not a reservation |
| Product | `POST /internal/products/reservations/{id}` — idempotent atomic reserve + quote |
| Product | `GET /internal/products/reservations/{id}` — ledger status |
| Product | `POST /internal/products/reservations/{id}/finalize` — allocation confirmation |
| Product | `POST /internal/products/reservations/{id}/release` — idempotent compensation/cancellation |
| Product | `GET /internal/products/low-stock` — aggregate for Analytics Service |
| Product | `GET /internal/products/low-stock/details` — total active low-stock count and lowest-stock 20 products with thresholds |

Feign clients use `novara-user` and `novara-product`, with a two-second connect timeout and five-second read timeout. Provider IPs are never hardcoded. Correlation IDs cross service calls; logs identify the remote method/path without logging tokens or passwords.

## Service routing and internal reporting

Gateway routes `/api/admin/analytics/**` and `/api/products/best-sellers` to Analytics Service (8086), and `/api/admin/assistant/**` to Assistant Service (8087). Commerce routes retain their existing owners. Analytics overview/revenue/orders responses retain the same public shape and require ADMIN or MANAGER; best sellers remain public.

Internal-only reads, authenticated with `X-Internal-Token`:

| Service | Endpoint | Contract |
|---|---|---|
| Order | `GET /internal/orders/report?days=30` | Period source totals, `from`, `to`, sparse `daily` rows and statuses; days 1–365 |
| Order | `GET /internal/orders/rankings?days=30&limit=5` | Ranked `id`, `units`, line-item `revenue`; days 0–365 (0 = all time), limit 1–100 |
| Order | `GET /internal/orders/context` | All-time count/statuses and latest eight orders, without customer contact fields |
| Analytics | `GET /internal/analytics/overview?days=30` | Composed overview for Assistant, same metrics as the public admin report |

Analytics has no SQL connection. Order performs source queries locally; Analytics fills missing dates, enriches rankings through Product and combines customer/inventory counts. Unavailable required sources fail explicitly instead of creating zero values.

## AI Business Analyst

Base path: `/api/admin/assistant/conversations`. Every endpoint requires an authenticated `ADMIN`. The backend derives the owner from the verified session, never the body. Another administrator's conversation yields 404; unauthenticated requests yield 401 and non-admin roles yield 403.

| Method | Suffix | Request / response |
|---|---|---|
| GET | `?page=0` | Array of up to 50 owned conversation summaries |
| POST | empty | Create empty conversation; summary, 201 |
| GET | `/{id}?before={messageId}` | `{conversation,messages}`; newest/earlier 50 messages in chronological order |
| PATCH | `/{id}` | `{title}`; updated summary |
| DELETE | `/{id}` | Delete conversation and messages; 204 |
| DELETE | `/{id}/messages` | Clear messages, keep conversation; 204 |
| POST | `/{id}/messages` | `{content,requestId,days}`; persisted conversation detail |
| POST | `/{id}/messages/{messageId}/retry` | Retry latest unanswered question; conversation detail |

Conversation summaries contain `id`, `title`, `createdAt` and `updatedAt`. Messages contain `id`, `role`, `content`, `status`, `error`, `days` and `createdAt`. `status` is `pending`, `completed` or `failed`. The owner ID is not editable through these APIs. The client requests another page when 50 items are returned.

`id` and `requestId` are UUIDs. Content must be nonblank and at most 2,000 characters; titles are nonblank and at most 120. `days` is an integer from 1 to 365. Invalid input yields 400. Reusing a completed request UUID with the same payload returns existing history; a changed payload or a conflicting active request yields 409. Admission/provider limits yield 429; missing provider configuration yields 503; provider transport or response failures normally yield 502. Safe errors never include credentials or provider payloads.

A question accepted for processing is committed before the provider call. Failure retains that question for retry; an admission rejection does not create a message. After an uncertain browser timeout, reload the conversation before retrying and retain the original request identity. Retry is limited to the latest unanswered question. Full answers are saved before returning JSON; the frontend typing effect does not change this API into a streaming endpoint.

These routes only change private chat records. They do not authorize any business mutation. See [data definitions, context limits and usage controls](AI_ASSISTANT.md).

## Extended commerce endpoints

All paths below are relative to `/api`. `C` means the signed-in customer and ownership is enforced; `A/M/S` are ADMIN/MANAGER/STAFF. Consult each controller’s request records for body fields.

| Method | Path | Access / owner |
|---|---|---|
| POST | `/orders/{orderId}/returns` | C; Order return application |
| GET | `/returns/my` | C; owned returns |
| GET | `/admin/returns` | A/M |
| POST | `/admin/returns/{id}/decision`, `/receive`, `/refund` | A/M; review, stock receipt and simulated refund |
| GET | `/receipts`, `/orders/{orderId}/receipt`, `/returns/{applicationId}/receipt` | Authorized owned receipt access; PDF endpoints |
| GET/PUT | `/notification-preferences` | Current user email preference |
| GET | `/admin/notifications` | A/M; status filter |
| POST | `/admin/notifications/{id}/retry` | A; failed delivery retry |
| POST | `/admin/notifications/{id}/send-test` | A; explicitly sends a controlled email; not a read-only check |
| GET | `/promotions` | Signed-in customer offers |
| GET/POST | `/admin/promotions` | A/M; list/create |
| PATCH | `/admin/promotions/{id}` | A/M; activation |
| GET/PUT | `/cart` | Current customer saved bag |
| POST | `/cart/restore` | Current customer restoration |
| GET | `/admin/cart-recovery` | A/M |
| GET/POST | `/support` | C; list/create |
| GET | `/support/{id}` | C; owned ticket |
| POST | `/support/{id}/messages` | C; owned ticket reply |
| GET | `/admin/support`, `/admin/support/{id}` | A/M/S |
| POST | `/admin/support/{id}/messages` | A/M/S; reply or internal note |
| PATCH | `/admin/support/{id}` | A/M/S; ticket state, priority and assignment |
| GET | `/loyalty` | Current customer balance and history |
| POST | `/loyalty/redeem` | Current customer; points and requestId |
| GET | `/admin/loyalty` | A/M |
| GET | `/tracking`, `/tracking/{id}` | C; owned shipments |
| GET/POST | `/admin/shipments/{id}/timeline` (GET), `/admin/shipments/{id}/events` (POST) | A/M/S |
| GET | `/admin/audit` | A; optional q filter |
| GET | `/admin/analytics/business` | A/M; Analytics, days parameter |
| GET | `/admin/replenishment` | A/M; Product |
| POST | `/admin/replenishment/suppliers`, `/admin/replenishment/orders` | A/M |
| POST | `/admin/replenishment/orders/{id}/status`, `/receive` | A/M |
| PUT | `/admin/replenishment/thresholds/{id}` | A/M |
| GET/POST | `/ai/{feature}/conversations` | Assistant; CUSTOMER for support/recommendations, ADMIN for forecast/marketing |
| GET | `/ai/{feature}/conversations/{id}` | Same role and conversation owner |
| POST | `/ai/{feature}/conversations/{id}/messages` | content, requestId, optional productId/tone/language; selected product required for forecast/marketing |
| GET/POST | `/ai/marketing/drafts` | ADMIN; owned draft list/save |

Checkout accepts `couponCode` in addition to the baseline example; authoritative discount/eligibility checks remain on the server. Public language switching is entirely frontend presentation state and adds no API endpoint. The current development API base is `http://localhost:18081/api`; 18080 remains the environment template default.
