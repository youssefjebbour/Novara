# Database ownership

One **dedicated** MySQL 8.4 instance hosts four active schemas with four independent credentials. The original database, users, volumes and containers are never reused. `infra/mysql/init.sh` creates schemas and per-schema grants; each stateful application's Flyway initializes its own tables. The commerce services validate JPA entities; Assistant uses JDBC. Analytics is stateless and has no database credentials.

| Schema | Tables |
|---|---|
| novara_user | users, auth_sessions, newsletter_subscriptions, flyway_schema_history |
| novara_product | categories, products, product_images, inventory, inventory_movements, reservations, reservation_items, flyway_schema_history |
| novara_order | addresses, orders, order_items, payments, payment_events, shipments, order_status_history, checkout_operations, order_mutations, flyway_schema_history; retained legacy assistant tables for rollback |
| novara_assistant | assistant_conversations, assistant_messages, assistant_limits, assistant_imports, flyway_schema_history |

`users.id` appears only as an external scalar in Product and Order. Order stores an embedded **snapshot value**, not a User JPA entity or User repository. Order items retain product ID, SKU, name, image and price snapshots. Only relationships within the owning schema have foreign keys.

## Invariants

- Unique email, SKU, category slug, order number, tracking number and hashed refresh token.
- Unique `(customer_id,idempotency_key)` in both orders and checkout operations.
- One inventory row per product; quantity cannot be negative; optimistic version plus pessimistic row locking.
- Reservation ID primary key and `(reservation_id,product_id)` allocation records.
- Prices `DECIMAL(12,2)`; quantities positive; one payment and at most one shipment per order.
- Payment events and fulfillment history append to the audit trail.
- UTC timestamps; immutable address snapshots; no cross-schema views, joins or foreign keys.

Reservation states: `NEW`, `RESERVED`, `FINALIZED`, `RELEASED`. Product locks the reservation row first, then products in ascending ID order, then inventory. Reservations snapshot authoritative prices and deduct available stock in the same local transaction. Release restores each line once and transitions to `RELEASED`. Finalized allocations can be released only by an authorized internal coordinator; public clients cannot reach these endpoints.

Checkout operations store the customer-scoped key, canonical request hash, original JSON, state, order ID, error, lease owner/expiry and timestamps. Mutation operations store order/actor references, actor name snapshot, mutation kind, reservation ID, result, state and crash lease. Order row flags prevent fulfillment while a mutation is unresolved.

## Initialization and recovery

Do not edit an applied migration. Add the next numbered migration under the owning service. Startup ordering is MySQL/Redis/Nacos → namespace initialization → business services → Gateway → frontends. Product instance 1 performs optional development seed; instance 2 starts after it is healthy and never seeds.

The isolated `novara-ms-test` stack has its own MySQL data volume and the same independently initialized schema names. Its credentials cannot access another service's schema; the integration suite checks denied access explicitly. Test-only business ports bind to loopback and are absent from the development Compose configuration.

To inspect pending work without exposing secrets:

```powershell
docker exec novara-ms-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -D novara_order -e "SELECT id,state,order_id,updated_at FROM checkout_operations WHERE state NOT IN (\"COMPLETED\",\"FAILED\")"'
```

Restore provider/database availability and let recovery run. Do not manually add stock or delete an unresolved operation: that can contradict a committed reservation. Keep the original operation ID and reconcile its Product ledger. For backup, take consistent backups of all four active schemas and the media volume while writes are quiesced; restore the matching sets together.

## Assistant history

Assistant Service owns live chat data in `novara_assistant`. Its V1 creates history/limits, V2 adds attempt identifiers, and V3 records the one-time legacy import. Order V4/V5 remain unchanged as historical migrations; their old tables are no longer used by application code. User IDs remain external scalar references, not cross-schema foreign keys.

| Table | Stored data and constraints |
|---|---|
| `assistant_conversations` | UUID, owner user ID, title and UTC creation/update timestamps; owner/update index for history listing |
| `assistant_messages` | Conversation ID, request UUID, role, full text, pending/completed/failed status, selected period, timestamp and safe failure text; conversation foreign key with cascading delete; unique conversation/request/role tuple |
| `assistant_limits` | Per-owner request window, count, active-until timestamp and attempt identity for admission across service replicas |

Assistant V2 adds `attempt_id` to messages and `active_attempt` to limits. Completion checks those identifiers so an older request cannot overwrite a newer retry or release its lease. A deleted/cleared conversation cannot be recreated by a late response.

The user message commits before business-data retrieval and the external call. Successful replies commit separately; failed calls retain the user's question. Complete history stays in MySQL even when only recent messages are sent as conversational context. Browser state is a display cache, so signing in again restores the same account's conversations. A typing animation never changes or truncates the saved answer.

Include the three chat tables plus `assistant_imports` in Assistant backups, together with the corresponding User IDs. Keep existing named volumes through restarts and upgrades. Explicit owner deletion removes history; ordinary logout does not. Do not edit applied migrations or delete volumes to resolve schema errors. See [assistant behavior](AI_ASSISTANT.md) and [upgrade/import guidance](MIGRATION.md).

The upgrade helper quiesces Gateway, Order and Assistant, lets Assistant apply Flyway, copies legacy chat rows transactionally, compares full copied rows and records a one-time import marker. It retains original Order rows and an ignored SQL export for rollback; later startups never replay them. See [cutover procedure](FIVE_SERVICES.md#upgrade-and-history-preservation).

## Extension migrations

Applied SQL migrations remain immutable. The following source migrations extend the earlier schema inventory; each stays under its owning service.

| Service / migration | Added tables or change |
|---|---|
| product-service / `V3__stock_receipts.sql` | `stock_receipts` |
| product-service / `V4__replenishment.sql` | `suppliers`, `purchase_orders` |
| order-service / `V6__returns_refunds.sql` | `return_applications`, `return_items`, `refunds`, `return_history` |
| order-service / `V7__notification_outbox.sql` | `notifications`, `notification_preferences` |
| order-service / `V8__receipt_archives.sql` | `receipt_archives` |
| order-service / `V9__return_receiving.sql` | Alters existing tables; see migration SQL |
| order-service / `V10__promotions.sql` | `promotions`, `promotion_redemptions` |
| order-service / `V11__customer_operations.sql` | `support_tickets`, `support_messages`, `loyalty_accounts`, `loyalty_transactions`, `customer_carts` |
| order-service / `V12__audit.sql` | `audit_logs` |
| order-service / `V13__shipment_tracking.sql` | `shipment_events` |
| order-service / `V14__customer_email_events.sql` | Alters existing tables; see migration SQL |
| assistant-service / `V4__commerce_ai.sql` | `ai_features`, `ai_drafts` |

Order V14 permits notification events without an order reference and tracks cart reminder cycles. Product replenishment and Assistant feature data stay in their existing private schemas. Interface language preferences use browser storage/cookies rather than new SQL tables.
