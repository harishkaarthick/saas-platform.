# Demo screenshot checklist

Start PostgreSQL, Redis, and RabbitMQ, then start the backend with the `dev` profile and the frontend with `npm run dev`. Sign in with the demo account documented in the root README. Capture screenshots at 1280 × 800; capture the ticket board once more at 390 px wide.

Save captures in this folder using these names:

1. `dashboard.png` — `/dashboard`
2. `tickets.png` — `/tickets`
3. `ticket-detail.png` — open any seeded ticket from the board
4. `billing.png` — `/billing`
5. `integrations.png` — `/integrations`
6. `audit-logs.png` — `/audit-logs`

Use browser developer tools to set the viewport size. The seed runs once and skips when `support-demo` already exists; to refresh demo content, remove that tenant and its dependent rows from a local development database before restarting the backend.
