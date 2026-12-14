# Presentation outline — 12 slides

Designed for a 5–8 minute presentation with a live application segment. Use [VERIFICATION.md](VERIFICATION.md) and the committed evidence for measured results; do not substitute dependency lists for runtime proof.

1. **NOVARA: monolith to microservices** — Objective: preserve shopping and OMS workflows, separate business ownership and add a read-only AI Business Analyst. Show storefront/OMS screenshots. State that original OMS remains untouched.
2. **Architecture and trust boundary** — Use the architecture Mermaid diagram. Browser → frontend proxy → Gateway → User/Product/Order/Analytics/Assistant. Nacos discovery, Redis and four service-owned schemas; Analytics is stateless.
3. **Independent services** — Explain ownership and separately executable applications. Common carries transport records only. Highlight no legacy backend or cross-schema access.
4. **Data ownership and historical accuracy** — User credentials/sessions; Product inventory/reservations; Order snapshots/payments/shipment/history; Assistant-owned private conversations; Analytics has no database. Explain external IDs and snapshots, and denied cross-schema grants.
5. **Live shopping workflow** — Demonstrate catalog, cart and successful checkout in React. Show the resulting aggregated order in OMS. Payments are explicitly simulated.
6. **Durable distributed checkout** — Use the sequence diagram: durable NEW, User validation, Product reserve, order snapshots, settlement. Explain request hash and customer-scoped keys.
7. **Failure and compensation** — Unknown timeout is not failed reservation. Explain idempotent release/tombstones, durable retry/cancel and crash lease recovery. Show last-unit and SIGKILL evidence.
8. **Discovery, caching and live configuration** — Show Nacos service names, both Product ports, Redis hit/miss evidence and refresh on both providers. Explain that logical-name routing and shared Product storage preserve consistency.
9. **AI Business Analyst** — Open the first OMS sidebar item. Ask about real order counts or low inventory, show fast progressive reply display, then reopen a renamed conversation and continue it. Explain Gateway → Assistant → Analytics/Order/Product data → external AI provider; history stays in MySQL, and no commerce mutation is available.
10. **Security and safe fault tolerance** — JWT/BCrypt/hashed rotating refresh tokens, current roles/sessions, customer ownership, private assistant conversation ownership and protected internal paths. Demonstrate Sentinel degraded read, open circuit and recovery; mutations fail closed.
11. **Verification and deployment** — Use the current five-service verification in FIVE_SERVICES.md; label the December 4 totals as historical. Distinguish the later focused typing-effect checks from the full suite. Include actual provider grounding and browser-restart persistence. Show isolated Compose resources and reproducible start/test commands.
12. **Results, compliance and limits** — Point to the compliance matrix and repository. Preserve both frontends, complete business workflow and runtime evidence. State simulation, local-only infrastructure security and future production hardening clearly.

Suggested pacing: slides 1–4 (60 seconds), live checkout/slides 5–7 (105 seconds), architecture evidence/slide 8 (75 seconds), assistant/slide 9 (75 seconds), security and results/slides 10–12 (75 seconds). Detailed schemas and API tables belong in the written appendix rather than crowded slides.

The assistant slide should explain its data, persistence and limitations. The outline remains 12 slides; the final slide deck and recording still need to be prepared.

## December 12 feature update

Keep the twelve-slide architecture outline, with these additions: slide 1 introduces the complete feature inventory; slide 5 includes returns, receipts and tracking; slide 9 shows all five AI experiences; slide 10 mentions audit logs and OAuth email; slide 12 includes four-language localization and the distinction between live email and simulated payment/carrier behavior. Product/customer content and saved AI answers are not automatically translated.

Use [VIDEO_SCRIPT.md](VIDEO_SCRIPT.md) for the requested five-minute product walkthrough. Use [VIDEO_ARCHITECTURE_SCRIPT.md](VIDEO_ARCHITECTURE_SCRIPT.md) for the seven-minute course demonstration. A slide outline and script do not imply that a final slide deck or video has been created.
