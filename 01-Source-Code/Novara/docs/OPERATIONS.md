# Environment and operations

## Configuration

`.env.example` contains placeholders. `scripts/init-env.ps1` creates unique local secrets without overwriting existing configuration. `.env` and `.env.test` are ignored by Git.

| Variable | Use |
|---|---|
| MYSQL_ROOT_PASSWORD | Dedicated MySQL initialization/administration |
| USER_DB_PASSWORD / PRODUCT_DB_PASSWORD / ORDER_DB_PASSWORD / ASSISTANT_DB_PASSWORD | Four independent schema-only credentials; Analytics has none |
| JWT_SECRET | At least 64 characters, token issuer signing key |
| INTERNAL_TOKEN | Independent random service authentication secret |
| DEMO_SEED | Enable development users and curated catalog |
| DEMO_PASSWORD | BCrypt-hashed password for seeded development accounts |
| GROQ_API_KEY | Backend-only AI provider credential; empty disables answering without blocking commerce startup |
| GROQ_BASE_URL | Official HTTPS OpenAI-compatible provider endpoint; validated by Assistant |
| GATEWAY_PORT | Default 18080, loopback only |
| STOREFRONT_PORT / ADMIN_PORT | Defaults 15174 / 15175 |
| NACOS_PORT | Default 18848, loopback console/API |
| DB_URL / DB_USER / DB_PASSWORD | Per-service environment set by Compose |
| NACOS_SERVER_ADDR | Internal `nacos:8848`; discovered business URLs remain logical names |
| REDIS_HOST / REDIS_PORT | Shared private Redis, defaults `redis:6379` |
| API_PORT | Internal per-instance port |
| UPLOAD_DIR | Product media volume mount `/app/uploads` |
| CORS_ORIGINS | Exact browser origins; Compose derives them from frontend ports for each stack |

Changing initial MySQL passwords in `.env` does not change existing database users. Rotate credentials in MySQL and service configuration together. JWT key rotation invalidates existing access tokens; session/refresh revocation should accompany planned rotation. Never publish signing/internal/database secrets to Nacos examples.

## Containers and storage

`novara-ms-mysql`, `novara-ms-redis`, `novara-ms-nacos`, `novara-ms-gateway`, `novara-ms-user`, `novara-ms-product-1`, `novara-ms-product-2`, `novara-ms-order`, `novara-ms-analytics`, `novara-ms-assistant`, `novara-ms-storefront`, `novara-ms-admin` are persistent services. `novara-ms-nacos-init` is a successful one-shot namespace initialization job.

The network is `novara-ms-network`. Named volumes are prefixed `novara-ms_`: `mysql-data`, `redis-data`, `nacos-data`, `media-data`. Only Gateway, both frontends and the loopback Nacos management console have host ports. Product instances use internal ports 8083 and 8084 and share only their own schema/cache/media. User uses 8082 and Order 8085. Every long-running container has a health check and startup dependencies.

## Builds

Each service Dockerfile supports a complete Maven multi-stage build from the backend context. The faster `compose.local-build.yml` builds runtime images from already verified local JARs using narrow per-module contexts. `scripts/build.ps1` runs Maven tests, both frontend production builds and these image builds. `compose.test.yml` uses the resulting image tags with independent infrastructure and test-only loopback business ports.

For a single service JAR:

```powershell
mvn -B -gs backend/maven-settings.xml -s backend/maven-settings.xml -f backend/pom.xml -pl product-service -am package
```

An independently started service still requires its own database, Nacos and the infrastructure used by that service. It does not require another business service JAR or schema. Product/User/Order verify migrations rather than asking Hibernate to create tables.

## Security boundary

Gateway strips client-supplied identity and service headers. Each business service validates authentication and current authority; no identity header grants access. Internal APIs require a separate service token and have no Gateway route. MySQL grants deny cross-schema access.

This Compose deployment is for local coursework: infrastructure traffic is on a private Docker network, published ports bind to loopback, and the Nacos console has authentication disabled for the local demonstration. For networked deployment, enable Nacos authentication, Redis ACLs, TLS/mTLS at ingress and between services, managed secrets, encrypted backups, resource quotas and external observability. Do not expose this unauthenticated local Nacos management endpoint publicly.

## Recovery and availability

Keep the same checkout key on every retry. Inspect `/api/orders/checkout-status/{key}` or the customer's orders. Restart unavailable providers and let the scheduler reconcile. A failed remote call is never converted into a successful stock/payment response. A persisted `operationPending` order is not ready for fulfillment.

Stop/start preserves all data. No script issues unscoped Docker cleanup or stops another Compose project. On limited memory, stop `novara-ms` before running `novara-ms-test`, and stop the test stack before starting the demonstration stack.

## AI Assistant configuration and support

Set `GROQ_API_KEY` in ignored `.env` and use the provider endpoint shown in [AI Assistant configuration](AI_ASSISTANT.md#configuration-and-startup). Keep the existing backend selection settings; no provider credential belongs in a Vite variable, browser bundle, Nacos example, conversation or screenshot. Recreate Assistant after changing its environment:

```powershell
docker compose -p novara-ms -f compose.yml -f compose.local-build.yml up -d --no-deps --force-recreate --wait assistant
```

For source changes, use `./scripts/start.ps1 -Build`. The startup helper provisions `novara_assistant` and imports old chats once; Assistant Flyway applies V1–V4 (V4 adds commerce AI feature associations and marketing drafts). Analytics is stateless. See [upgrade and history preservation](FIVE_SERVICES.md#upgrade-and-history-preservation). Check migration success and service health before opening the assistant. Only ADMIN can use the business analyst; manager and staff accounts deliberately do not see that navigation item. The separate customer AI features are described below.

The assistant waits up to 30 seconds for the provider, with a five-second connection timeout. Browser requests allow 65 seconds. It admits one active request and six attempts per minute per administrator; provider quotas are separate and may reset daily. No automatic provider retry loop is used. Missing credentials, quota limits and outages preserve accepted questions and return safe errors. After a crashed attempt, the 90-second lease expires before retry is available.

Back up Assistant data separately from Order and retain matching User identities. The only explicit deletion paths are owner clear/delete operations. The visual typing effect runs after a complete answer is saved, so refresh or navigation during the effect does not lose the answer. See [troubleshooting](TROUBLESHOOTING.md#ai-assistant) for recovery checks.

`ASSISTANT_DB_PASSWORD` is an independent generated credential. `init-env.ps1` adds it to an existing ignored environment without replacing other values. Startup briefly stops Gateway, Order and Assistant for a safe database cutover, then starts all five business services. Direct Compose startup on an older volume must be preceded by `python scripts/prepare-assistant-db.py`; see the migration guide.

## Commerce extensions and live email — 12 December 2026

The persistent service list also includes `novara-ms-analytics` (8086) and `novara-ms-assistant` (8087). There are twelve long-running containers including both frontends and two Product instances, plus the one-shot Nacos initializer. The current developer Gateway port is 18081; read `.env` rather than assuming the template default 18080.

| Setting | Meaning |
|---|---|
| GMAIL_CLIENT_ID / GMAIL_CLIENT_SECRET / GMAIL_REFRESH_TOKEN | Backend OAuth credentials; never copy into reports or the submission |
| MAIL_DELIVERY_ENABLED | Enable notification dispatch |
| MAIL_LIVE_ENABLED | Deliver to the customer address instead of the controlled recipient |
| MAIL_TEST_RECIPIENT | Optional controlled destination when live mode is disabled |
| MAIL_SEND_AFTER | UTC activation cutoff; older queued events are skipped |
| MAIL_POLL_MS | Dispatch interval; current development value 10000 |
| CART_ABANDONED_MINUTES | Inactivity threshold; current development value 60 |
| MAIL_STOREFRONT_URL | Customer link base URL; local default http://localhost:15174 |

Live Gmail sending is enabled in the developer’s ignored environment. Dispatch respects notification preferences, excludes reserved demo/test/invalid domains and skips pre-activation events. Cart reminders are skipped if the cart was restored, changed or purchased. Failures are recorded and retried with a bounded attempt count; inspect Email notifications before retrying. OAuth revocation or expiry requires renewed authorization. No test email was sent for final activation or this documentation update; successful inbox delivery must not be inferred from configuration alone.

After deliberately changing mail settings, recreate Order with the existing environment:

```powershell
docker compose -p novara-ms -f compose.yml -f compose.local-build.yml up -d --no-deps --force-recreate --wait order
```

The submission uses disabled email defaults and contains no AI/Gmail secrets. Configure your own accounts on another machine. The admin business analyst, forecasting and marketing require ADMIN; customer support and recommendations require CUSTOMER.

Interface dictionaries live in `frontend/shared/i18n`. `LanguageSwitcher.jsx` uses saved browser state and a same-host cookie; the JSX localization boundary translates presentation text and retains form values. Arabic sets `dir=rtl`; shared language CSS handles layout. Dynamic content without a dictionary match remains original. Rebuild both frontend images after dictionary changes. Language preferences do not require a database migration.
