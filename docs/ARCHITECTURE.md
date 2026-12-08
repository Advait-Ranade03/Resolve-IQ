# Architecture

ResolveIQ is a modular monolith: one Spring Boot application, one PostgreSQL database and a separate React frontend. A single team can build, test and deploy it as a unit, and the package boundaries leave room to split parts off later.

## Overview

```mermaid
flowchart LR
    Browser["Browser<br/>React"] -->|HTTP| Nginx["nginx<br/>static files, /api proxy"]
    Nginx --> API
    subgraph Backend["Spring Boot"]
        API["Controllers<br/>JWT, validation"] --> Services["Services<br/>rules, transactions"]
        Services --> Repos["Repositories<br/>JPA and JDBC"]
        Services -. after commit .-> Events["Event listeners"]
        Events --> Workers["AI workers"]
        Events --> Notify["Notifications"]
        Jobs["Schedulers<br/>SLA, recovery"] --> Services
    end
    Repos --> DB[("PostgreSQL<br/>pgvector")]
    Workers --> Ollama["Ollama"]
    Workers -. fallback .-> Rules["Rule-based engine"]
    Notify --> SMTP["SMTP server"]
    Services --> Files["File storage"]
```

In development the Vite server takes the place of nginx. In both cases the browser sees a single origin.

## Layers

| Layer | Packages | Responsibility |
|---|---|---|
| Web | `controller`, `dto`, `mapper`, `exception` | HTTP, validation, the response envelope. Entities never leave this boundary. |
| Business | `service`, `ai`, `rag`, `notification`, `audit` | Rules, transactions, events |
| Persistence | `entity`, `repository`, `embedding` | JPA for business data, JDBC for vector queries and reports |
| Cross-cutting | `security`, `config`, `scheduler` | Authentication, permissions, background jobs |

## What happens when a ticket is created

```mermaid
sequenceDiagram
    actor E as Employee
    participant S as TicketService
    participant DB as PostgreSQL
    participant W as AI worker
    participant M as Ollama
    E->>S: POST /tickets
    S->>DB: ticket, history, pending analysis
    S-->>E: 201 Created
    Note over S,W: after commit
    W->>DB: claim analysis (PENDING to PROCESSING)
    W->>M: cleaned title and description
    alt valid answer
        M-->>W: JSON
    else timeout, error or invalid output
        W->>W: rule-based engine
    end
    W->>DB: store suggestion
    Note over DB: the ticket is unchanged until an engineer decides
```

The employee never waits for the model, and no database connection is held while it works. If the server restarts in between, a maintenance job picks up the waiting analysis.

## Ticket workflow

```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> TRIAGED
    OPEN --> ASSIGNED
    TRIAGED --> ASSIGNED
    ASSIGNED --> IN_PROGRESS
    IN_PROGRESS --> WAITING_FOR_USER
    IN_PROGRESS --> RESOLVED
    WAITING_FOR_USER --> IN_PROGRESS
    WAITING_FOR_USER --> RESOLVED
    RESOLVED --> CLOSED
    RESOLVED --> REOPENED
    CLOSED --> REOPENED
    REOPENED --> ASSIGNED
    REOPENED --> IN_PROGRESS
```

`TicketStatus` holds the allowed transitions and `TicketAccessPolicy` decides who may make them. `ASSIGNED` is only reached by assigning someone. When the requester replies to a waiting ticket, it returns to `IN_PROGRESS` automatically.

## Permissions

| Action | Employee | Support engineer | Administrator |
|---|---|---|---|
| See tickets | Own | All | All |
| Classify, claim | – | Unassigned or own | All |
| Change status, resolve | Reopen own | Assigned to them | All |
| Assign to others | – | – | Yes |
| AI suggestions, internal notes | – | Yes | Yes |
| Support-only documents | – | Yes | Yes |
| Users, settings, analytics | – | – | Yes |

Role checks are on the controllers; ticket rules are in `TicketAccessPolicy`. The API tells the frontend which actions are possible for a ticket (`permissions`), so the frontend does not repeat the rules. A ticket that someone may not see returns 404 rather than 403, so ids cannot be probed.

## Authentication

| Token | Lifetime | Where it lives |
|---|---|---|
| Access token (JWT, HS256) | 15 minutes | Memory of the browser tab |
| Refresh token (random) | 7 days, single use | `HttpOnly`, `SameSite=Strict` cookie for `/api/v1/auth`; only its SHA-256 hash is stored |

Each refresh replaces the refresh token. If a replaced token is used again, the whole token family is revoked, because someone must have copied it. A window of 20 seconds tolerates two tabs refreshing at the same moment.

Five failed logins from one address for one account block further attempts for ten minutes. Changing a password ends all sessions.

## SLA monitoring

Each priority has a response and a resolution target. The resolution clock pauses while a ticket waits for the user, and the due date moves by that time. Every minute, `SlaScheduler` looks for tickets that are close to a target or past it. It locks rows with `FOR UPDATE SKIP LOCKED`, so several instances can run without processing the same ticket twice.

| Priority | First response | Resolution |
|---|---|---|
| Critical | 1 hour | 8 hours |
| High | 4 hours | 1 day |
| Medium | 8 hours | 3 days |
| Low | 1 day | 7 days |

## Decisions and trade-offs

| Decision | Why | Cost |
|---|---|---|
| Monolith instead of microservices | One transaction boundary, simple to run | Scales as a whole |
| pgvector instead of a separate vector database | Vectors, permissions and tickets in one query and one backup | Less suited to very large collections |
| Suggestions stored apart from tickets | AI output cannot change a ticket by accident, and decisions can be measured | One more step for engineers |
| Events after commit, without an outbox | No notifications about changes that were rolled back; simple | An event can be lost in a crash |
| No Redis | Nothing here needs it with one instance | Login limits and the settings cache are per instance |
| JDBC for vectors and reports | The `<=>` operator and aggregate queries do not fit JPA | SQL is only checked by the integration tests |
| Optimistic locking (`version`) | Concurrent edits are detected without holding locks | The second person has to reload |
| UUID keys plus a readable `INC-` number | Ids cannot be guessed; people still get a short reference | Larger indexes |

## Operations

- **Health:** `/actuator/health/liveness` and `/actuator/health/readiness`. Ollama is deliberately not part of either, because the application works without it.
- **Logs:** every line carries a request id, which error responses also return. The `prod` profile writes JSON.
- **Metrics:** `/actuator/metrics`, for administrators.
- **Shutdown:** running requests are finished first.
