# SaaS Platform — Enterprise Architecture Showcase

A production-style multi-tenant SaaS platform built with Spring Boot, React, PostgreSQL, Redis, and RabbitMQ. The application demonstrates secure tenant isolation, asynchronous event processing, API key authentication, Stripe webhook handling, and scalable backend architecture using modern software engineering practices.

> **Status:** Active Development
> **Live Demo:** Coming Soon
> **API Docs:** Available locally via Swagger

## 🚀 Project Highlights

- Enterprise Multi-Tenant Architecture
- Spring Security + JWT Authentication
- Role-Based Access Control (RBAC)
- API Key Authentication
- Stripe Payment Integration
- RabbitMQ Event Processing
- Redis Caching
- Dockerized Development Environment
- Flyway Database Migrations
- Comprehensive Integration Testing

## Screenshots

### Login

![Login](docs/images/login.png)

### Dashboard

![Dashboard](docs/images/dashboard.png)

### Create Workspace

![Create Workspace](docs/images/create.png)

### Admin Dashboard

![Admin Dashboard](docs/images/admin.png)

### Profile

![Profile](docs/images/profile.png)

## Features

### Authentication & Security
- JWT Authentication
- API Key Authentication
- Role-Based Access Control
- Multi-Tenant Isolation

### Workspace Management
- Workspace Creation
- Member Invitations
- Team Management

### Platform Features
- Stripe Billing
- AI Background Jobs
- RabbitMQ Messaging
- Redis Caching
- Audit Logs
- Email Notifications

### Developer Experience
- Swagger API Documentation
- Docker Support
- Flyway Database Migrations
- GitHub Actions CI

saas-platform/
│
├── backend/
├── frontend/
├── docs/
│   └── images/
├── docker-compose.yml
├── README.md
└── LICENSE


# What This Project Demonstrates

### 🔐 1. Multi-Tenant Security
- Tenant-aware architecture using Hibernate Filters
- JWT-based authentication with Spring Security
- Role-based access control (RBAC)
- Secure tenant isolation across workspaces
- Integration tests verify cross-tenant protection and prevent tenant spoofing

---

### 💳 2. Reliable Billing Webhooks
- Stripe webhooks processed using idempotent event handling
- Duplicate events prevented with a unique `event_id` constraint
- Concurrent webhook delivery tested to ensure only a single state change occurs

---

### 📨 3. Reliable Event Processing (Outbox Pattern)
- Business events stored in the database within the same transaction
- Background poller publishes events to RabbitMQ
- Events are retained during broker outages and processed automatically after recovery

---

### 🤖 4. Asynchronous AI Job Processing
- AI tasks processed asynchronously using RabbitMQ
- Automatic retry mechanism for transient failures
- Dead Letter Queue (DLQ) isolates failed jobs after retry limit
- Integration tests verify failed messages do not block queue processing
---

## License

MIT License

## Architecture

```
+-------------------------------------------------------------+
|                        CLIENT LAYER                          |
|  +----------------+      +----------------+                  |
|  |   React 18     |      |  External API  |                  |
|  |   Vite + TS    |      |  (API Keys)    |                  |
|  |   (Vercel)     |      |                |                  |
|  +--------+-------+      +--------+-------+                  |
|           |                       |                          |
+-----------|-----------------------|--------------------------+
            |                       |
            v                       v
+-------------------------------------------------------------+
|                     SPRING BOOT 3 (Render)                   |
|  +------------------+  +------------------+  +-------------+ |
|  | Tenant Filter    |  | Stripe Webhook   |  | Outbox     | |
|  | (JWT-derived)    |  | Idempotency      |  | Poller     | |
|  +------------------+  +------------------+  +-------------+ |
|  +------------------+  +------------------+  +-------------+ |
|  | Admin Dashboard  |  | API Key Mgmt     |  | AI Worker  | |
|  | (Aggregations)   |  | (Hashed Keys)    |  | (DLX)      | |
|  +------------------+  +------------------+  +-------------+ |
+-----------|-----------------------|--------------------------+
            |                       |                          |
            v                       v                          v
+-----------+-----------+  +------+--------+  +--------------+
|   PostgreSQL (Neon)   |  | Redis (Cache) |  | RabbitMQ     |
|   + Flyway            |  |               |  | (DLX/Outbox) |
+-----------------------+  +---------------+  +--------------+
```

---

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Frontend | React 18, TypeScript, Vite, Tailwind, Recharts, TanStack Query |
| Backend | Spring Boot 3.2, Java 21, JPA/Hibernate, Spring Security |
| Database | PostgreSQL 16 (Neon), Flyway migrations, shared-schema tenant discriminator columns |
| Cache | Redis 7 |
| Message Broker | RabbitMQ 3.13 (DLX, TTL, Outbox) |
| Payments | Stripe Webhooks (idempotent) |
| AI | OpenAI API (async with retry) |
| Testing | JUnit 5, Testcontainers, Awaitility, Mockito |
| CI/CD | GitHub Actions (parallel backend/frontend) |
| Deployment | Render/Railway (backend), Vercel (frontend), Neon (DB) |

---

## Testing

```bash
cd backend
./mvnw verify -P integration-test
```

Spins up real PostgreSQL, Redis, RabbitMQ via Testcontainers. No H2, no mocks for infrastructure.

| Test | Validates |
|------|-----------|
| `TenantIsolationFilterIT` | JWT-derived Hibernate filter prevents cross-tenant access by ID; spoofed tenant headers have no effect; unauthenticated requests rejected |
| `StripeWebhookIdempotencyIT` | Duplicate events deduplicated; concurrent delivery safe |
| `OutboxPollerRabbitDownIT` | Events survive broker outage; exponential backoff; DLQ |
| `AiJobRetryDeadLetterIT` | 3 retries then DLX; poison messages isolated; payload preserved |

---

## Local Development

```bash
docker-compose up -d postgres redis rabbitmq
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
cd frontend && npm install && npm run dev
```

### Demo workspace

After starting the backend with the `dev` or `demo` profile, the idempotent seed creates the `Support Demo` workspace and its sample tickets, team, billing history, API usage, audit events, and AI job records. The seed is excluded whenever the `prod` profile is active.

Login at `http://localhost:5173/login` with:

- Email: `owner@demo.example.com`
- Password: `DemoSupport123!`

The same demo password is used for the seeded admin, agent, and member accounts. These credentials are for local demonstration only.

To run the seed with the demo profile, start the backend with `-Dspring-boot.run.profiles=demo`.

See [docs/screenshots/README.md](docs/screenshots/README.md) for the six page capture checklist.

## Deployment

| Component | Platform | Config File |
|-----------|----------|-------------|
| Backend | Render | `render.yaml` |
| Frontend | Vercel | `vercel.json` |
| Database | Neon | `neon-setup.sql` |
