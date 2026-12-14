# Rebuild baseline — 2026-11-27

Source reference: D:/E-commerce/OMS (read-only; initial git status clean).
Destination: D:/E-commerce/Novara-Microservices (initially empty).

The original is a JPA modular monolith with React storefront and administration workspaces. Source inspection covered the controllers, entity/repository model, migrations, authentication, catalog, checkout, payment, fulfillment, people, analytics, seed data, frontend routes/clients and browser tests.

Preserve BCrypt(12), 15-minute access tokens, hashed seven-day refresh sessions and rotation; current session/account/role checks. Preserve server-side prices, $100 free-shipping threshold / $9.95 shipping, declined card orders without allocation, COD collection on delivery, forward-only fulfillment, ownership-masked 404s, idempotent cancellation, and manager/admin cancellation restrictions.

Ownership: User owns users/auth_sessions/newsletter_subscriptions; Product owns categories/products/product_images/inventory/inventory_movements and reservation ledger; Order owns address/customer/item snapshots, orders/payments/payment_events/shipments/order_status_history and durable operations. No shared persistence entities or cross-schema joins.

Existing ports observed: 8080,8081,5173,5174,5175,3306,3307,5435,5436,6382,8025,1025. New public defaults: gateway 18080, storefront 15174, admin 15175, optional Nacos dashboard 18848. Existing Docker projects novara/taskflow/chatapp are never managed by this repository.

Milestones: baseline; independent services and UI integration; durable distributed operations and infrastructure; tests/runtime evidence and documentation. No milestone is marked complete before relevant checks pass.
