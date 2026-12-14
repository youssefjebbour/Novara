# Five independent business microservices

NOVARA now has **five business microservices**, plus API Gateway. This is a functional extraction of existing responsibilities into separately built and deployed applications. Product's two replicas still count as one service. Common is a transport library; MySQL, Redis and Nacos are infrastructure.

| Business service | Discovery name | Private port | Responsibility and data |
|---|---|---:|---|
| User | `novara-user` | 8082 | Identity, accounts, roles, sessions; `novara_user` |
| Product | `novara-product` | 8083 / 8084 | Catalog, inventory, reservations and media; `novara_product` |
| Order | `novara-order` | 8085 | Checkout, orders, simulated payment and fulfillment, authoritative reporting projections; `novara_order` |
| Analytics | `novara-analytics` | 8086 | Report assembly, complete daily series, cross-service counts and enriched best-seller rankings; stateless, no database credentials |
| AI Assistant | `novara-assistant` | 8087 | Private chat history, usage controls, business context and answer generation; `novara_assistant` |

Gateway (`novara-gateway`, internal 8080) is a sixth application service. Each business service has its own Spring Boot application, Maven module, executable JAR, Dockerfile, configuration, tests and Nacos registration. They depend on Common contracts, never another business service's JAR.

## Runtime boundaries

The browser URLs are unchanged. Gateway routes `/api/admin/analytics/**` and `/api/products/best-sellers` to Analytics, and `/api/admin/assistant/**` plus `/api/ai/**` to Assistant. Order no longer hosts those controllers or the answer-generation implementation.

Analytics calls Order's authenticated reporting projections, User's customer count and Product's inventory/metadata APIs. It fills missing daily entries, enriches rankings, selects active storefront products and assembles the dashboard response. Source SQL stays with Order, which alone owns order/payment tables. Analytics therefore needs no replicated database or cross-schema grants.

Assistant verifies current sessions through User, saves chat in its private schema and calls Analytics, Order and Product through Feign. Only Assistant receives the external provider credential. A failed essential Order context read fails the request safely and preserves the question. Missing optional analytics/inventory data remains explicitly unavailable. Safe Markdown, progressive reply display, reduced motion and existing history behavior remain unchanged.

Commerce writes do not call Analytics or Assistant. An outage in either new service can affect its screens (and storefront best-seller recommendations for Analytics) while order management remains available. User, Product, Order, Nacos and storage remain dependencies of relevant existing flows; this is not a claim of complete high availability.

## Upgrade and history preservation

From the project directory:

```powershell
./scripts/start.ps1 -Build
```

`init-env.ps1` adds an independent `ASSISTANT_DB_PASSWORD` to an existing ignored `.env` without replacing other credentials. The build verifies the Maven reactor and frontends and builds images. Before final Compose startup, `prepare-assistant-db.py`:

1. Stops only this stack's Gateway, Order and Assistant to quiesce chat writers.
2. Starts its MySQL and provisions `novara_assistant` with a dedicated database user.
3. Starts Assistant long enough to apply its own Flyway V1–V3 migrations, then stops it during the transfer.
4. On the first cutover, exports the old chat tables into ignored `.runtime/`, copies all conversations, messages and usage leases in one transaction, compares the full source and destination rows, and records the import marker.
5. On later starts, sees the marker and skips copying. Renamed or deleted chats are never recreated from the legacy tables.

The final Compose startup starts all five business services and Gateway. Existing MySQL volumes, owner IDs, UUIDs, message/request/attempt IDs, full text and timestamps are retained. The source rows in Order remain untouched as rollback material; runtime services use only the Assistant copy. Order V4/V5 checksums remain unchanged. Assistant V1 creates history, V2 adds attempt fencing and V3 creates `assistant_imports`.

The helper refuses a partial legacy schema or divergent destination without a migration marker. If a previous run committed the copy but stopped before recording its marker, it resumes only when every destination row exactly matches the source; it never merges or overwrites differing histories. SQL reads and exports explicitly use UTF-8 to preserve multilingual chat text. If it fails, leave writers stopped, inspect the selected stack and preserve both copies. Do not delete volumes or blindly rerun data inserts. Once new chat activity exists in Assistant, returning to the old writer requires reviewed reconciliation of that activity.

Fresh databases are provisioned by `infra/mysql/init.sh`; the helper also supports older retained volumes. For a manually managed upgrade, run `python scripts/prepare-assistant-db.py` before the final Compose startup. The root credential is used only by local deployment tooling; no service receives it. Application accounts cannot read another service's schema.

For isolated tests, use `python scripts/prepare-test-env.py`, then `python scripts/prepare-assistant-db.py --test`, or run `./scripts/test.ps1`. The selected test stack uses separate credentials, ports and volumes. Do not run both stacks concurrently on a memory-limited host.

## Verification

Verified on **December 5, 2026 (Asia/Shanghai)** against the isolated test stack:

| Checks | Result |
|---|---|
| Maven reactor unit tests | 38 passed; all modules built successfully |
| Commerce and Assistant API suites | 20 + 4 passed |
| Process/storage and Assistant recovery suites | 3 + 1 passed |
| New service-boundary suite | 4 passed |
| Browser workflows | All 12 cases passed across the full run and focused rerun |
| Chat migration | One legacy conversation and two messages copied with full-row verification; subsequent startup preserved all destination rows exactly |

The full browser run initially passed 11 cases and exposed a synchronization issue in the assistant test helper: it could compare a partially revealed answer before the newly mounted reply finished typing. The helper now waits for the new answer and its completed state. All four assistant browser cases passed on rerun, including a real provider answer and persistence across refresh, logout and full browser restart. The other eight cases had passed in the full run.

The first outage run exposed slow Gateway connection failure handling. A two-second connection timeout was added, and all four boundary checks then passed. This timeout limits connection establishment, not the time allowed to generate an answer.

Local execution logs are retained in ignored `.runtime/five-services-*.log`. Earlier December 4 totals in other reports remain historical and are not evidence for this new boundary.

The development stack was then upgraded and started successfully. **Five existing conversations and 32 messages** were verified against the preserved source and reopened through the administrator API. A Unicode verification issue exposed by existing chat text was corrected by selecting UTF-8 explicitly; the interrupted copy resumed only after every destination row matched the source. Development checks confirmed all six logical Nacos registrations, Order/Analytics/Assistant destination ports 8085/8086/8087, public best-seller routing, and both frontend entry points.

The focused `tests/service_boundaries.py` suite checks service registration and actual destination ports, reporting authorization and source totals, protected internal routes, database isolation, migration markers and independent service outages. Existing commerce, assistant persistence/recovery and browser suites exercise the unchanged public contracts.

## Demonstrating the five services

Open the Novara namespace in Nacos and show **six logical registrations**: five business services plus Gateway. Open Product to show its two replicas separately. Point to the five modules under `backend/`, then demonstrate analytics and chat through their unchanged UI pages. The [video script](VIDEO_SCRIPT.md) keeps the seven-minute target and the teacher's recommended 5–8-minute range.

## Extension status — 12 December 2026

The service count remains five. Product adds replenishment; Order adds customer operations, receipts, promotions, email events and audits; Analytics adds business reporting; Assistant adds customer support, recommendations, demand forecasting and marketing alongside the existing business analyst. Assistant V4 persists feature associations and drafts. Both frontends add four-language interface localization. See [FEATURES.md](FEATURES.md). Earlier verification totals in this document remain historical and are not a full regression result for these additions.
