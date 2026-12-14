# Seven-minute demonstration with AI Assistant

The teacher's original brief, section 7.2, recommends **5–8 minutes** and requires a running system, Nacos registrations, a complete frontend flow from login, at least three governance effects and a short core-code walkthrough. Use the [seven-minute architecture narration](VIDEO_ARCHITECTURE_SCRIPT.md) for that course coverage. The requested [five-minute feature walkthrough](VIDEO_SCRIPT.md) covers the current product features; it does not replace the mandatory architecture demonstrations.

## Prepare before presenting

```powershell
docker compose --env-file .env.test -p novara-ms-test -f compose.test.yml stop
./scripts/start.ps1
python scripts/seed-demo.py
```

Open the storefront at `http://localhost:15174`, OMS at `http://localhost:15175`, and Nacos at `http://localhost:18848/nacos`. In Nacos choose **Novara**, namespace ID `novara-ms`. Log in to the storefront as `customer@novara.demo` and OMS as `admin@novara.demo`, using the local `.env` value of `DEMO_PASSWORD`. Do not display `.env` on the projector.

Before presenting the assistant, configure its backend credential and make one availability check. Keep the same administrator account for the persistence demonstration; never display `.env`.

## Timeline

| Time | Action | What it proves |
|---|---|---|
| 0:00–0:20 | Introduce NOVARA on the storefront | Project purpose and scope |
| 0:20–1:00 | Show healthy containers, architecture and Nacos Product instances | Five business services, Gateway and two Product ports |
| 1:00–2:30 | Customer login, in-stock product, bag and successful simulated-card checkout | Complete frontend business flow from login |
| 2:30–3:00 | Inspect the same order in OMS | Aggregated response and historical snapshots |
| 3:00–4:45 | Run `python scripts/demonstrate.py --outage` and explain visible results | Load balancing, authorization, cache, live refresh, Sentinel and real Feign calls |
| 4:45–5:30 | Show CheckoutCoordinator methods and ProductClient | Core workflow implementation and recovery |
| 5:30–6:40 | Ask AI Assistant, rename and refresh/reopen; follow up if time allows | Real business grounding, progressive replies and private persistent history |
| 6:40–7:00 | Show recorded verification totals and close | Clearly scoped test evidence |

The script creates one additional paid demonstration order through Gateway and replays its key to prove idempotence. It temporarily creates/updates/deletes an empty category for cache verification. `--outage` pauses only this project's two Product containers and always attempts unpause in `finally`. Run it when no other user is checking out. Without that flag it does not pause providers.

## AI Assistant segment

1. In OMS, point to **AI Assistant** as the first sidebar item and open it as ADMIN.
2. Keep the analytics period at 30 days and ask: “How many orders do we have in total and in the last 30 days?” Compare the answer with the matching analytics scope. Explain that numbers come from live backend data.
3. Let the fast typing effect finish. State that the complete answer is already stored; the animation only controls display. Show the history rail and rename the conversation to “Store performance review.”
4. Refresh, reopen it, and ask: “Which two time scopes did I ask about?” This demonstrates saved messages and continuation. If time permits, sign out/in and reopen the same conversation; a fresh browser also requires sign-in.
5. Explain that the assistant cannot edit orders, payments or inventory. Its recommendations are suggestions, and unavailable metrics are labelled explicitly.

For an inventory example, ask “Which products have low inventory?” Paid revenue excludes unpaid/failed/refunded payments according to the existing analytics; top-selling item value is a different measure. Do not claim profitability or prior-period growth from unavailable data.

If the provider is unavailable or rate limited, show the retained question and retry guidance without repeatedly sending it. Use saved history to demonstrate persistence, clearly identifying it as an earlier response. The scripted infrastructure demonstration does not automate this assistant segment. Perform assistant steps after any outage script has restored services.

## Exact evidence commands

```powershell
# Complete, self-checking runtime demonstration, with no secrets printed:
python scripts/demonstrate.py --outage

# Repeat without temporarily pausing Product:
python scripts/demonstrate.py

# Run against the isolated test stack instead:
python scripts/demonstrate.py --test --outage

# Nacos service registration:
Invoke-RestMethod 'http://localhost:18848/nacos/v1/ns/service/list?pageNo=1&pageSize=100&namespaceId=novara-ms'

# Provider instance/port evidence through Gateway:
1..8 | ForEach-Object { (Invoke-WebRequest 'http://localhost:18080/api/products/10').Headers['X-Service-Instance'] }

# Redis statistics (category key is filled by requests):
docker exec novara-ms-redis redis-cli INFO stats
docker exec novara-ms-redis redis-cli TTL 'categories::SimpleKey []'

# Real OpenFeign calls, with shared correlation IDs:
docker logs --since 5m novara-ms-order 2>&1 | Select-String 'FEIGN'
```

The script prints specific before/after counters and fails if the observed values do not demonstrate a cache miss and hit. It verifies eviction after each category mutation, not just the existence of Redis. Its output includes `PROVIDER_UNAVAILABLE`, `SENTINEL_BLOCKED` and the recovered `LIVE_PROVIDER` result. Checkout has no such fallback.

## Optional manual dynamic-configuration step

In Nacos create/edit Data ID **novara-product.yml**, Group **DEFAULT_GROUP**, namespace **Novara**, format **YAML**:

```yaml
demo:
  message: Live university demonstration
```

Publish, then query protected `/api/demo/config` using the admin access token or rerun the scripted demonstration. The scripted run publishes its own unique message and waits for both instances to report it. Do not put credentials into this configuration.

## Expected failure behavior

A checkout made while Product is unavailable returns 503 and retains a durable operation. Reuse its original key or let the storefront poll checkout status. Do not click through with a new key and assume the first attempt failed. The safe catalog demonstration returns HTTP 200 with `degraded:true` and an explicit reason; it does not invent available products or stock.

If the presenter forcibly interrupts the outage script, recover only these containers:

```powershell
docker unpause novara-ms-product-1 novara-ms-product-2
./scripts/start.ps1
```

## Current feature recording

The current feature inventory, five AI tools, Gmail notifications and four interface languages are documented in [FEATURES.md](FEATURES.md). Use existing records for a quick walkthrough. Live email is enabled on the developer’s machine; reserved demo domains are excluded. Abandoned-cart reminders require inactivity, so do not wait for one during a five-minute recording. Historical verification scripts change data and some pause services; they are optional operator actions, not steps run during this documentation update.
