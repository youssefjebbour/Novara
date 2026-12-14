# NOVARA feature inventory

Current implementation: 12 December 2026. This inventory describes implemented screens and services; historical test totals remain dated in the verification reports.

## Customer storefront

| Feature | Where to show it | Behavior |
|---|---|---|
| Catalog | Home / Products | Categories, search, filters, sorting, product details, images and availability |
| Account | Login / Register / Account | Authentication, profile, address history and owned orders |
| Shopping bag and checkout | Bag / Checkout | Quantity changes, server-validated prices, discounts, PayPal Sandbox approval, verified capture and duplicate-payment protection |
| Order history | Account → Your orders | Order details, status history, eligible cancellation, PayPal resumption and payment synchronization |
| Tracking | Account → Shipment tracking | Shipment information and delivery milestones; carrier operations remain simulated |
| Returns and refunds | Account → Returns & refunds | Customer applications and staff review, receipt and verified PayPal refund processing |
| PDF receipts | Account → Payment receipts | Persistent downloadable payment/refund receipts |
| Promotions | Account → Coupons & promotions | Available offers and checkout coupon support |
| Saved bag | Account → Saved bag | Saved items, restoration and abandoned-cart recovery |
| Support tickets | Account → Support tickets | Customer requests and replies; staff internal notes are separate from customer messages |
| Loyalty | Account → Loyalty rewards | Point balance, transaction history and redemption |
| AI support | Floating Ask NOVARA button on every storefront page; Account → AI customer support | Product browsing and questions grounded in catalog, owned orders and returns |
| AI recommendations | Account → Recommendations | Product suggestions using customer needs, catalog and purchase context |
| Newsletter | Storefront footer | Email subscription collection; this does not mean automatic marketing campaigns are sent |

## Administration

| Feature | Sidebar entry | Behavior |
|---|---|---|
| Overview and sales reports | Overview / Analytics | Store activity and report summaries |
| Order operations | Orders / Payments / Shipments | Order lifecycle, payment records and fulfillment |
| Catalog and stock | Products / Inventory | Products, categories, media, inventory adjustments and movement history |
| People and access | Customers / Team & access | Customer directory and role-controlled staff access |
| Returns | Returns & refunds | Review, receiving and refund workflow |
| Promotions | Coupons & promotions | Campaign creation and activation |
| Replenishment | Replenishment | Suppliers, purchase orders, receipts and stock thresholds |
| Delivery updates | Delivery events | Recorded shipment milestones |
| Recovery | Cart recovery | Saved/abandoned-cart overview |
| Customer care | Support tickets / Loyalty program | Staff replies, internal notes, ticket handling and customer loyalty records |
| Email | Email notifications | Queued events, delivery status, errors and failed-event retry |
| Business reporting | Business analytics | Additional commerce reporting through Analytics Service |
| Audit | Audit logs | Administrative action records; ADMIN only |
| AI business analyst | AI Assistant | Store questions, private persistent conversations, Markdown tables and period-aware reporting |
| AI demand forecasting | Demand forecasting | Selected-product historical demand and stock-based replenishment suggestions |
| AI marketing | AI marketing | Catalog-grounded content, editable and saved drafts; publishing is manual |

There are **five AI features**: business analysis, customer support, recommendations, forecasting and marketing. Customer AI features require CUSTOMER; admin AI features require ADMIN. Other staff access follows the roles enforced by each API.

## Four interface languages

Both frontends and authentication pages include a language selector: English (default), Arabic, Simplified Chinese and French. The choice persists in browser storage and a same-host cookie, including across localhost frontend ports. Arabic sets the document direction to RTL. Translation dictionaries are shipped locally; no translation service is called at runtime.

This is interface localization, not automatic translation of every stored value. Product names/descriptions, customer messages and saved AI answers retain their original content. Currency amounts and stored dates are not converted. AI marketing's output-language choice is a separate control.

## Customer email behavior

The local development deployment has live Gmail OAuth sending enabled. New eligible order/payment, shipment/delivery, return, support-ticket and abandoned-cart events are queued by Order Service. Delivery observes customer email preferences and the activation cutoff, and excludes reserved demo/test/invalid domains. The configured polling interval is 10 seconds; abandoned-cart detection is configured at 60 minutes, so reminders are not immediate.

Seeded `customer@novara.demo` is suitable for the shopping demo but cannot receive real email. Use a registered account with an address you control when demonstrating delivery. Provider acceptance is not a guarantee of inbox placement. No test messages were sent for the final live-email activation or this documentation update.

Email secrets stay in ignored `.env`; the submission includes placeholders only. Other machines must configure their own AI and Gmail access. See [operations](OPERATIONS.md).

## Scope and evidence

The application remains five business microservices plus Gateway, not one service per feature. New payments and refunds use the actual PayPal Sandbox APIs; no real money is transferred. Historical CARD/COD records are retained. Carrier actions remain simulated. AI suggestions depend on the external provider and should be reviewed. The 12 December localization build and read-only browser inspection covered language switching, persistence, Arabic direction and login labels; they do not constitute a new full regression run.

See [the five-minute product recording](VIDEO_SCRIPT.md), [the architecture/course recording](VIDEO_ARCHITECTURE_SCRIPT.md), and [verification history](VERIFICATION.md).

## Storefront access update — 14 December 2026

A floating Ask NOVARA button opens a compact AI support conversation on all storefront routes, including login. Guests are invited to sign in; customers can continue their latest saved support chat, start a new one or open full history. The popup and draft remain available during client-side navigation. Successful customer login and registration always redirect to the storefront homepage, regardless of the previous protected page. Admin login retains its existing destination behavior.
