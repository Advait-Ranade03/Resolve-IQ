# API

Base path: `/api/v1`. In the `dev` profile, an interactive version is available at http://localhost:8080/swagger-ui.html.

## Conventions

**Authentication.** Send `Authorization: Bearer <accessToken>` with every request except those marked *public*. The refresh token travels in a cookie that the browser handles.

**Response format.**

```json
{ "success": true, "data": { }, "timestamp": "2026-12-08T10:15:30Z" }
```

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "...",
    "fieldErrors": { "title": "size must be between 5 and 200" },
    "requestId": "..."
  },
  "timestamp": "2026-12-08T10:15:30Z"
}
```

**Pages.** Lists with `page` (from 0) and `size` (up to 100) return `{ items, page, size, totalItems, totalPages }`.

**Status codes.**

| Code | Meaning |
|---|---|
| 200, 201, 202 | Success, created, accepted for background processing |
| 400 | Invalid input |
| 401 | Not signed in, or token expired |
| 403 | Signed in, but not allowed |
| 404 | Does not exist, or the caller may not know that it does |
| 409 | Conflicts with a rule or with someone else's change |
| 413 | File too large |
| 429 | Too many failed logins |

**Roles.** *Staff* means support engineer or administrator.

## Example

```bash
TOKEN=$(curl -s http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"maya.patel@northwind.example","password":"Demo@12345"}' | jq -r .data.accessToken)

curl -s http://localhost:8080/api/v1/tickets \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"title":"VPN disconnects","description":"The VPN drops every few minutes at home."}'
```

## Authentication

| Method | Path | Access | Body or note |
|---|---|---|---|
| POST | `/auth/login` | Public | `email`, `password` |
| POST | `/auth/register` | Public | `fullName`, `email`, `password`, `jobTitle?`, `departmentId`. Always creates an employee. |
| POST | `/auth/refresh` | Cookie | Returns a new access token and replaces the cookie |
| POST | `/auth/logout` | Cookie | Ends the session |
| GET, PUT | `/auth/me` | All | PUT: `fullName`, `jobTitle?` |
| POST | `/auth/change-password` | All | `currentPassword`, `newPassword`. Ends all sessions. |
| GET | `/public/registration-info` | Public | Organisation name and active departments |

Login, registration and refresh return `{ accessToken, expiresAt, user }`. Do not send an old bearer token with these requests: an expired one is refused even on public paths.

## Tickets

| Method | Path | Access | Body or note |
|---|---|---|---|
| GET | `/tickets` | All | See filters below. Employees only get their own. |
| POST | `/tickets` | All | `title` (5–200), `description` (10–10000), `category?`, `priority?` |
| GET | `/tickets/{id}` | Requester, staff | Includes `permissions` with the allowed actions |
| PUT | `/tickets/{id}` | If `canEdit` | `title`, `description`, `version`. 409 if someone else was faster. |
| PUT | `/tickets/{id}/classification` | Staff | `category`, `priority`, `supportTeam` |
| PUT | `/tickets/{id}/assignee` | Staff | `assigneeId`. Engineers can only choose themselves. |
| PUT | `/tickets/{id}/status` | Depends on the status | `status`, `resolutionNotes` (required for `RESOLVED`) |
| GET, POST | `/tickets/{id}/comments` | Requester, staff | `body`, `internal`. Employees never see internal notes. |
| GET | `/tickets/{id}/history` | Requester, staff | |
| GET, POST | `/tickets/{id}/attachments` | Requester, staff | Multipart field `file`: 10 MB, 10 files; png, jpg, jpeg, gif, pdf, txt, log, csv, docx, xlsx |
| GET | `/tickets/{id}/attachments/{attachmentId}` | Requester, staff | Download |

**Filters for `GET /tickets`**

| Parameter | Values |
|---|---|
| `q` | Text or number, such as `INC-1004` |
| `status`, `priority`, `category` | Repeat for several values: `status=OPEN&status=TRIAGED` |
| `departmentId`, `overdue` | Id, `true` |
| `scope` | `ALL`, `ASSIGNED_TO_ME`, `UNASSIGNED`, `REQUESTED_BY_ME` |
| `sort` | `createdAt`, `updatedAt`, `priority`, `number`, `due` or `title`, followed by `,asc` or `,desc` |

## Duplicates

| Method | Path | Access | Body or note |
|---|---|---|---|
| POST | `/tickets/duplicates/check` | All | `title`, `description` of a ticket not yet created |
| GET | `/tickets/{id}/duplicates` | Requester, staff | |
| GET | `/tickets/duplicates/pairs` | Staff | Similar pairs among open tickets |
| PUT | `/tickets/{id}/duplicate-of` | Staff | `duplicateOfId`, or `null` to remove the link |

For employees, candidates from colleagues have neither `ticketId` nor `title`.

## AI

| Method | Path | Access | Body or note |
|---|---|---|---|
| GET | `/ai/status` | All | Provider, models and availability |
| GET | `/ai/analyses` | Staff | Page of triage results |
| GET | `/tickets/{id}/recommendations` | Staff | All suggestions, newest first |
| POST | `/tickets/{id}/recommendations?type=TRIAGE` | Staff | `TRIAGE` or `RESOLUTION`. Answers 202; poll the list until the status is final. |
| POST | `/recommendations/{id}/decision` | Staff | `decision`: `ACCEPTED`, `EDITED` or `REJECTED`, plus `comment?` |

`EDITED` also needs `category`, `priority` and `supportTeam` for a triage, or `editedResolution` for a resolution.

| Recommendation status | Meaning |
|---|---|
| `PENDING`, `PROCESSING` | Waiting, running |
| `COMPLETED` | Produced by the configured provider |
| `FALLBACK` | The model failed and the rule-based engine answered |
| `FAILED` | No result |

## Knowledge base

| Method | Path | Access | Body or note |
|---|---|---|---|
| GET | `/knowledge/documents`, `/knowledge/documents/{id}` | All | Employees do not see support-only documents |
| POST | `/knowledge/documents` | Admin | Multipart: `file` (pdf, txt, md), `title?`, `category`, `audience` (`EVERYONE` or `SUPPORT_ONLY`) |
| POST | `/knowledge/documents/{id}/reindex` | Admin | |
| DELETE | `/knowledge/documents/{id}` | Admin | |
| GET | `/knowledge/search?q=&category=` | All | Matching passages, without a model |
| POST | `/knowledge/ask` | All | `question` (3–2000), `category?` |
| GET | `/knowledge/history` | All | The caller's own questions |

An answer contains `grounded`. If it is `false`, nothing relevant was found and `sources` is empty.

## Notifications, dashboards and analytics

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/notifications?unreadOnly=` | All | Page |
| GET | `/notifications/unread-count` | All | Number |
| POST | `/notifications/{id}/read`, `/notifications/read-all` | All | |
| GET | `/dashboard` | All | Figures for the caller's role |
| GET | `/analytics/overview?days=30` | Admin | 7 to 365 days |

In analytics, `open`, `criticalOpen` and `overdue` describe this moment. All other figures cover the chosen period.

## Administration

| Method | Path | Access | Note |
|---|---|---|---|
| GET, POST | `/users` | Admin | Filters `q` and `role` |
| PUT | `/users/{id}` | Admin | Nobody can change their own role or deactivate themselves |
| GET | `/users/engineers` | Staff | With number of active tickets |
| GET, POST | `/departments` | Admin | |
| PUT, DELETE | `/departments/{id}` | Admin | Only empty departments can be deleted |
| GET | `/categories`, `/sla-policies` | All | |
| PUT | `/categories/{code}`, `/sla-policies/{priority}` | Admin | |
| GET | `/settings` | Admin | |
| PUT | `/settings/{key}` | Admin | `value` |
| GET | `/audit-logs` | Admin | Page, newest first |

## Enumerations

| Type | Values |
|---|---|
| Status | `OPEN`, `TRIAGED`, `ASSIGNED`, `IN_PROGRESS`, `WAITING_FOR_USER`, `RESOLVED`, `CLOSED`, `REOPENED` |
| Priority | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| Category | `NETWORK`, `HARDWARE`, `SOFTWARE`, `DATABASE`, `SECURITY`, `ACCESS`, `DEPLOYMENT`, `OTHER` |
| Severity | `MINOR`, `MODERATE`, `MAJOR`, `SEVERE` |
| Support team | `NETWORK_OPERATIONS`, `DESKTOP_SUPPORT`, `APPLICATION_SUPPORT`, `DATABASE_ADMINISTRATION`, `SECURITY_OPERATIONS`, `IDENTITY_ACCESS`, `PLATFORM_ENGINEERING`, `SERVICE_DESK` |
| SLA state | `ON_TRACK`, `AT_RISK`, `BREACHED`, `PAUSED`, `MET` |
