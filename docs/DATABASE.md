# Database

PostgreSQL 17 with the pgvector extension. Flyway creates the schema from `backend/src/main/resources/db/migration`, and Hibernate only validates it (`ddl-auto: validate`).

| Script | Content |
|---|---|
| `V1__core_schema.sql` | Users, configuration, tickets, notifications, audit log |
| `V2__ai_and_knowledge.sql` | Recommendations, feedback, documents, vectors |
| `V3__reference_data.sql` | Roles, SLA targets, categories |

Demo data is not part of the migrations. `DemoDataSeeder` adds it when `DEMO_DATA` is on and there are no users yet.

## ER diagram

```mermaid
erDiagram
    departments |o--o{ users : "employs"
    users ||--o{ user_roles : "has"
    roles ||--o{ user_roles : "granted as"
    users ||--o{ refresh_tokens : "signs in with"

    users ||--o{ tickets : "requests"
    users |o--o{ tickets : "is assigned"
    departments |o--o{ tickets : "owns"
    ticket_categories ||--o{ tickets : "classifies"
    tickets |o--o{ tickets : "duplicate of"

    tickets ||--o{ ticket_comments : "has"
    tickets ||--o{ ticket_attachments : "has"
    tickets ||--o{ ticket_history : "has"
    tickets |o--o{ notifications : "causes"
    users ||--o{ notifications : "receives"

    tickets ||--o{ ai_recommendations : "is analysed in"
    ai_recommendations ||--o{ ai_feedback : "is judged in"
    users ||--o{ ai_feedback : "gives"
    tickets ||--o| ticket_embeddings : "is indexed as"

    ticket_categories ||--o{ knowledge_documents : "classifies"
    users |o--o{ knowledge_documents : "uploads"
    knowledge_documents ||--o{ knowledge_chunks : "is split into"
    users ||--o{ retrieval_history : "asks"

    tickets {
        uuid id PK
        bigint ticket_number UK
        varchar status
        varchar priority
        varchar category FK
        uuid requester_id FK
        uuid assignee_id FK
        uuid duplicate_of_id FK
        timestamptz response_due_at
        timestamptz resolution_due_at
        bigint version
    }
    users {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar support_team
        uuid department_id FK
        boolean active
    }
    ai_recommendations {
        uuid id PK
        uuid ticket_id FK
        varchar type
        varchar status
        varchar decision
        jsonb sources
        double confidence
    }
    knowledge_chunks {
        uuid id PK
        uuid document_id FK
        text content
        vector semantic_embedding
        vector lexical_embedding
    }
    ticket_embeddings {
        uuid ticket_id PK
        vector semantic_embedding
        vector lexical_embedding
    }
```

`sla_policies`, `app_settings` and `audit_logs` have no foreign keys and are not in the diagram.

## Relationships

| From | To | Type | Meaning |
|---|---|---|---|
| departments | users | 1 : n, optional | A user belongs to at most one department. A department with users or tickets cannot be deleted, only deactivated. |
| users | roles | n : m through `user_roles` | The schema allows several roles. The application assigns exactly one. |
| users | refresh_tokens | 1 : n | One row per issued token. `family_id` connects the tokens of one login. |
| users | tickets | 1 : n, twice | `requester_id` is required, `assignee_id` is optional. |
| departments | tickets | 1 : n, optional | Copied from the requester on creation, so reports stay correct after someone changes department. |
| ticket_categories | tickets, knowledge_documents | 1 : n | Referenced by `code`, so queries stay readable without a join. |
| tickets | tickets | 1 : n, optional | `duplicate_of_id` points to the main ticket. A check prevents a ticket from pointing to itself. |
| tickets | comments, attachments, history | 1 : n | Deleted with the ticket. Attachments store a file name and key; the file itself is on disk. |
| tickets | ai_recommendations | 1 : n | Each analysis is a new row, so earlier suggestions remain visible. |
| ai_recommendations | ai_feedback | 1 : n | Records who accepted, edited or rejected a suggestion. |
| tickets | ticket_embeddings | 1 : 0..1 | Kept apart because vectors are large and rarely needed. |
| knowledge_documents | knowledge_chunks | 1 : n | Replaced in one transaction when a document is indexed again. |
| users | notifications | 1 : n | Unique on `(user_id, dedup_key)`. |
| users | retrieval_history | 1 : n | Questions to the assistant, visible only to the person who asked. |

`audit_logs` has no foreign keys on purpose: entries must survive whatever they describe.

## Tables beyond the original specification

| Table | Why it exists |
|---|---|
| `refresh_tokens` | Rotation, theft detection and signing out everywhere |
| `ticket_categories` | Names and default teams can be changed by administrators |
| `app_settings` | Thresholds can be changed without a deployment |
| `ai_feedback` | Basis for the acceptance rate |
| `retrieval_history` | Earlier questions and answers with their sources |

## Indexes

| Index | Query it serves |
|---|---|
| `ix_tickets_requester`, `ix_tickets_assignee` | "My tickets" and "assigned to me" |
| `ix_tickets_status_priority`, `ix_tickets_category`, `ix_tickets_created` | Ticket filters and sorting |
| `ix_tickets_sla_open` (partial) | The SLA job, which only reads unfinished tickets |
| `ix_notifications_unread` (partial) | The unread counter |
| `ix_ai_recommendations_queue` (partial) | Waiting and interrupted analyses |
| `uq_users_email`, `uq_departments_name` on `lower(...)` | Uniqueness regardless of upper and lower case |
| Four HNSW indexes with `vector_cosine_ops` | Nearest neighbours for documents and tickets |

## Vectors

Each chunk and each ticket has two 768-dimensional vectors from different spaces that are never compared with each other:

- `semantic_embedding` comes from the Ollama model. It is empty until the model has been available. `semantic_model` records which model produced it.
- `lexical_embedding` is calculated inside the application and always present.

[AI_IMPLEMENTATION.md](AI_IMPLEMENTATION.md#two-kinds-of-vectors) explains when each is used. An embedding model with a different number of dimensions needs a migration that changes the column type.

## Conventions

- Primary keys are UUIDs. People see `ticket_number` as `INC-1001`.
- Times are `TIMESTAMPTZ` in UTC. The browser converts them to local time.
- Enumerations are `VARCHAR`, most of them with a `CHECK`. This keeps them readable and easier to extend than a PostgreSQL enum.
- Applied migrations are never edited. Every change is a new `V4__...sql`.
