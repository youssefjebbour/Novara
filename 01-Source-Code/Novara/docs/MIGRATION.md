# Migration and data import

The new application initializes independently from Flyway and curated catalog/media files. It never connects to the original OMS database at runtime. No automatic importer writes to or stops the original project.

For an authorized data migration, perform these steps on **read-only exports** and restore into a separate staging copy of the new stack first:

1. Capture a consistent original database export and uploaded-media copy without changing the original source. Record the extraction time and row counts. Keep the originals immutable.
2. Initialize the User, Product and Order commerce schemas through their own Flyway histories, plus the separate Assistant schema. Analytics is stateless. Disable development seed for the import target.
3. Import `users` into User with stable IDs and existing BCrypt hashes. Import newsletter subscriptions. Do **not** migrate live authentication sessions; require users to sign in again with new signing credentials.
4. Import categories, products, images and inventory into Product. Preserve IDs, SKU uniqueness, stock balances and movement history. Replace cross-service actor foreign keys with actor ID/name snapshots. Copy media into the new project's media volume, never mount the original volume for writes.
5. Import orders, items, addresses, payments, events, shipments and history into Order. Flatten user details into customer snapshots and product image URLs into item snapshots. Drop external foreign keys and retain external scalar IDs. Preserve financial totals and UTC timestamps exactly.
6. For each still-allocated imported order, create a **FINALIZED** Product reservation and allocation ledger with a deterministic import ID. Link `orders.reservation_id` to it. Do not deduct imported stock again: the exported available balance already reflects those allocations. Cancelled/declined orders must not acquire allocations.
7. Import settled orders with `operation_pending=false`. For any in-flight source transaction, reconcile the actual payment/inventory outcome first; do not invent a successful state. Durable coordinator entries for settled imported orders can be marked completed with their historical request hash/key, using an explicitly documented import request representation.
8. Validate counts and totals: user/product/order counts, per-product balance, allocated quantities, payment totals by status, refund totals, unique keys, foreign keys within each schema and ownership checks. Compare a sample of orders at every lifecycle stage against the immutable export.
9. Rehearse cancellation and failed-payment retry on staging copies, verifying exactly-once stock restoration. Run the integration suite against isolated test fixtures, not imported customer data.
10. Cut over only after a reviewed import report and backups. The original remains runnable. Rollback is a routing/deployment decision; do not merge newly created orders into the old database by ad hoc joins.

The delivered seed flow deliberately creates new development orders through Gateway rather than masquerading them as migrated historical business data. The migration is a documented operator procedure, not an untested promise that arbitrary production dumps can be safely auto-imported.

## Upgrading from three to five business services

Use the [five-service cutover procedure](FIVE_SERVICES.md#upgrade-and-history-preservation). User, Product and Order keep their commerce data and migrations. Analytics is a new stateless process. Assistant owns `novara_assistant`, and the startup helper copies former Order chat records once after stopping chat writers. It preserves UUIDs, IDs, owner IDs, timestamps, full content and request/attempt identity. Matching User identities remain mandatory; no chat is reassigned to a default administrator.

Order V4/V5 are historical and must not be edited or removed. Assistant has independent V1–V3 migrations. The old Order chat tables and a local ignored SQL export are retained for rollback; the new service never reads those tables. An import marker prevents deleted or renamed chats from being resurrected on later startup. An unmarked destination can resume only if every row matches the preserved source exactly; differing data stops the upgrade without merging histories. SQL transfer verification uses UTF-8 explicitly.

Keep database volumes. Do not roll back to the old writer after new chat activity without reconciling that activity. On staging, verify ownership, history, rename/clear/delete, continuation, failed-answer recovery and separate service outages. The frontend typing effect requires no data conversion.

## December 12 extension upgrade

Retain named volumes and apply each service’s new Flyway migrations on startup: Product through V4, Order through V14, Assistant through V4. Do not copy tables across schema owners or edit previously applied SQL. Keep receipt archives, notification/preferences, support/loyalty/cart data, replenishment and AI drafts in backups alongside existing commerce/chat data. Set the mail activation cutoff deliberately before enabling live sending so historical queued events are not mailed. Translation dictionaries are frontend assets and require no SQL migration.
