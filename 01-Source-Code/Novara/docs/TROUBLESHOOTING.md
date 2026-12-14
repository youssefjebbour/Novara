# Troubleshooting

| Symptom | Check and resolution |
|---|---|
| Maven tries an unavailable HTTP mirror | Use both `-gs backend/maven-settings.xml -s backend/maven-settings.xml`; no global setting is modified. |
| Service exits before starting | Inspect `docker logs novara-ms-<service>`; YAML parse and configuration tests run in Maven. |
| MySQL initialization reports `/bin/bash^M` | Shell scripts must have LF endings. `.gitattributes` pins them. Never delete an existing database volume to hide a migration failure. |
| Database password rejected after editing `.env` | Existing MySQL users retain their passwords; rotate database credentials and environment together. |
| Gateway returns 503 | Check service health and the **Novara** Nacos namespace. Wait for registration; do not replace logical names with hardcoded IPs. |
| Browser login gets 403 while command-line login works | Check `CORS_ORIGINS`. Compose derives exact allowed origins from `STOREFRONT_PORT` and `ADMIN_PORT`; recreate affected services after changing ports. Do not use a wildcard to bypass the check. |
| Dynamic configuration does not refresh | Publish `dataId=novara-product.yml`, `group=DEFAULT_GROUP`, `tenant=novara-ms`, YAML type. Select the Novara namespace in the console. |
| Checkout times out | Retain its idempotency key. Poll checkout status and order history. Restore Product/User availability; recovery uses the original durable operation. |
| Order has `operationPending=true` | Settlement is unresolved. Do not fulfill or manually adjust its inventory. Inspect the matching operation/reservation. |
| Sentinel stays degraded briefly after a provider returns | Circuit window is ten seconds; it permits a recovery probe. Restore both providers and allow Nacos/LoadBalancer to refresh. |
| Cache seems stale | Category mutations evict the named cache after commit. Inspect `categories::SimpleKey []` and its five-minute TTL. Checkout never uses this cache. |
| Uploaded image absent on one instance | Both Product services must mount the same `media-data` volume. Embedded catalog assets are packaged in both JARs. |
| Test cannot find Chrome | Install Chrome, or change the Playwright channel deliberately and install its Chromium runtime. Do not skip browser tests. |
| Docker memory pressure | Stop only this project's unused development/test stack. Do not stop original OMS/taskflow/chatapp containers. |
| Test stage fails after a paused provider test | The test's `finally` unpauses its test containers. Check `docker ps`; manually unpause only `novara-ms-test-product-1` and `novara-ms-test-product-2` if an external termination interrupted cleanup. |

Useful commands:

```powershell
docker compose -p novara-ms -f compose.yml ps
docker compose -p novara-ms -f compose.yml logs --tail 100 order
docker logs novara-ms-order 2>&1 | Select-String 'FEIGN|RECOVERY_PENDING'
docker exec novara-ms-redis redis-cli INFO stats
docker exec novara-ms-redis redis-cli --scan --pattern 'categories*'
```

Test commands must use `--env-file .env.test -p novara-ms-test -f compose.test.yml`. Keep raw tokens and passwords out of screenshots and logs shared with a class or repository.

## AI Assistant

| Symptom | Check and resolution |
|---|---|
| AI Assistant is missing or access is restricted | Sign in with an active ADMIN account. Manager, staff and customer roles are intentionally excluded. |
| Provider is not configured | Set the backend `GROQ_API_KEY` in ignored `.env`, then recreate Assistant. Do not put the key in frontend code or print resolved Compose configuration. |
| Usage limit reached | Wait for the applicable application/provider quota reset. Daily provider quotas can take longer than a minute. The accepted question stays saved; retry manually. |
| An answer is already being prepared | Let the current request finish. After a service interruption, wait for the 90-second lease to expire before retrying the latest unanswered question. |
| Business information is unavailable | Check User/Product/Order/Analytics health and discovery. Unknown source data must stay unknown, not be shown as zero. Recheck the question after recovery. |
| History is absent after reopening the browser | Sign in again with the same administrator account; browser sessions and database history are separate. Check the history API, Assistant migrations and retained MySQL volume. |
| Conversation returns 404 | Verify it belongs to the current account and was not deleted. Ownership masking deliberately uses 404. |
| Reply displays progressively | This is the fast frontend typing effect. The complete answer is already saved. Reduced-motion mode and opening old history show complete text immediately. |
| Scrolling stops following a reply | Scrolling upward intentionally pauses following. Return near the bottom to resume it. |
| Reply fails or the browser loses the response | Reopen the conversation to check the saved state, then retry the latest unanswered message. Do not repeatedly submit fresh request identities for the same uncertain request. |

Never repair assistant failures by clearing production chat tables or deleting the database volume. See [operations](OPERATIONS.md#ai-assistant-configuration-and-support) and [API behavior](API.md#ai-business-analyst).

## Current languages and email

- Missing language selector: refresh the frontend after its new image starts. Both apps and login screens have a selector. English restores LTR; Arabic enables RTL.
- Some text stays original: product content, customer messages and saved AI answers are intentionally not rewritten. Unknown dictionary phrases retain their original text. Currency/date localization is separate from interface translation.
- Customer AI cannot see a product: check that it is active and visible in the catalog; use the customer AI support page. Provider failures should remain visible rather than being described as successful answers.
- No email for a seeded account: `.demo`, `.test` and `.invalid` destinations are excluded. Check Email notifications for status/error, preference and activation-cutoff reasons. Use your own real address for a delivery demonstration.
- Abandoned-cart email is not instant: the configured inactivity threshold is 60 minutes and dispatch is periodic. A restored, changed or purchased cart invalidates its pending reminder.
- Gmail authorization error: renew consent with the backend authorization helper and recreate Order after saving credentials privately. Never put OAuth tokens in reports or browser code.
- A startup URL shows port 18080 but your environment uses 18081: use GATEWAY_PORT in `.env`. The startup helper now prints configured frontend/Gateway ports.
