# Setup guide

## Choose a way to run it

| | Docker Compose | Local development |
|---|---|---|
| Best for | Trying it out, demos | Changing code |
| You need | Docker Desktop, or Docker Engine with Compose 2.20+ | JDK 21+, Node.js 22+, and PostgreSQL with pgvector |
| Address | http://localhost:3000 | http://localhost:5173 |

Plan for about 4 GB of free memory, or 8 GB with Ollama. Maven does not need to be installed, because the project includes the Maven wrapper.

## Docker Compose

1. Copy `.env.example` to `.env`:
   - Windows: `copy .env.example .env`
   - macOS or Linux: `cp .env.example .env`
2. Set `DB_PASSWORD` and `JWT_SECRET` in `.env`. To generate a secret:
   - PowerShell: `[guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')`
   - macOS or Linux: `openssl rand -base64 48`
3. Run `docker compose up --build`. The first build takes several minutes.

To stop it, use `docker compose down`. Adding `--volumes` also deletes the database and all uploaded files.

### With a language model

Either let Compose run Ollama:

```
docker compose --profile ai up --build
```

Or use an Ollama installation on your computer, which can use its graphics card:

```
ollama pull llama3.2:3b
ollama pull nomic-embed-text
```

Then set `OLLAMA_BASE_URL=http://host.docker.internal:11434` in `.env` and start without the profile. On Linux, Ollama must also listen beyond localhost (`OLLAMA_HOST=0.0.0.0`).

The sidebar shows whether the model is reachable. Until then, the rule-based engine answers.

## Local development

### 1. Database

The simplest way is to run only the database in Docker, after creating `.env` as above:

```
docker compose up -d postgres
```

To use an installed PostgreSQL instead, first [install pgvector](https://github.com/pgvector/pgvector#installation) for your version. Then, as a superuser:

```sql
CREATE USER resolveiq WITH PASSWORD 'choose-a-password';
CREATE DATABASE resolveiq OWNER resolveiq;
\c resolveiq
CREATE EXTENSION vector;
```

### 2. Backend

PowerShell:

```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:DB_PASSWORD = "the password you chose"
.\mvnw.cmd spring-boot:run
```

macOS or Linux:

```bash
cd backend
SPRING_PROFILES_ACTIVE=dev DB_PASSWORD='the password you chose' ./mvnw spring-boot:run
```

`JAVA_HOME` must point to a JDK 21 or later. The `.env` file is only read by Docker Compose, not by this command.

The first start creates the schema and the demo data. Check it at http://localhost:8080/actuator/health.

### 3. Frontend

```
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. The development server forwards `/api` to port 8080. For another address, set `VITE_API_TARGET`.

### 4. Ollama (optional)

Install it from https://ollama.com and pull the two models shown above. The backend finds it at `http://localhost:11434`.

## Settings

| Variable | Default | Meaning |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | none (Compose: `dev`) | `dev` or `prod` |
| `DB_URL` | `jdbc:postgresql://localhost:5432/resolveiq` | Database |
| `DB_USERNAME`, `DB_PASSWORD` | `resolveiq`, empty | Database login |
| `DB_POOL_SIZE` | `15` | Maximum number of connections |
| `JWT_SECRET` | none | At least 32 characters. Only the `dev` profile starts without it and then uses a random key. |
| `SECURE_COOKIES` | `true` (`dev`: `false`) | Send the session cookie only over HTTPS |
| `FRONTEND_URL` | `http://localhost:5173` (Compose: port 3000) | Address in the browser; used for CORS and links in emails |
| `ORGANIZATION_NAME` | `Northwind Systems` | Shown on the registration page |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | empty | Create the first administrator if none exists |
| `DEMO_DATA`, `DEMO_PASSWORD` | off (`dev`: on, `Demo@12345`) | Sample data in an empty database |
| `AI_PROVIDER` | `ollama` | `ollama` or `rule-based` |
| `AI_TIMEOUT` | `90s` | Longest wait for one model answer |
| `AI_READ_TIMEOUT` | `120s` | Network limit; keep it above `AI_TIMEOUT` |
| `AI_WORKER_THREADS` | `2` | Analyses at the same time |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama server |
| `OLLAMA_CHAT_MODEL` | `llama3.2:3b` | Any Ollama chat model |
| `OLLAMA_EMBEDDING_MODEL` | `nomic-embed-text` | Must return 768 dimensions |
| `MAIL_ENABLED` | `false` (Compose: `true`) | Send emails |
| `MAIL_HOST`, `MAIL_PORT` | `localhost`, `1025` | SMTP server |
| `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_STARTTLS` | empty, empty, `false`, `false` | SMTP login and encryption |
| `MAIL_FROM` | `support@northwind.example` | Sender |
| `STORAGE_DIR` | `./data/uploads` | Attachments |
| `SERVER_PORT` | `8080` | Backend port |

`docker-compose.yml` passes on the variables listed in it. To use one of the others in Compose, such as `AI_WORKER_THREADS`, add it to the `backend` service.

## Production

- Use `SPRING_PROFILES_ACTIVE=prod` and `DEMO_DATA=false`.
- Set `ADMIN_EMAIL` and `ADMIN_PASSWORD` for the first start. Sign in, change the password, then remove both variables.
- Create departments before employees register, since registration requires one.
- Put HTTPS in front of the frontend container and set `FRONTEND_URL` to the public address. Without HTTPS, browsers do not send the session cookie and people are signed out on every reload.
- The frontend's nginx passes the address of its direct client to the login limiter. Behind another proxy, configure nginx's `real_ip` module, otherwise everyone shares one address.
- Keep secrets in your platform's secret store.
- Back up the database and the `uploads` volume together.

## Troubleshooting

| Symptom | Cause and solution |
|---|---|
| `extension "vector" is not available` | PostgreSQL lacks pgvector. Use the Compose database or install the extension. |
| `permission denied to create extension` | Run `CREATE EXTENSION vector;` once as a superuser. |
| `JWT_SECRET is required` | Set it, or use the `dev` profile. |
| Port 5432 is in use | Set `DB_PORT=5433` in `.env`. For a backend outside Docker, also adjust `DB_URL`. |
| `password authentication failed` after changing `DB_PASSWORD` | The volume keeps the first password. Change it in the database, or delete the volume if its data can go. |
| "Language model offline" in the sidebar | Check that Ollama runs and that `ollama list` shows both models. |
| Suggestions are often marked as fallback | The model is too slow for this computer. Raise `AI_TIMEOUT` and `AI_READ_TIMEOUT`, or choose a smaller model. |
| No demo accounts | Demo data is only added to a database without users. |
| "The server cannot be reached" in the browser | The backend is not running or still starting. |
| Login blocked | Wait ten minutes, or restart the backend. |
| Integration tests are skipped | Start Docker, or set `TEST_DB_URL`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD`. |
