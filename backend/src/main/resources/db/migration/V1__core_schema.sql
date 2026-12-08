CREATE EXTENSION IF NOT EXISTS vector;

-- ---------------------------------------------------------------- identity
CREATE TABLE departments (
    id          UUID PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);
CREATE UNIQUE INDEX uq_departments_name ON departments (lower(name));

CREATE TABLE roles (
    id   UUID PRIMARY KEY,
    name VARCHAR(40) NOT NULL UNIQUE CHECK (name IN ('ADMIN', 'SUPPORT_ENGINEER', 'EMPLOYEE'))
);

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    full_name     VARCHAR(120) NOT NULL,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    job_title     VARCHAR(120),
    support_team  VARCHAR(40),
    department_id UUID REFERENCES departments (id),
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL
);
-- Case-insensitive uniqueness: Ada@x.com and ada@x.com are the same person.
CREATE UNIQUE INDEX uq_users_email ON users (lower(email));
CREATE INDEX ix_users_department ON users (department_id);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);

-- Only the SHA-256 of a refresh token is stored, so a database leak does not leak sessions.
CREATE TABLE refresh_tokens (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id  UUID        NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    rotated_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);

-- ---------------------------------------------------------------- configuration
CREATE TABLE ticket_categories (
    id           UUID PRIMARY KEY,
    code         VARCHAR(40)  NOT NULL UNIQUE
        CHECK (code IN ('NETWORK','HARDWARE','SOFTWARE','DATABASE','SECURITY','ACCESS','DEPLOYMENT','OTHER')),
    display_name VARCHAR(80)  NOT NULL,
    description  VARCHAR(300),
    default_team VARCHAR(40)  NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL
);

CREATE TABLE sla_policies (
    id                 UUID PRIMARY KEY,
    priority           VARCHAR(20) NOT NULL UNIQUE CHECK (priority IN ('LOW','MEDIUM','HIGH','CRITICAL')),
    response_minutes   INTEGER     NOT NULL CHECK (response_minutes > 0),
    resolution_minutes INTEGER     NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    CHECK (resolution_minutes >= response_minutes)
);

CREATE TABLE app_settings (
    setting_key   VARCHAR(80) PRIMARY KEY,
    setting_value VARCHAR(200) NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL
);

-- ---------------------------------------------------------------- tickets
CREATE SEQUENCE ticket_number_seq START WITH 1001;

CREATE TABLE tickets (
    id                  UUID PRIMARY KEY,
    ticket_number       BIGINT       NOT NULL UNIQUE,
    title               VARCHAR(200) NOT NULL,
    description         TEXT         NOT NULL,
    status              VARCHAR(30)  NOT NULL CHECK (status IN
        ('OPEN','TRIAGED','ASSIGNED','IN_PROGRESS','WAITING_FOR_USER','RESOLVED','CLOSED','REOPENED')),
    priority            VARCHAR(20)  NOT NULL CHECK (priority IN ('LOW','MEDIUM','HIGH','CRITICAL')),
    category            VARCHAR(40)  NOT NULL REFERENCES ticket_categories (code),
    support_team        VARCHAR(40),
    requester_id        UUID         NOT NULL REFERENCES users (id),
    assignee_id         UUID REFERENCES users (id),
    department_id       UUID REFERENCES departments (id),
    duplicate_of_id     UUID REFERENCES tickets (id) ON DELETE SET NULL,
    resolution_notes    TEXT,
    response_due_at     TIMESTAMPTZ  NOT NULL,
    resolution_due_at   TIMESTAMPTZ  NOT NULL,
    sla_started_at      TIMESTAMPTZ  NOT NULL,
    first_responded_at  TIMESTAMPTZ,
    resolved_at         TIMESTAMPTZ,
    closed_at           TIMESTAMPTZ,
    waiting_since       TIMESTAMPTZ,
    paused_seconds      BIGINT       NOT NULL DEFAULT 0,
    response_breached   BOOLEAN      NOT NULL DEFAULT FALSE,
    resolution_breached BOOLEAN      NOT NULL DEFAULT FALSE,
    escalation_level    INTEGER      NOT NULL DEFAULT 0,
    escalated_at        TIMESTAMPTZ,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    CHECK (duplicate_of_id IS NULL OR duplicate_of_id <> id)
);
CREATE INDEX ix_tickets_requester ON tickets (requester_id, created_at DESC);
CREATE INDEX ix_tickets_assignee ON tickets (assignee_id, status);
CREATE INDEX ix_tickets_department ON tickets (department_id);
CREATE INDEX ix_tickets_status_priority ON tickets (status, priority);
CREATE INDEX ix_tickets_category ON tickets (category);
CREATE INDEX ix_tickets_created ON tickets (created_at DESC);
-- Partial index: the SLA scheduler only ever looks at unfinished tickets.
CREATE INDEX ix_tickets_sla_open ON tickets (resolution_due_at, response_due_at)
    WHERE status NOT IN ('RESOLVED', 'CLOSED');

CREATE TABLE ticket_comments (
    id         UUID PRIMARY KEY,
    ticket_id  UUID        NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    author_id  UUID        NOT NULL REFERENCES users (id),
    body       TEXT        NOT NULL,
    internal   BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_ticket_comments_ticket ON ticket_comments (ticket_id, created_at);

CREATE TABLE ticket_attachments (
    id            UUID PRIMARY KEY,
    ticket_id     UUID         NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    uploaded_by   UUID         NOT NULL REFERENCES users (id),
    original_name VARCHAR(255) NOT NULL,
    storage_key   VARCHAR(100) NOT NULL UNIQUE,
    content_type  VARCHAR(120) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_ticket_attachments_ticket ON ticket_attachments (ticket_id);

CREATE TABLE ticket_history (
    id         UUID PRIMARY KEY,
    ticket_id  UUID        NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    actor_id   UUID REFERENCES users (id),
    action     VARCHAR(40) NOT NULL,
    old_value  VARCHAR(500),
    new_value  VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_ticket_history_ticket ON ticket_history (ticket_id, created_at);

-- ---------------------------------------------------------------- notifications & audit
CREATE TABLE notifications (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    ticket_id      UUID REFERENCES tickets (id) ON DELETE CASCADE,
    type           VARCHAR(40)  NOT NULL,
    title          VARCHAR(200) NOT NULL,
    message        VARCHAR(1000) NOT NULL,
    dedup_key      VARCHAR(200) NOT NULL,
    read_at        TIMESTAMPTZ,
    email_status   VARCHAR(20)  NOT NULL CHECK (email_status IN ('SKIPPED','PENDING','SENDING','SENT','FAILED')),
    email_attempts INTEGER      NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    -- Idempotency guarantee: replaying an event can never notify the same person twice.
    CONSTRAINT uq_notifications_dedup UNIQUE (user_id, dedup_key)
);
CREATE INDEX ix_notifications_user ON notifications (user_id, created_at DESC);
CREATE INDEX ix_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;
CREATE INDEX ix_notifications_email ON notifications (updated_at) WHERE email_status IN ('PENDING', 'SENDING');

CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY,
    actor_id    UUID,
    actor_email VARCHAR(255),
    action      VARCHAR(60)  NOT NULL,
    entity_type VARCHAR(60),
    entity_id   VARCHAR(60),
    details     VARCHAR(1000),
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_audit_logs_created ON audit_logs (created_at DESC);
