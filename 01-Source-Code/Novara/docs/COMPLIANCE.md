# University requirement compliance matrix

Runtime results and limitations are recorded in [VERIFICATION.md](VERIFICATION.md). Source/configuration alone is not counted as runtime proof.

| Acceptance criterion | Implementation | Reproducible evidence |
|---|---|---|
| Five independent business services + Common | User, Product, Order, Analytics and Assistant executable JARs; transport-only Common | Maven reactor, independent Dockerfiles, healthy containers and separate Flyway histories |
| Spring Boot + Spring Cloud | Boot 3.5.16, Cloud BOM 2025.0.0, Alibaba BOM 2025.0.0.0, Java 21 | Successful Maven verification and real service startup |
| Nacos discovery | Six logical names (five business services plus Gateway) in explicit Novara namespace; no provider IPs in clients | API test 01; live demonstration registry query |
| OpenFeign | Order → User customer validation and Order → Product reservation/finalization | Correlated `FEIGN` logs for a successful checkout |
| Spring Cloud Gateway | `lb://` routing, route specificity, header sanitation, error responses | API test 01; browser proxy tests; no public business ports in development |
| Sentinel | Protected catalog read, QPS rule, exception-count breaker, explicit degraded response | API test 11 and `demonstrate.py --outage` show failure, block and recovery |
| Spring Cloud LoadBalancer | Logical-name Gateway/Feign clients; Product on 8083 and 8084 | Repeated real responses contain both `X-Service-Instance` values |
| Redis / Spring Cache | Shared `categories` cache, 300-second TTL, after-commit eviction | Test 09 and live hit/miss counters, TTL and create/update/delete invalidation |
| JWT + authorization | BCrypt(12), short-lived JWT, hashed refresh sessions, live role/status/revocation | API tests 02 and 15; protected admin and ownership checks |
| Business workflow with two remote calls | Durable checkout invokes User and Product before settlement | Real storefront checkout, aggregated response and correlated remote call logs |
| Validation and state transitions | Stock/price validation, payment rules, forward-only fulfillment, durable cancellation | API tests 03–08, 18–20 and browser customer/staff workflow |
| Aggregated responses | Order/customer/items/payment/history; analytics/best sellers use batch Product data | API test 14; checkout JSON and dashboard |
| Two provider instances on different ports | Shared Product DB, Redis and media; separate processes | Test 01, cross-instance test 05 and shared-upload restart test |
| Observable cache hit | Redis counters + `CATEGORY_CACHE_MISS` log | Test 09; repeat `/api/categories` through Gateway |
| Nacos dynamic configuration | Refresh-scoped nonsecret message in `novara-product.yml` | Test 10; both instances change without restart |

## Frontend acceptance

| Requirement | Evidence |
|---|---|
| React / at least two views | Original storefront and OMS applications retained; 22 route layouts checked |
| All backend HTTP through Gateway | Same-origin `/api` and `/media`; Nginx upstream is Gateway; browser request-origin assertions |
| Loading and errors | Original reusable loading/error components; checkout retains its key and reconciles pending outcomes |
| Functional equivalence | Registration/profile, shopping, checkout/history, product/category/inventory, orders/payment/shipment/customer/team/analytics, newsletter and uploads |
| Original visual experience | Original components, styles and media retained; desktop/tablet/mobile rendering checks |

## Additional project requirements

| Area | Implementation / validation |
|---|---|
| Independent schemas and credentials | `novara_user`, `novara_product`, `novara_order`, `novara_assistant`; Analytics has no database; cross-schema access denied |
| No shared persistence | Separate Model/Repositories/migrations; external identifiers and historical snapshots |
| Durable coordination | Checkout and mutation ledgers, request hashes, local transactions, named execution locks, crash leases and scheduled recovery |
| Unknown network outcomes | 503/pending state, idempotent replay; no successful inventory/payment fallback |
| Safe compensation | Reservation/release ledger, tombstones, duplicate-release tests and actual crash recovery |
| Original OMS untouched | Read-only inspection only; no original mounts, connection strings or Compose operations; final Git/container check |
| Isolated deployment | `novara-ms` / `novara-ms-test` networks, volumes, credentials and loopback ports; startup health dependencies |
| Realistic seed | Original catalog/media/identities; 30 orders created through Gateway with mixed lifecycle/payment states |
| Reproducibility | Locked dependencies, HTTPS Maven settings, operational scripts, clean-environment instructions |
| AI business analysis | Independent ADMIN Assistant service; Analytics composes reports from Order/User/Product APIs |
| Private persistent history | MySQL owner-scoped conversations/messages, timestamps, CRUD and bounded conversational context; refresh/logout/browser restart verified |
| Assistant safety and recovery | Backend credentials, ownership-masked 404, quotas/timeouts, saved failed questions, idempotent requests and stale-attempt protection |
| Assistant interaction | First OMS sidebar item, safe Markdown, responsive history and progressive reply display; reduced-motion and manual-scroll behavior checked |
| Deliverables | Architecture/sequence diagrams, schema/API/operations/migration guides, testing evidence, demonstration and 12-slide outline |

The payment processor and carrier are simulations matching the reference. The local deployment is not claimed to be an internet-hardened production release. See operations and verification for the explicit boundary.

The assistant is an additional NOVARA capability, not a claim that the original course rubric mandates AI. Its [verification report](AI_ASSISTANT_VERIFICATION.md) records live grounding and persistence checks separately from simulated provider errors and the later focused typing checks. Reports based on unavailable traffic, margin or prior-period data are outside its current scope.

## Current feature coverage

The feature inventory now includes returns/refunds, PDF receipts, email notifications, promotions, replenishment, delivery events, saved-cart recovery, support tickets, loyalty, audit logs and business analytics, plus five AI experiences and four interface languages. See [FEATURES.md](FEATURES.md) for screens and limitations. These additions do not change the five-service ownership model.

The new five-minute product script is a feature overview. The preserved [seven-minute architecture script](VIDEO_ARCHITECTURE_SCRIPT.md) retains Nacos registration, a full login-to-checkout flow, governance demonstrations and code explanation required by the recorded course brief. Earlier test totals and route counts remain dated evidence; no full regression or email-send test was run for this documentation update.
