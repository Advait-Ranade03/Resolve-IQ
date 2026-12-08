# ResolveIQ

ResolveIQ is an IT support and incident platform. Employees report problems, engineers resolve them, and a local language model helps with triage, resolutions, duplicate detection and questions about company documentation.

The model only makes suggestions. Nothing it writes changes a ticket until a person accepts it, and the application keeps working when the model is offline.

| | |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security, Spring Data JPA, Spring AI, Flyway |
| Database | PostgreSQL 17 with pgvector |
| AI | Ollama (`llama3.2:3b`, `nomic-embed-text`), with a rule-based engine as fallback |
| Frontend | React 19, TypeScript, Vite, Tailwind CSS 4, TanStack Query, Recharts |
| Delivery | Docker Compose, GitHub Actions, Testcontainers |

> **Test status.** The backend unit and wiring tests and the frontend build pass. The database tests, the Docker images and calls to a real Ollama model have **not been run yet**, because the development machine had neither Docker nor pgvector. [What has been tested](#what-has-been-tested) has the details.

## Quick start with Docker

You need Docker Desktop, or Docker Engine with Compose 2.20 or later.

1. Copy `.env.example` to `.env`.
2. In `.env`, set `DB_PASSWORD` and `JWT_SECRET`. The secret needs at least 32 characters.
3. Start the application:

   ```
   docker compose up --build
   ```

   This runs without a language model and uses the rule-based engine. To include Ollama, which downloads about 2.3 GB of models the first time, use this instead:

   ```
   docker compose --profile ai up --build
   ```

4. Open http://localhost:3000 and sign in with a demo account.

| Address | What it is |
|---|---|
| http://localhost:3000 | Application |
| http://localhost:8080/swagger-ui.html | API explorer (not in the `prod` profile) |
| http://localhost:8025 | Mailpit, which catches all outgoing email |

If port 5432 is already used by a local PostgreSQL, set `DB_PORT=5433` in `.env`. [SETUP_GUIDE.md](docs/SETUP_GUIDE.md) covers running without Docker, production settings and troubleshooting.

## Demo accounts

These exist only when demo data is enabled, which is the default in the `dev` profile. The password for all of them is `Demo@12345`, or whatever you set as `DEMO_PASSWORD`.

| Email | Role | Good for showing |
|---|---|---|
| admin@northwind.example | Administrator | Analytics, users, settings, assigning tickets |
| priya.nair@northwind.example | Support engineer | Working on tickets, AI suggestions |
| daniel.kim@northwind.example | Support engineer | A second engineer, for permission checks |
| maya.patel@northwind.example | Employee | Reporting a problem, asking the assistant |

There are four more employees: `sam.okafor`, `tom.becker`, `elena.rossi` and `omar.haddad`.

## A five-minute demo

1. Sign in as **Maya** and create a ticket titled "VPN disconnects every few minutes". Similar open tickets appear while you type. Tickets from colleagues show no title, because Maya may not read them.
2. Ask the **Knowledge assistant** why the VPN disconnects. The answer lists its sources. Then ask about the lunch menu: the assistant says it does not know.
3. Sign in as **Priya** and open the new ticket. Accept or edit the triage suggestion, then choose **Assign to me** and **Start work**.
4. Choose **Suggest a resolution**, accept it, and resolve the ticket with the pre-filled notes.
5. Sign in as **Alex** (admin) and open **Analytics**, **SLA monitoring** and the audit log under **Settings**.

## Screenshots

These show the real frontend with sample API responses, taken before the full stack could be run.

| | |
|---|---|
| ![Administrator dashboard](docs/screenshots/admin-dashboard.png) Administrator dashboard | ![Ticket with AI suggestions](docs/screenshots/ticket-detail.png) Ticket with AI suggestions |
| ![Analytics](docs/screenshots/analytics.png) Analytics | ![Analytics in dark mode](docs/screenshots/dark-analytics.png) Dark mode |
| ![Knowledge assistant](docs/screenshots/assistant.png) Knowledge assistant | ![New ticket with duplicate check](docs/screenshots/create-ticket.png) Duplicate check while typing |
| ![SLA monitoring](docs/screenshots/sla.png) SLA monitoring | ![Mobile ticket view](docs/screenshots/mobile-ticket.png) Mobile |

## Features

| Area | Implemented |
|---|---|
| Accounts | Registration, login, short-lived JWT with rotating refresh tokens, login lockout, three roles |
| Tickets | Create, edit, search, filter, sort, assign, comment, internal notes, attachments, full history |
| Workflow | Eight statuses with enforced transitions, resolution notes required, reopening |
| SLA | Targets per priority, pause while waiting for the user, warnings, escalation |
| Triage | Category, priority, severity, team, summary, confidence; accept, edit or reject |
| Resolution | Causes, steps and a draft resolution, with sources from the knowledge base |
| Knowledge base | PDF, TXT and Markdown upload, chunking, embeddings, support-only documents |
| Assistant | Answers with sources, "I don't know" when nothing relevant is found, history |
| Duplicates | Check while typing, per ticket and across open tickets; linking is always manual |
| Notifications | In-app and email, each event at most once per person in the app |
| Analytics | Volume, distributions, response and resolution times, AI acceptance, recurring incidents |
| Administration | Users, departments, categories, SLA targets, AI thresholds, audit log |

### The 18 pages

Login · Registration · Admin dashboard · Employee dashboard · Support engineer dashboard · Create ticket · Ticket details · Ticket management · AI ticket analysis · Knowledge base · AI knowledge assistant · Duplicate detection · SLA monitoring · Notifications · Analytics · User management · Department management · Settings

## What has been tested

| Check | Result |
|---|---|
| Backend compiles for Java 21 and the jar builds | Passed (on JDK 23) |
| Unit tests: workflow, SLA, permissions, auth, AI fallback, output parsing, chunking, notifications | Passed |
| Application starts with the database layer stubbed; entity mappings, JPQL and role rules are checked | Passed |
| Frontend type check and production build | Passed |
| Frontend in a real browser against a mock API: all pages, light and dark, mobile, token refresh, ticket actions | Passed |
| Integration tests against PostgreSQL: 11 tests covering migrations, vector search and the ticket lifecycle | **Written, not run** |
| Frontend together with the running backend | **Not run** |
| Docker images, Compose stack and GitHub Actions workflow | **Written, not run** |
| Triage, answers and embeddings from a real Ollama model | **Not run** |

The last backend run had 146 tests: 135 passed, none failed, and the 11 integration tests were skipped. With Docker running, `./mvnw verify` in `backend/` runs all of them.

## Tests and builds

```
cd backend
./mvnw verify          # Windows: mvnw.cmd verify

cd frontend
npm ci
npm run build          # type check and production build
```

The integration tests use Testcontainers. Without Docker they are skipped locally, but never in CI. You can also point them at an empty PostgreSQL database that has pgvector, using `TEST_DB_URL`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD`.

## Project structure

```
backend/
  src/main/java/com/resolveiq/
    controller/  dto/  mapper/        HTTP layer
    service/  service/event/          business rules and domain events
    entity/  enums/  repository/      persistence
    security/                         JWT, login limits, ticket permissions
    ai/                               providers, fallback, output checks
    embedding/  rag/                  vectors, chunking, retrieval, answers
    notification/  scheduler/  audit/ background work and audit trail
    config/  exception/               configuration and error handling
  src/main/resources/
    db/migration/  prompts/  demo/    Flyway scripts, prompts, sample data
  src/test/java/                      unit, wiring and integration tests
frontend/
  src/api/  lib/  components/  pages/
docs/
docker-compose.yml  .env.example  .github/workflows/ci.yml
```

## Known limitations

- A crash between saving a ticket and handling its event can lose that notification. A transactional outbox would close this gap.
- Email is sent at least once, so a crash while sending can cause a second copy.
- Login lockouts are counted per backend instance. Running several instances would need a shared store such as Redis.
- Changing a role or deactivating a user takes effect after at most 15 minutes, when the current access token expires.
- SLA targets run around the clock. There are no business hours or holidays.
- Scanned PDFs need text recognition first. Uploaded originals are not kept, only their text.
- Masking personal data in prompts uses patterns. It removes email addresses, phone numbers, card numbers and typical secrets, but not names in free text.
- The comparison of all open tickets covers the newest 500.
- Suggestions are in English, and their quality depends on the model. The similarity thresholds are starting values that have not been calibrated on real tickets.

## Roadmap

| Phase | Content | State |
|---|---|---|
| 1 | Schema, authentication, roles | Code complete |
| 2 | Tickets, workflow, SLA, notifications | Code complete |
| 3 | AI triage, resolution, RAG, duplicates | Code complete |
| 4 | Frontend, analytics, administration | Code complete |
| 5 | Docker, CI, documentation | Code complete |
| 6 | Run the integration tests and the full stack; tune thresholds with a real model | **Next** |
| Later | Outbox, business hours, single sign-on, shared rate limiting, OCR | Ideas |

## Documentation

- [Architecture](docs/ARCHITECTURE.md): structure, key decisions and their trade-offs
- [Database](docs/DATABASE.md): ER diagram, relationships, indexes
- [API](docs/API_DOCUMENTATION.md): endpoints, formats, errors
- [AI implementation](docs/AI_IMPLEMENTATION.md): triage, RAG, duplicates, safety
- [Setup guide](docs/SETUP_GUIDE.md): installation, all settings, troubleshooting
- [Interview preparation](docs/INTERVIEW_PREPARATION.md): Java concepts per module, likely questions
