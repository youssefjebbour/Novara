# AI Business Analyst Assistant

The administrator-only **AI Assistant** is the first OMS sidebar item at `/ai-assistant`. The existing NOVARA header, navigation, pages and commerce logic remain intact. The new screen follows the supplied `D:/insp/ai-assistant-insp.png`: light canvas, conversation rail, centered welcome, rounded composer and blue send action, using NOVARA's existing DM Sans font and shell. On phones the conversation rail opens with the history button; NOVARA navigation keeps its existing menu.

## Typical use

1. Sign in as an ADMIN and select **AI Assistant** above Overview.
2. Choose a 7, 30, 90 or 365-day analytics period and ask, for example, “How many orders have we received?” or “Which products have low inventory?”
3. Review the reply's period and metric definitions. Ask a follow-up in the same conversation, or choose **New conversation** for a separate topic.
4. Rename the conversation, refresh, and reopen it from history. The same account can restore it after signing in from a fresh browser.
5. If a provider call fails, the submitted question remains saved. Use **Retry answer** after availability or quota recovers; deletion and clear actions require confirmation.

The assistant can summarize and explain available figures and suggest actions for an administrator to consider. It cannot carry out those actions. Profit, conversion, prior-period growth and a complete bottom-selling catalog report are outside the supplied data and must not be inferred from the top-selling list.

## Configuration and startup

NOVARA calls the configured AI provider through an OpenAI-compatible API using Java 21's built-in HTTP client. No backend SDK was added. Live provider requests were verified on December 4, 2026; see the verification report for actual results. Provider quotas are account-specific and can change.

Put these in the ignored root `.env`:

```dotenv
GROQ_API_KEY=<your existing Groq key>
GROQ_BASE_URL=https://api.groq.com/openai/v1
```

Only the Assistant container receives these variables. They are not Vite variables, frontend build arguments, API responses, prompts or conversation records. Do not commit `.env` or print a resolved Compose configuration containing secrets. The base URL is restricted to the official HTTPS endpoint, and HTTP redirects are disabled.

```powershell
./scripts/start.ps1 -Build
```

Open `http://localhost:15175`, sign in with an `ADMIN` account, and select **AI Assistant**. Existing manager/staff permissions remain unchanged; these roles cannot access the new assistant. An unconfigured key does not prevent the rest of NOVARA from starting. It produces a recoverable assistant-only error.

Assistant Service owns `novara_assistant`; its Flyway V1/V2/V3 create chat tables, attempt fencing and a legacy-import marker. Use `./scripts/start.ps1 -Build` to provision the independent schema and migrate saved chats from the old Order tables once. Existing Order migrations are preserved. No runtime cross-schema access is used. Analytics and Assistant are independent microservices; see [architecture and cutover](FIVE_SERVICES.md). The frontend still uses `react-markdown` and the same public route. Keep the existing MySQL volume and back up Assistant alongside the corresponding User identities.

## Business grounding and limits

Every answer obtains a fresh server-side snapshot. No frontend-supplied figures are trusted:

- Reuses Analytics Service `overview(days)`, the same implementation behind the existing admin analytics endpoints. Supports 7/30/90/365-day UI selection (API accepts 1–365). Includes period orders, paid revenue, delivered orders, current pending/low-stock counts, customer count, the existing top-five seller ranking and the last seven daily series entries.
- Reuses Product service's inventory logic through the new authenticated internal `/internal/products/low-stock/details` read endpoint: total active low-stock products plus the lowest-stock 20, including name, SKU, stock and configured threshold.
- Reads the authenticated Order context API for all-time order count/status distribution and the eight most recently created orders. Does not include customer addresses, phone numbers, email addresses or payment credentials.
- Uses USD and UTC date boundaries. Revenue means currently PAID payments on orders created during the period, not profit. Existing best sellers include eligible unpaid COD orders and their line-item value is not collected revenue. These definitions are supplied with each question; existing analytics behavior is unchanged.
- Missing service data is labelled unavailable. Advertising, traffic, conversion, cost/margin, unsupported date ranges and prior-period comparison metrics are explicitly unavailable. Recommendations are suggestions, not fabricated forecasts.
- The assistant receives no business-action tools and cannot modify orders, stock, payments, users or shipments. The only writable endpoints manage the administrator's own chat history.

The assistant instructs Groq to use only the supplied facts, distinguish unknown from zero, treat product/text fields as untrusted data and prefer the fresh snapshot over older replies. Generated analysis can still contain mistakes; the UI asks users to check important insights against reports.

## Persistent history

`assistant_conversations` stores a UUID, authenticated owner user ID, title and timestamps. `assistant_messages` stores conversation ID, monotonically increasing message ID, request UUID, role, full content, status, selected period, timestamp and a safe failure message. A foreign key cascades message deletion. Owner IDs are resolved from NOVARA's existing verified bearer session, never from request bodies. All conversation operations enforce ownership and return 404 for another administrator's UUID.

A submitted message commits **before** business-data retrieval and the external provider call. Successful answers are committed with completion status in a separate transaction. Provider failures retain the user message and mark it failed, with **Retry answer**. A process interruption may leave it pending; retry is allowed after the 90-second request lease expires. Retries use the same persisted request identity; completed duplicate submissions return history without making another provider call. Only the latest unanswered user message can be retried; older questions can be asked again as new messages.

New replies reveal progressively in fast text chunks after the backend has saved the complete response. This is a frontend typing effect, not provider token streaming. It preserves combined characters, follows the reply only while the reader stays near the bottom, cancels on navigation, and shows saved history immediately. Reduced-motion preferences show the complete reply without typing.

History is loaded from authenticated APIs. React state is only a display cache; neither localStorage nor sessionStorage stores conversations. NOVARA's pre-existing sessionStorage authentication remains unchanged, so a fresh browser requires login, then loads the same account's database conversations.

Conversation lists and message history are paginated in batches of 50 with **Load more conversations** and **Load earlier messages**. Full database history is preserved until the owner explicitly clears messages or deletes a conversation. New conversations are created on first send. Titles default to the first question and can be renamed. Delete and clear require confirmation. A response arriving after deletion/clear cannot recreate deleted history.

For Groq, only the last 10 completed messages, further bounded to 12,000 characters, are sent with the current question and fresh snapshot. Full history stays in MySQL. User input is limited to 2,000 characters, titles to 120, output to 2,048 completion tokens. The service admits one active request per administrator and six attempts per minute, serialized using `assistant_limits` in MySQL across replicas. Admission limits leave an unsubmitted draft in the UI. Connection timeout is 5 seconds, provider request timeout 30 seconds, browser timeout 65 seconds; Assistant service-to-service calls use 2/10-second timeouts; Analytics uses 2/5 seconds. Groq 429s, missing configuration, timeouts and malformed/empty responses produce safe errors without logging provider payloads or credentials. Quotas can be per minute or per day; the UI asks the administrator to wait for the applicable reset and never retries automatically. Markdown uses `react-markdown` with raw HTML disabled, safe URL handling and remote images rendered as alt text rather than fetched. No browser storage is used for chat history.

## Gateway API

All public routes begin with `/api/admin/assistant/conversations` and require `ADMIN` plus conversation ownership where applicable.

| Method / suffix | Purpose |
|---|---|
| GET `?page=0` | List 50 owned conversations |
| POST | Create an empty conversation |
| GET `/{uuid}?before={messageId}` | Conversation and newest/earlier 50 messages, chronological |
| PATCH `/{uuid}` | Rename with `{ "title": "..." }` |
| DELETE `/{uuid}` | Delete conversation and messages |
| DELETE `/{uuid}/messages` | Clear messages while keeping conversation |
| POST `/{uuid}/messages` | Submit `{ "content": "...", "requestId": "UUID", "days": 30 }` |
| POST `/{uuid}/messages/{messageId}/retry` | Retry the latest unanswered message |

## Verification commands

Run against the isolated test stack, never against development business data. Existing test startup instructions are in `docs/TESTING.md`. For the live-provider browser test, configure the same backend Groq variables in ignored `.env.test`, then recreate the test Assistant container. Without a key the live-provider browser test is explicitly skipped; other assistant tests still run.

```powershell
mvn -B -gs backend/maven-settings.xml -s backend/maven-settings.xml -f backend/pom.xml verify
npm run build
python -m unittest discover -s tests -p assistant_integration.py -v
python -m unittest discover -s tests -p assistant_recovery.py -v
npx playwright test tests/assistant.spec.js
```

`assistant_recovery.py` temporarily recreates only the test Assistant container with an empty provider key to verify failure persistence, rate limits, idempotency and process persistence, and restores its configured environment in `finally`. It does not alter development services. API pagination fixtures are isolated test data; the assistant's live grounding check compares real Groq answers against the current test database via existing NOVARA APIs.

See [AI_ASSISTANT_VERIFICATION.md](AI_ASSISTANT_VERIFICATION.md) for actual run results and the complete changed-file inventory.

## Five AI experiences

The preceding sections describe the ADMIN business analyst. The application now also provides:

| Feature | Role | Context / result |
|---|---|---|
| Customer support | CUSTOMER | Product catalog plus the signed-in customer’s orders and returns; product names and prices can be listed without images |
| Recommendations | CUSTOMER | Catalog, customer needs and purchase context |
| Demand forecasting | ADMIN | Selected product, current stock and historical unit sales; suggestions rather than guaranteed demand |
| Marketing | ADMIN | Selected catalog product, content type, tone and output language; editable/saved drafts, no automatic publishing |

These features use `/api/ai/{feature}/conversations`, with feature values `support`, `recommendations`, `forecast` and `marketing`. Feature and owner access are checked by Assistant. Marketing drafts use `/api/ai/marketing/drafts`. Assistant V4 adds `ai_features` and `ai_drafts`.

All AI response views share safe Markdown rendering including tables. Interface switching among English, Arabic, Chinese and French does not translate stored AI replies. Ask for the desired answer language explicitly; marketing’s output-language control is separate. External provider availability and quota still apply. Current source scope is not a new provider or regression test result.
