# AI Assistant delivery and verification

**Architecture update, December 5:** the application now contains five business services. Assistant was extracted into its own process/schema and Analytics into a stateless reporting process. The December 4 and November results below describe the earlier architecture; paths and ownership in those historical inventories reflect that date. See [current architecture, migration and verification](FIVE_SERVICES.md).

**Current verification, December 5:** the extracted Assistant passed its 4 API, 1 recovery and 4 browser tests, including real answers and durable history. The combined application passed 38 unit tests and 4 additional service-boundary checks. A repeat migration preserved all destination history rows. See [five-service verification](FIVE_SERVICES.md#verification) for full results and the browser helper correction.

The historical delivery below was verified on December 4, 2026 (Asia/Shanghai). At that date, the implementation was reviewed, completed and tested without rebuilding NOVARA or adding a microservice.

## Delivered behavior

- **AI Assistant** is the first ADMIN sidebar item and opens `/ai-assistant`; existing routes and role permissions remain intact.
- The reference actually available is `D:/insp/ai-assistant-insp.png`, not a source directory. The screen follows its light ground, narrow history rail, centered welcome, rounded composer and blue action. NOVARA's existing navigation, header and DM Sans remain. Phone history opens as an overlay.
- New conversations, paginated history, continuation, rename, clear and delete are backed by MySQL. User questions commit before provider calls; failures remain retryable. Completed request IDs are idempotent. Attempt IDs prevent expired responses from overwriting newer retries.
- The AI provider is called only by the backend using environment-based configuration. Live browser tests made successful provider calls and compared the returned order counts with NOVARA APIs.
- Responses use live Order analytics, order counts/statuses/recent orders and Product inventory through Feign. Revenue follows existing PAID-payment analytics; unpaid COD and ranked line-item value are explicitly distinguished from collected revenue. No customer contact or payment credentials are included in the automatic business snapshot.
- Safe Markdown supports headings, emphasis, lists, links and code. Raw HTML is disabled, unsafe protocols are rejected, and remote images are not loaded. Only the assistant route loads the Markdown library.
- Every endpoint verifies ADMIN authorization; every conversation operation enforces the authenticated owner's ID. The assistant has no tools or business mutation capability.

## Persistence and configuration

Order Flyway migration **V4** creates `assistant_conversations`, `assistant_messages` and `assistant_limits`. **V5** adds attempt identifiers for retry fencing. These use the existing `novara_order` schema and MySQL volume, with cascading deletion of messages. No applied migration was rewritten during completion.

Configure the ignored root `.env`:

```dotenv
GROQ_API_KEY=<existing key>
GROQ_BASE_URL=https://api.groq.com/openai/v1
```

Only Order receives the provider configuration. The official HTTPS endpoint is enforced and redirects are disabled. A scan found no configured key in nonignored repository files or frontend build artifacts. Full history stays in MySQL; conversation context is bounded to 10 completed messages and 12,000 characters. Input is capped at 2,000 characters and completion output at 2,048 tokens. Admission allows one active request per administrator and six attempts per minute across replicas. No automatic provider retries occur.

## API

All browser calls go through Gateway. Base: `/api/admin/assistant/conversations`.

| Method | Suffix | Behavior |
|---|---|---|
| GET | `?page=0` | List owned conversations, 50 per page |
| POST | empty | Create conversation |
| GET | `/{id}?before={messageId}` | Read newest/earlier 50 messages |
| PATCH | `/{id}` | Rename with `title` |
| DELETE | `/{id}` | Delete conversation and messages |
| DELETE | `/{id}/messages` | Clear messages |
| POST | `/{id}/messages` | Send `content`, UUID `requestId`, and `days` (1–365) |
| POST | `/{id}/messages/{messageId}/retry` | Retry latest unanswered message |

Other administrators receive 404 for an unowned conversation. Unauthenticated requests receive 401; non-admin roles receive 403. The new Product endpoint `/internal/products/low-stock/details` requires the existing internal service credential and is not exposed by Gateway.

## Actual checks

The full-suite results below were recorded during feature delivery on December 4, 2026, before the later typing-effect enhancement. The focused checks for that enhancement are recorded separately below. This documentation update does not represent another full runtime test run.

| Check | Result |
|---|---|
| Full Maven reactor `verify` | 32 tests passed, zero failures/errors/skips |
| Both Vite production builds | Passed; assistant split into its own bundle |
| Docker Order/Admin builds | Passed |
| Development and test Compose configuration validation | Passed |
| Assistant MySQL/API suite | 4 passed: authorization, all ownership operations, validation, pagination, CRUD, new login |
| Assistant failure/process suite | 1 passed: missing provider configuration, saved failures, idempotent retry, rate limits, service replacement |
| Existing distributed commerce API suite | 20 passed |
| Existing crash/storage suite | 3 passed: actual SIGKILL, Product restarts, MySQL persistence |
| Final complete browser suite | 12 passed, zero failures/skips, including 66 existing route/viewport combinations and live Groq persistence |
| Authenticated visual measurements | Zero FAIL findings at 1440/768/390; screenshots inspected |
| Secret scan | No configured key in nonignored files or frontend output |
| Development startup and smoke | All 10 containers healthy; login, first sidebar item, assistant route and history loading passed; V4/V5 applied |
| Formatting / diff whitespace | Prettier checks and `git diff --check` passed |

The first full browser run passed 11 checks and failed its final responsive traversal because the outage suite was started too early and overlapped it; the existing overview displayed a required-service-unavailable error. The final run passed all 12 checks sequentially, after outage recovery, against the final Admin image. Provider 429, malformed/empty replies and timeout handling are tested with mocked HTTP responses; live Groq calls are used for actual data grounding and conversation continuation. No deliberate upstream quota exhaustion was performed.

Logs are local ignored files under `.runtime/assistant-final-*.log`; screenshots include `assistant-reviewed-{1440,768,390}.png` and `assistant-desktop-chat.png`. Traces and logs are not published because browser artifacts can contain sessions. The normal `scripts/test.ps1` runner now includes the assistant integration and recovery suites.

## Typing-effect enhancement

New replies reveal in fast, character-safe batches after the backend has saved the complete answer. Long replies finish their visual reveal within six seconds. Auto-scroll follows the reply while the reader stays near the bottom; scrolling upward pauses following. Opening saved history shows its full content immediately. Navigation cancels the visual reveal, and reduced-motion preferences skip it. This is a frontend presentation effect, not network token streaming.

After that change, the Admin production build, Docker Admin build, formatting and whitespace checks passed. A focused browser check passed in normal and reduced-motion modes, covering partial-to-complete reveal, long Markdown content, manual scroll position, instant history, navigation cancellation and mobile overflow. It used intercepted UI fixtures and made no provider call or database write. The full 12-case suite was not rerun for that animation-only change. Local artifacts: `.runtime/assistant-typing-smoke.mjs`, `.runtime/assistant-typing-progress.png` and `.runtime/assistant-typing-build.log`.

## Visual review

The design-taste measurement engine was run through an authenticated Playwright adapter because the stock inspector does not sign into this application. It measured the actual browser DOM, not a mockup. No random direction was drawn: the user-supplied reference takes precedence. No generated imagery, stock imagery or fake production figures were added.

ROUND 2

Seen in one second: NOVARA's assistant, a clear question input, and persistent conversation history.

Idea: The reference's quiet chat canvas becomes a read-only view into NOVARA's real store activity.

Live thing: Ask a business question and continue a saved, owner-scoped conversation.

Layout: existing OMS navigation / conversation rail / welcome or chronological messages / composer.

Scores: design 7.5 · usability 8 · creativity 7 · content 8 → overall 7.6 (subjective review, not an automated score).

Remaining measured warnings: the 15px chat title is deliberately compact; the desktop welcome has open space around its composer, following the reference. The small-text warning from round 1 was resolved by increasing secondary text and starter labels. Mobile history/action controls and starter suggestions have 44px targets. All final viewport screenshots and the live conversation screenshot were visually reviewed.

## Run and demonstrate

From `D:/E-commerce/Novara-Microservices`:

```powershell
./scripts/start.ps1 -Build
```

At delivery, the development stack was started and the isolated test stack was stopped without deleting its volumes. Current running state should be checked with Compose. Open `http://localhost:15175/ai-assistant` and sign in as an ADMIN using the existing account credentials. Ask for order totals or best sellers, rename the conversation, refresh, sign out/in and reopen it. Ask a follow-up referring to the previous question. Delete it and verify it is absent after refresh. Existing development credentials remain in ignored `.env`; none are copied into this report. Do not run `docker compose down -v` if history must be retained.

## Explicit limits

- Successful provider requests were verified. The API checks do not independently prove billing-plan status or expose every account quota; free-plan entitlement itself was not independently verified. Quota errors preserve messages and ask users to wait for reset.
- Available scopes are the selected trailing period plus current/all-time metrics. Arbitrary historical ranges, prior-period growth, traffic, conversion, cost/margin, forecasts and a complete bottom-selling/zero-sales catalog analysis are not supplied. The assistant is instructed to report these as unavailable rather than invent them.
- A fresh browser requires login because existing NOVARA authentication uses session storage. Conversations themselves are stored in the database and restore after login.
- The provided reference is one desktop screenshot; responsive behavior and conversation states are adapted consistently with it. No voice, attachment or image-generation controls are added because they are outside this feature.
- Production commerce remains subject to NOVARA's existing simulated-payment/carrier limitations. Generated output can contain mistakes and must be checked against reports for important decisions.

## Changed-file inventory

Paths below are repository-relative. This inventory records the feature implementation. The subsequent documentation refresh also updates the Word course brief, demonstration, presentation, operations, troubleshooting, compliance, migration and main verification guides to describe the assistant.

Modified files:

- `.env.example`
- `README.md`
- `backend/gateway/src/main/java/com/novara/gateway/GatewayApplication.java`
- `backend/order-service/src/main/java/com/novara/remote/ProductClient.java`
- `backend/order-service/src/main/java/com/novara/security/SecurityConfig.java`
- `backend/order-service/src/main/resources/application.yml`
- `backend/product-service/src/main/java/com/novara/api/InternalController.java`
- `compose.test.yml`
- `compose.yml`
- `docs/API.md`
- `docs/ARCHITECTURE.md`
- `docs/DATABASE.md`
- `docs/TESTING.md`
- `frontend/admin/package.json`
- `frontend/admin/src/Layout.jsx`
- `frontend/admin/src/main.jsx`
- `package-lock.json`
- `scripts/test.ps1`

New feature files:

- `backend/order-service/src/main/java/com/novara/api/AssistantController.java`
- `backend/order-service/src/main/java/com/novara/assistant/AssistantService.java`
- `backend/order-service/src/main/java/com/novara/assistant/BusinessContext.java`
- `backend/order-service/src/main/java/com/novara/assistant/ConversationStore.java`
- `backend/order-service/src/main/java/com/novara/assistant/GroqClient.java`
- `backend/order-service/src/main/resources/db/migration/V4__ai_assistant.sql`
- `backend/order-service/src/main/resources/db/migration/V5__assistant_attempt_fencing.sql`
- `backend/order-service/src/test/java/com/novara/assistant/AssistantSecurityTest.java`
- `backend/order-service/src/test/java/com/novara/assistant/AssistantServiceTest.java`
- `backend/order-service/src/test/java/com/novara/assistant/BusinessContextTest.java`
- `backend/order-service/src/test/java/com/novara/assistant/GroqClientTest.java`
- `docs/AI_ASSISTANT.md`
- `frontend/admin/src/AIAssistant.jsx`
- `frontend/admin/src/assistant.css`
- `tests/assistant.spec.js`
- `tests/assistant_integration.py`
- `tests/assistant_recovery.py`
- `docs/AI_ASSISTANT_VERIFICATION.md`
