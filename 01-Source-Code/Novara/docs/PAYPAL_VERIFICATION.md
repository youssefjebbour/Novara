# PayPal Sandbox verification — 14 December 2026

Deployment: the extracted submission source at `01-Source-Code/Novara`, using the existing `novara-ms` Docker project.

## Passed

- Order service and both frontend builds; all 12 persistent containers healthy.
- Flyway V15 applied successfully to the existing Order database.
- 26 Order-service unit tests, including 14 PayPal checks: token/ownership validation, amount and currency verification, pending/declined captures, duplicate payment/refund prevention and uncertain-request recovery.
- Supplied credentials authenticated against the real PayPal Sandbox OAuth endpoint.
- Actual PayPal Orders API creation used the server-calculated USD 38.95 total (USD 29.00 product plus USD 9.95 shipping).
- Duplicate NOVARA checkout and PayPal creation returned the same respective orders.
- Unapproved PayPal order remained PENDING; a mismatched callback token was rejected.
- Storefront browser journey: registration, product selection, address entry, checkout and redirect to the real `www.sandbox.paypal.com` approval page.
- PayPal's Cancel and return link returned to NOVARA. Cancelling the unpaid order restored inventory exactly once. Repeating cancellation did not restore additional stock.
- Cross-customer PayPal access rejected; new CARD and COD checkout rejected.
- Credential scan found no supplied PayPal credentials in source, frontend, documentation or build/runtime logs. Credentials are injected through the ignored `.env`.

## Requires a Sandbox buyer

Successful approval/capture, real provider-declined buyer payment, and subsequent PayPal refund remain to be exercised with a personal Sandbox buyer account. The application credentials authenticate the merchant API; they do not log in a buyer. Unit-level verification is not a claim that these external buyer journeys have passed.

Test customers use reserved `.test` email addresses, which the existing notification worker excludes from email delivery. No real-money API endpoint is configured or used. The earlier project's generic CARD/COD demonstration suites are historical and were not used as PayPal acceptance tests.
