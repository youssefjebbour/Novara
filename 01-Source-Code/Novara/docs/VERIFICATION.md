# Verification report — baseline and AI Assistant extension

**Architecture update, December 5:** the application now contains five business services. Assistant was extracted into its own process/schema and Analytics into a stateless reporting process. The December 4 and November results below describe the earlier architecture; paths and ownership in those historical inventories reflect that date. See [current architecture, migration and verification](FIVE_SERVICES.md).

## December 5, 2026: five business services

The current implementation passed **38 unit tests, 24 API tests, 4 recovery tests and 4 new service-boundary tests**. All **12 browser cases** passed across the full run and the focused Assistant rerun after fixing the test's wait for typing completion. Chat migration and repeat-start preservation were also verified. See [current results and qualifications](FIVE_SERVICES.md#verification).

## December 4, 2026: AI Assistant extension

The assistant delivery was verified with **32 backend unit tests, 24 API tests, 4 recovery tests and 12 browser tests passing**. The API total comprises 20 commerce checks and 4 assistant checks; recovery comprises 3 existing process/storage checks and 1 assistant failure/persistence check. Both frontend builds, affected images and Compose configuration validation passed.

Assistant evidence covers real provider answers grounded in current order counts, ADMIN authorization, all ownership operations, conversation CRUD, pagination, saved failures, usage limits, context continuation and persistence after refresh, logout/login and complete browser restart. Existing checkout, inventory, fulfillment and 66 route/viewport combinations also passed. The sequential browser rerun passed after an earlier run overlapped an outage check. See [full assistant results and limitations](AI_ASSISTANT_VERIFICATION.md).

The later fast-typing enhancement passed a separate Admin build and focused normal/reduced-motion browser checks for progressive display, full completion, scrolling, navigation and instant history. It did not trigger a new full backend regression run. Documentation-only edits likewise do not count as new runtime verification.

## November 27, 2026: preserved baseline evidence

The dated evidence below remains the original baseline; its commit IDs, transaction counts and screenshots are historical, not current live totals.

Verified in Windows/PowerShell with Docker, Java 21, Maven 3.9.9, Node 24, Python and installed Chrome. Dates in this report use Asia/Shanghai; Java log timestamps marked `Z` are UTC. Implementation checkpoint: **4d5adba**. Initial read-only reference checkpoint: **e18cbc5**.

## Executed tests

| Verification | Result | Evidence |
|---|---|---|
| Maven reactor / unit tests | **18 passed**, zero failures, errors or skips; all six reactor entries successful | [unit-tests.json](evidence/unit-tests.json) |
| Real distributed API suite | **20 passed in 76.875 seconds** | [tests.txt](evidence/tests.txt), [integration.json](evidence/integration.json) |
| Process kill and persistent storage | **3 passed in 101.580 seconds** | [tests.txt](evidence/tests.txt), [recovery.json](evidence/recovery.json) |
| Preserved browser workflows | **7 passed in 1.9 minutes** | [tests.txt](evidence/tests.txt) |
| Additional browser response-loss recovery | **1 passed in 9.4 seconds** | [tests.txt](evidence/tests.txt) |
| Frontend production builds | Storefront and OMS production bundles built and served by Docker/Nginx | Running browser tests use those production images |
| Responsive checks | **66 route/viewport combinations**: 22 routes × 1440/768/390 px | Browser layout case; `.runtime/screenshots` |
| Scripted live demonstration in test stack | Discovery, checkout, Feign logs, both providers, cache, configuration, outage and circuit recovery all verified | [demonstration-test.json](evidence/demonstration-test.json) |

The browser result consists of the complete seven-case preserved workflow run plus one subsequently added, independently executed response-loss case. The latter discards the response from a real successful checkout, reloads the page, and asserts that the existing order is recovered with **one POST submission**. No test was skipped or changed to accept a failed business outcome.

The PowerShell scripts parse successfully; Python scripts/tests compile. The staged implementation was scanned against the actual local signing, internal-service, database and demo secrets: no matches. `.env`, `.env.test`, browser traces and local runtime artifacts are ignored by Git.

## Development system left running

The isolated test stack was stopped after verification. The development stack was started, all **ten persistent services became healthy**, 30 demonstration orders were seeded through Gateway, and the complete live demonstration (including Sentinel outage/recovery) passed again against development. There are **31 demo orders** after that additional verified checkout. See [development container health](evidence/development-containers.json) and [live development evidence](evidence/demonstration-development.json).

| Container | Role / schema | Port |
|---|---|---|
| novara-ms-user | Identity; `novara_user` | 8082, private |
| novara-ms-product-1 | Catalog/inventory; `novara_product` | 8083, private |
| novara-ms-product-2 | Second catalog/inventory provider | 8084, private |
| novara-ms-order | Checkout/payment/fulfillment; `novara_order` | 8085, private |
| novara-ms-gateway | Only public backend ingress | localhost:18080 → 8080 |
| novara-ms-storefront | Preserved React shopping application | localhost:15174 → 80 |
| novara-ms-admin | Preserved React OMS application | localhost:15175 → 80 |
| novara-ms-mysql | Dedicated MySQL with three restricted users | 3306, private |
| novara-ms-redis | Shared category cache | 6379, private |
| novara-ms-nacos | Registry and refreshable configuration | localhost:18848 → 8848 |

The additional `novara-ms-nacos-init` job exited successfully after namespace initialization. All host mappings bind to loopback. Business service ports are not published in development.

Development screenshots were captured after the live demonstration and visually checked: [storefront desktop](screenshots/storefront-1440.png), [storefront mobile](screenshots/storefront-390.png), [OMS desktop](screenshots/administration-1440.png), [OMS mobile](screenshots/administration-390.png). Regenerate them with `node scripts/capture-demo.mjs` once the development stack is healthy.

Final read-only preservation checks confirmed the original `D:/E-commerce/OMS` Git status is **clean** and its database, backend, storefront and admin containers remain running. Their original start times and health are recorded in [original-preservation.json](evidence/original-preservation.json). No original Compose resources were managed by the new scripts.

## Observed distributed behavior

- **Discovery and balancing:** Nacos registered `novara-gateway`, `novara-user`, `novara-product` and `novara-order`. Gateway requests reached Product instances on both **8083 and 8084**, as proven by response headers, not merely container count.
- **Two real remote dependencies:** A successful checkout's shared correlation ID appears on `GET /internal/users/4`, `POST /internal/products/reservations/{id}` and `/finalize` in the Order logs. The resulting aggregate includes customer, item snapshots, authoritative prices and known payment state.
- **Concurrency:** Eight concurrent customers competing for one available unit produced **one HTTP 201, seven HTTP 409s and zero remaining stock**. Concurrent reuse of one customer/key produced one persisted order and one allocation.
- **Timeout safety:** Checkout, cancellation and payment retry returned 503 while Product was paused. Orders did not falsely show completed cancellation or successful payment; recovery later completed them and restored/deducted stock once.
- **Compensation:** Multiline failures, repeat release, released-reservation tombstones and durable COMPENSATING recovery passed.
- **Actual crash:** The Order process was killed with SIGKILL during a real HTTP checkout after the durable operation and lease existed. Restart plus lease expiry recovered a paid order; exactly one order and one stock deduction remained.
- **Shared storage:** Uploaded image bytes had the same SHA-256 through both Product ports before and after both processes restarted. MySQL restart retained User/Product/Order record counts and the applications reconnected successfully.
- **Redis:** The final API run observed hits **135 → 136** and misses **15 → 16**. Creation, update and deletion each evicted the category cache. The scripted demonstration also checked its positive TTL at or below 300 seconds.
- **Sentinel:** Actual Product outages produced `PROVIDER_UNAVAILABLE`, then `SENTINEL_BLOCKED` with `protection:CIRCUIT_OPEN`, followed by `LIVE_PROVIDER` after recovery. Logs recorded CLOSED → OPEN → HALF_OPEN → CLOSED. A unit test additionally proves that blocked calls do not invoke Product.
- **Nacos refresh:** Both Product instances returned the same newly published nonsecret message without a restart.
- **Security:** Anonymous admin access returned 401; customer admin access 403; another customer's order returned 404; internal routes were inaccessible through Gateway. Refresh rotation, logout/session revocation, current account/role changes and cross-schema grant denial all passed.

## Defects found and corrected during verification

1. Nacos client/server default-namespace ambiguity: both discovery and configuration now use explicit `novara-ms`, initialized by Compose.
2. Alibaba BOM selected an old Flyway line: dependency management restores Boot's Flyway version; independent MySQL 8.4 migrations validated successfully.
3. Immutable category-list serialization: Redis uses an explicit typed JSON serializer.
4. Test browser origins differed from development ports: Compose derives allowed origins from each stack's frontend ports.
5. Browser heading locator matched the footer too: it now targets the intended level-one page heading.
6. Sentinel evidence depended on a fixed request count and implicit exception context: exceptions target the explicit resource entry, responses distinguish circuit versus rate limiting, and checks wait for the observable open circuit within a bounded sequence.

Earlier unsuccessful runs were used to repair these issues. The results above are from the successful verification runs, not inferred from dependency declarations or a build alone.

## Scope and remaining limitations

- Payments, refunds, cash collection and carrier operations are simulations matching the original application; no external payment gateway or carrier is integrated.
- This is a production-style **local coursework deployment**, not an internet-hardened release. Nacos is unauthenticated but loopback-bound; private Docker traffic uses service tokens rather than mTLS. Networked deployment needs the hardening described in [OPERATIONS.md](OPERATIONS.md).
- A single dedicated MySQL server, Nacos server, Redis server and shared media volume remain infrastructure availability limits. Two Product processes demonstrate load balancing, not high availability for every dependency.
- Concurrency/fault tests verify the exercised invariants. They are not a capacity benchmark or exhaustive model checking of every failure ordering. Network loss beyond these cases still requires operational monitoring and reconciliation.
- Original customer/order data is not silently imported. The system uses independent seed data and 30 real demonstration transactions; [MIGRATION.md](MIGRATION.md) documents a reviewed staging import procedure.
- Demo transactions retain their real creation timestamps. Historical analytics are therefore concentrated on the day of seeding; they are not fabricated as historical sales.
- Browser traces can include credentials/session tokens and remain local/ignored. Only reviewed nonsecret JSON/log excerpts are included in this report.

Reproduce verification with [TESTING.md](TESTING.md), present it with [DEMONSTRATION.md](DEMONSTRATION.md), and map each criterion using [COMPLIANCE.md](COMPLIANCE.md).

## 12 December 2026 feature and documentation status

The implementation now includes the extensions listed in [FEATURES.md](FEATURES.md). During localization work, both frontend production images built successfully and both containers reported healthy. Read-only browser inspection observed English, Arabic, Chinese and French switching, a saved choice across refresh/frontend ports, Arabic RTL layout, and translated storefront/login labels. This is limited UI/build evidence, not a new full regression pass.

Gmail OAuth was renewed and live event delivery configured. No controlled test email was sent for final activation, and configuration alone does not prove inbox receipt. The documentation/report refresh did not execute application tests, send messages, create orders or change customer records. Existing evidence files and historical totals above are retained with their original dates.
