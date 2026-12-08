# Interview preparation

## The project in one minute

> ResolveIQ is an IT support platform built with Spring Boot and React. Employees create tickets; a local language model suggests a category, priority and solution; engineers accept, edit or reject it. Answers come from company documents through retrieval-augmented generation on pgvector. I focused on what happens when things go wrong: the model has time limits, a circuit breaker and a rule-based fallback, so support keeps working without it. The model also never changes data by itself.

Run the full stack and the integration tests before the interview. The README lists what has been tested so far, and saying so honestly is better than being caught out.

## Java concepts by module

| Module | Concepts | Where to look |
|---|---|---|
| `enums` | Enums with behaviour, `EnumSet`, immutable maps, state machine | `TicketStatus`, `TicketWorkflow` |
| `dto` | Records, immutability, Bean Validation | `TicketDtos`, `AuthDtos` |
| `service.event` | Sealed interfaces, records, exhaustive `switch` | `TicketEvent`, `NotificationService` |
| `entity` | JPA mapping, lazy loading, `@Version`, `equals`/`hashCode` for entities | `BaseEntity`, `Ticket` |
| `repository` | Spring Data, Specifications, entity graphs, `JdbcTemplate`, text blocks | `TicketSpecifications`, `VectorRepository` |
| `service` | Transactions, dependency injection, `Optional`, injected `Clock` | `TicketService`, `SlaCalculator` |
| `security` | Filter chain, JWT, BCrypt, hashing, custom argument annotation | `SecurityConfig`, `AuthService`, `CurrentUser` |
| `ai` | Strategy and factory patterns, generics, functional interfaces, `synchronized`, interruption | `AiProvider`, `AiExecutionService`, `CircuitBreaker` |
| `embedding` | Arrays, hashing, vector maths, batch processing | `HashingEmbeddingProvider` |
| `rag` | Streams, file handling, text processing | `TextChunker`, `DocumentTextExtractor` |
| `notification` | Events, `@TransactionalEventListener`, idempotency | `NotificationService` |
| `scheduler` | `@Scheduled`, row locks with `SKIP LOCKED` | `SlaScheduler`, `SlaService` |
| `config` | Type-safe configuration, bounded thread pools, virtual threads | `AppProperties`, `AsyncConfig` |
| `exception` | Exception hierarchy, central handling | `GlobalExceptionHandler` |
| Tests | JUnit 5, parameterised tests, Mockito, AssertJ, Testcontainers | `TicketStatusTest`, `AiExecutionServiceTest` |

## Design patterns

| Pattern | Use |
|---|---|
| Strategy | `AiProvider`, `EmbeddingProvider` |
| Factory | `AiProviderFactory` |
| Observer | Ticket events and their listeners |
| State machine | Ticket status |
| Circuit breaker | `CircuitBreaker` |
| Specification | Ticket filters |
| Builder | Entities and larger responses, through Lombok |

SOLID in practice: `TicketAccessPolicy` has one responsibility, a new AI provider needs no change to existing classes, and services depend on the `AiProvider` interface rather than on Ollama.

## Likely questions

### Java and Spring

**Why records for DTOs but not for entities?**
DTOs are immutable values, which is what records are. JPA entities need a no-argument constructor, mutable state and proxies, none of which records offer.

**How do you implement `equals` and `hashCode` for entities?**
By id, with a constant hash code per class. The id is only assigned when the entity is saved. A hash based on it would change while the object sits in a `HashSet`.

**What does `@Transactional` do, and where is the trap?**
A proxy opens a transaction around the method. A call from within the same class bypasses the proxy, so the annotation has no effect. `RecommendationProcessor` uses `TransactionTemplate` for this reason and to keep transactions short.

**How do you avoid N+1 queries?**
Entity graphs load what a list needs, and a batch fetch size covers the rest. `open-in-view` is off, so lazy loading outside a service fails visibly instead of happening silently.

**What happens if two people edit the same ticket?**
The ticket has a `@Version`. The client sends back the version it read, and the second save gets a 409 with a message to refresh.

**Why a sealed interface for events?**
The compiler knows every event type. If I add one, each `switch` over the events stops compiling until it is handled.

**Why inject a `Clock`?**
SLA logic depends on time. With a fixed clock, tests can check exactly what happens one minute before a deadline.

### Concurrency

**Why is the AI call not inside a transaction?**
A call can take a minute. Holding a connection for that long would empty the pool and block the whole application.

**Why a bounded thread pool?**
An unbounded one accepts work until memory runs out. Here the queue is limited, and waiting analyses are rows in the database, so a maintenance job picks up whatever did not fit.

**Where do you use virtual threads, and why not everywhere?**
Each model call runs on a virtual thread, because it only waits for HTTP and can be abandoned at the time limit. The number of parallel analyses is still limited by a small pool of normal threads, since a local model handles few requests at once.

**How do two instances avoid doing the same work?**
An analysis is claimed by an update that only succeeds while its status is `PENDING`. The SLA job uses `FOR UPDATE SKIP LOCKED`. Notifications have a unique key.

### Security

**Why two tokens?**
The short access token is checked without a database query. The refresh token can be revoked. It is in an `HttpOnly` cookie that JavaScript cannot read, and the access token is only in memory.

**CSRF protection is disabled. Is that safe?**
Normal requests need an `Authorization` header, which browsers do not add by themselves. The only cookie is `SameSite=Strict` and limited to the authentication path.

**What if a refresh token is stolen?**
Each one works once. If a used token appears again, the whole family is revoked and both parties have to sign in.

**Why 404 and not 403 for someone else's ticket?**
403 would confirm that the ticket exists.

### AI

**What is RAG, and why not just ask the model?**
The model does not know our internal documents. RAG finds relevant passages first and has the model answer from them, with sources. New documents need no training.

**How do you prevent made-up answers?**
If no passage is similar enough, the model is not asked. Otherwise it must cite supplied excerpts, and the application checks those citations. This reduces the risk but does not remove it, so sources are always shown.

**What about prompt injection?**
Content is marked as data, but that is not a guarantee. The real protection is that the model has no tools and no write access, and that access rules apply before anything reaches the prompt.

**Why two vectors per row?**
Semantic vectors need the model. Lexical ones are calculated in Java, so search still works when the model is offline. They are not comparable, so each has its own column and threshold.

**What is cosine similarity?**
It compares the direction of two vectors and ignores their length. pgvector's `<=>` returns the cosine distance, so similarity is one minus that value.

**How does the circuit breaker work?**
After three failures in a row, calls stop for a minute and the fallback answers at once. Then one trial call decides whether to resume.

### Database

**Why PostgreSQL for vectors?**
A search filters by permission, topic and status in the same query. There is no second system to run or keep in sync.

**What is HNSW?**
A graph index for approximate nearest neighbours. It is fast but may miss a match. With strict filters it can return too few rows, which pgvector's iterative scans address at larger scale.

**Why partial indexes?**
The SLA job only reads open tickets. An index without the closed ones stays small while the table grows.

## What I would improve

1. A transactional outbox, so that no event is lost in a crash.
2. Business hours and holidays for the SLA.
3. A set of test questions with expected sources, to tune thresholds by measurement.
4. Redis for login limits with several instances.
5. Single sign-on through OpenID Connect.

Naming trade-offs like these usually impresses more than claiming there are none.

## Before the demo

- Start the stack early, and ask one question so that the model is loaded.
- Keep three browser profiles open: employee, engineer and administrator.
- Have Mailpit open to show the emails.
- Stop Ollama during the demo (`docker compose stop ollama`) and create another ticket. It shows the fallback live and is the best part of the story.
