# Testing

All mutation, concurrency, outage and restart tests use **novara-ms-test**, never the original OMS or the development stack. The test environment has independent credentials, MySQL/Redis/Nacos/media volumes, network and ports. Do not redirect these tests to business data.

## Complete run

Prerequisites: Java 21, Maven 3.9.x, Node 24, Python 3.11+, PowerShell 7, Docker Compose v2 and installed Google Chrome. On an 8 GB Docker VM, stop the development stack first:

```powershell
./scripts/stop.ps1
./scripts/test.ps1
```

The script verifies all Maven modules, installs locked frontend dependencies, builds both React applications and Docker images, prepares fresh test secrets when missing, starts the isolated stack, runs commerce and assistant API tests, runs real process/storage and assistant failure recovery tests, seeds browser fixtures through Gateway, and runs Playwright. Existing test data is retained; tests create uniquely named fixtures. Demo order seeding is idempotent.

The test suite deliberately pauses only `novara-ms-test-product-1/2`, kills/restarts only `novara-ms-test-order`, and restarts only test MySQL/Product containers. Cleanup is in `finally` blocks. If the entire runner is forcibly terminated during a fault test, restore the test environment with:

```powershell
docker unpause novara-ms-test-product-1 novara-ms-test-product-2
docker compose --env-file .env.test -p novara-ms-test -f compose.test.yml up -d --wait --wait-timeout 300
```

An already unpaused container may report an error for `docker unpause`; the Compose command still restores startup state. Never substitute the original OMS container names.

## Targeted runs

```powershell
mvn -B -gs backend/maven-settings.xml -s backend/maven-settings.xml -f backend/pom.xml verify
python -m unittest discover -s tests -p api_integration.py -v
python -m unittest discover -s tests -p runtime_recovery.py -v
python -m unittest discover -s tests -p assistant_integration.py -v
python -m unittest discover -s tests -p assistant_recovery.py -v
python scripts/seed-demo.py --test
$entry = Get-Content .env.test | Where-Object { $_.StartsWith('DEMO_PASSWORD=') }
$env:DEMO_PASSWORD = $entry.Substring('DEMO_PASSWORD='.Length)
npx playwright test
Remove-Item Env:DEMO_PASSWORD
```

Run the restart/outage suites sequentially, not concurrently with browser workflows. No tests are skipped to hide unavailable infrastructure: the integration runner fails if the required stack is missing.

## Coverage

| Layer | Checks |
|---|---|
| Maven unit tests | Authentication/refresh/session rules, inventory validation/audit, order validation, transport contracts, Gateway header handling, configuration parsing |
| Distributed APIs | Live discovery and both providers, protected routes, current roles, ownership, token rotation/revocation, authoritative prices, schema grants, aggregates |
| Inventory/concurrency | Eight buyers for one unit, concurrent same-key requests, independent customer keys, multiline rollback, repeated reservation/release, late-reserve tombstones |
| Durable workflow | Real provider timeout, unresolved checkout/retry/cancel, scheduled recovery, injected RESERVED/COMPENSATING checkpoints, exactly-once restoration |
| Infrastructure | Redis miss/hit/TTL/invalidation, Nacos refresh on both instances, Sentinel open circuit and recovery, actual Feign paths with correlation IDs |
| Process/storage | SIGKILL during a real checkout, lease expiry and automatic completion, shared upload after both providers restart, MySQL persistence and application reconnection |
| Browser | Same-origin Gateway proxies, registration/checkout, staff fulfillment, customer tracking, failed payment/retry/cancel, manager upload/inventory, search/cart/newsletter |
| Lost response | Browser discards a real successful checkout response, retains the key across reload and reconciles the existing order without another submission |
| Assistant | ADMIN/owner boundaries, request validation, provider failure and quota handling, persisted questions/replies, context continuation, CRUD/pagination, browser restart, safe Markdown |
| Layout | 22 storefront/admin routes at 1440, 768 and 390 px; overflow, decoded images, JavaScript errors and representative screenshots |

The durable-state fixture tests intentionally insert interrupted-operation rows in the **test** schema to exercise precise recovery states. They complement the real network failures and actual process kill; they are not presented as proof of a process crash by themselves.

## Evidence

See [VERIFICATION.md](VERIFICATION.md) for the completed run and committed nonsecret excerpts. Local artifacts are under `.runtime`, Maven `target/surefire-reports`, `playwright-report` and `test-results`. Browser traces can contain credentials and session storage, so these folders are ignored and must not be published without review.

The data is a demonstration, not a throughput benchmark. The concurrent last-unit test establishes the checked business invariant; it does not establish production capacity or cover every distributed failure permutation.

```powershell
docker compose --env-file .env.test -p novara-ms-test -f compose.test.yml stop
./scripts/start.ps1
```

## Five-service boundaries

`service_boundaries.py` checks all five Nacos service names, actual Gateway destination ports, reporting roles and source totals, internal-route protection, separate schema grants, the migration marker and independent Analytics/Assistant outages while order management stays available. It runs sequentially before browser tests. `prepare-assistant-db.py --test` upgrades only the isolated test database. Analytics has no database credential; Assistant has its own schema.

## Assistant checks

The complete runner also executes `assistant_integration.py`, `assistant_recovery.py` and `assistant.spec.js`. Recovery tests temporarily remove the provider key from the isolated Assistant container and restore it in `finally`. Live Groq browser coverage requires `GROQ_API_KEY` in ignored `.env.test`; without it, that single test is explicitly skipped. Other assistant tests cover authentication, ownership, validation, durable failures, pagination, request limits, safe Markdown and responsive navigation. See [actual assistant results](AI_ASSISTANT_VERIFICATION.md).

### Typing-effect verification

After the December 4 full regression run, focused UI checks verified that new answers reveal progressively, complete without losing text, preserve combined characters, stop following when a reader scrolls up, and cancel their reveal on navigation. Saved history opens immediately; reduced-motion mode bypasses the effect. Admin build and image checks also passed. These focused UI checks used intercepted responses and are not extra live-provider tests.

For a manual check, send a question, observe a partial reply followed by its full content, scroll upward during a long reply, then reopen the saved conversation. Repeat with reduced motion enabled in the browser. The automated assistant helper waits for the new answer to mount, then for its `aria-busy` attribute to become `false` before comparing the complete answer. Do not treat a partly revealed reply as a persistence failure. See [recorded results](AI_ASSISTANT_VERIFICATION.md#typing-effect-enhancement).

## Current release coverage note

The December 12 feature and documentation update does not rerun this suite. New source test files are available, but their presence is not evidence of a pass. Earlier totals remain historical. The live development environment sends eligible real customer email; use an isolated environment with delivery disabled for future automated business tests. The localization checks recorded in VERIFICATION.md were build and read-only UI observations.
