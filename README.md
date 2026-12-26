# NeuronixAI backend

**Chat with specialist AI agents that know your documents.** This repository is the Spring Boot backend: users, security, chats, documents, search, background jobs and live answers.

[![CI](https://github.com/akumi07/NeuronixAI/actions/workflows/ci.yml/badge.svg)](https://github.com/akumi07/NeuronixAI/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-437291)
![Spring Boot 4](https://img.shields.io/badge/Spring_Boot-4-6DB33F)
![PostgreSQL + pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169E1)

**Live demo: [neuronixai.site](https://neuronixai.site)**. It runs on free hosting and sleeps when nobody is there, so the first visit takes about a minute.

![A chat answer with a source from an uploaded PDF](https://raw.githubusercontent.com/akumi07/NeuronixAi-frontend/main/docs/images/chat.png)

<sub>A local copy of the app with prepared example answers.</sub>

- [What it is](#what-it-is)
- [Architecture](#architecture)
- [This repository](#this-repository)
- [Getting started](#getting-started)
- [API](#api)
- [Security](#security)
- [Deployment and monitoring](#deployment-and-monitoring)
- [Limitations and roadmap](#limitations-and-roadmap)
- [Contributing](#contributing)

## What it is

A normal chatbot does not know your documents, sometimes invents facts, and uses one prompt for everything. NeuronixAI is different:

- **Five agents:** general, knowledge, planning, coding and research. The app picks one and says why, or you choose.
- **Answers from your PDFs**, with document, page and passage. If the documents don't contain it, the answer says so.
- **Upload once, use everywhere.** PDFs are processed in the background and grouped in knowledge bases.
- **From PDF to code:** requirements, then a plan, then the files.
- **Stop and continue.** Long tasks save each finished step, and they go on when you close the browser.
- **Web research** with sources.

## Architecture

```mermaid
flowchart LR
  B([Browser]) --> F[Frontend<br/>React]
  B -->|HTTPS, live events| J[<b>Backend</b><br/>Spring Boot<br/><i>this repository</i>]
  J -->|chat turn| P[ai-service<br/>FastAPI, LangGraph]
  P -->|find passages| J
  J --> D[(PostgreSQL<br/>+ pgvector)]
  J --> S[(S3-compatible<br/>storage)]
  J -.-> R[(Redis,<br/>optional)]
  J -->|embeddings| O[OpenAI]
  P -->|answers| O
  P --> T[Tavily, web pages]
  style J fill:#1f6656,color:#fff
```

| Repository | Job |
| --- | --- |
| **NeuronixAI** (here) | Owns all user data and every access check |
| [NeuronixAi-pythonservice](https://github.com/akumi07/NeuronixAi-pythonservice) | Chooses and runs the agents. Only this backend may call it |
| [NeuronixAi-frontend](https://github.com/akumi07/NeuronixAi-frontend) | The web app |

## This repository

### Technology

| Choice | Why |
| --- | --- |
| Java 21, virtual threads | An AI answer mostly waits. Waiting in a virtual thread costs almost nothing |
| Spring Boot 4, Spring Security | Separate filter chains for users, for the ai-service and for metrics |
| PostgreSQL 17 with pgvector 0.8+ | Data, vectors and the job queue in one place and one transaction |
| JPA and plain SQL | JPA for normal objects, SQL for the queue and the vector search |
| Flyway | Every change of the tables is a numbered file |
| Server-Sent Events | Live answers over plain HTTP |
| Resilience4j | A circuit breaker in front of the ai-service |
| Redis, optional | Needed only with more than one server |

### Folders

```text
src/main/java/com/neuronix/
  auth, session, otp, security   sign-in, tokens, one-time codes
  chat, agent                    conversations, live answers, the call to the ai-service
  document, rag, knowledgebase   uploads, processing, search, groups
  job, notification              background queue, saved and live notifications
  ratelimit, store, usage        limits
  internal                       the search API for the ai-service
  config, exception              settings, filter chains, one error format
src/main/resources/db/migration/ Flyway files, V1 to V15
docs/contracts/ai-service.yaml   the contract with the ai-service
cloudflare/                      Worker in front of the live API
docker/, docker-compose.yml      databases, all services, monitoring
load-test/, scripts/             k6 tests, smoke test for a deployed app
```

### A chat message

```mermaid
sequenceDiagram
  participant B as Browser
  participant J as Backend
  participant D as PostgreSQL
  participant P as ai-service
  B->>J: POST /api/v1/chat/stream
  J->>D: Lock the chat, check limits, save question + RUNNING answer
  J-->>B: start
  J->>P: Message, history, ids of attached documents
  P-->>J: route (agent and reason)
  J-->>B: route
  opt Knowledge agent
    P->>J: POST /internal/v1/rag/retrieve
    J->>D: Nearest passages of this user's documents
    J-->>P: Passages with pages
  end
  loop Text
    P-->>J: token
    J-->>B: token
  end
  P-->>J: done
  J->>D: Save answer, sources, used tokens
  J-->>B: done
```

No transaction is open while the agents work. If the browser leaves, the task goes on and the user gets a notification. A stopped answer is saved as `INTERRUPTED`; the message `continue` goes on with it.

### An uploaded PDF

```mermaid
sequenceDiagram
  participant B as Browser
  participant J as Backend
  participant D as PostgreSQL
  participant W as JobWorker
  participant O as OpenAI
  B->>J: POST /api/v1/documents
  J->>J: Check content, hash it, store the file
  J->>D: One transaction: document QUEUED + job
  J-->>B: 200, QUEUED
  W->>D: Claim the job (SKIP LOCKED, 2 minute lease)
  W->>W: Text per page, chunks of up to 1,000 characters
  W->>O: Embeddings
  W->>D: One transaction: chunks + READY + notification
  W-->>B: Live notification
```

The queue is the table `jobs`. A crash can't lose a job, because it is saved together with the document. Failed jobs are tried 5 times in about 40 minutes and then stay as `DEAD`. Jobs can run twice, so a `JobConsumer` must do no harm when it repeats.

## Getting started

### You need

Git, JDK 21 and Docker Desktop. For real answers also an [OpenAI key](https://platform.openai.com/api-keys).

### Run the backend

```bash
git clone https://github.com/akumi07/NeuronixAI.git
cd NeuronixAI
docker compose up -d          # PostgreSQL on port 5433, Redis on 6380
cp .env.example .env          # then fill it in, see below
```

For the local database use `DB_URL=jdbc:postgresql://localhost:5433/neuronix`, `DB_USERNAME=neuronix` and the password from `docker-compose.yml`.

Spring does not read `.env` by itself. In IntelliJ, open the run configuration and choose the file under **Environment variables**. In a terminal:

```bash
set -a; . ./.env; set +a      # Git Bash, macOS, Linux
./mvnw spring-boot:run
```

Check: http://localhost:8080/actuator/health answers `{"status":"UP"}`. With `API_DOCS_ENABLED=true`, Swagger UI is at http://localhost:8080/swagger-ui.html.

### Run everything in Docker

Put the three repositories next to each other as `backend`, `ai-service` and `frontend/NeuronixAi-frontend` (or set `AI_SERVICE_DIR` and `FRONTEND_DIR`). Fill in both `.env` files. Then:

```bash
docker compose --profile app up -d --build
```

Open http://localhost:5173. The first build downloads a lot and can take 20 minutes. Stop with `docker compose --profile app down`; the data stays.

### Settings

All settings are environment variables. `.env.example` has them with comments.

| Name | Purpose | Example or default | Required |
| --- | --- | --- | --- |
| `DB_URL` | Database address | `jdbc:postgresql://localhost:5433/neuronix` | **Yes** |
| `DB_USERNAME`, `DB_PASSWORD` | Database account | `neuronix` | **Yes** |
| `JWT_SECRET` | Signs access tokens, at least 32 random bytes | `openssl rand -hex 32` | **Yes** |
| `OPENAI_API_KEY` | Embeddings, and chat without the ai-service | `sk-...` | **Yes** |
| `SPRING_PROFILES_ACTIVE` | `dev` prints emails and allows cookies without HTTPS. Never in production | `dev` | Local |
| `APP_CORS_ALLOWED_ORIGINS` | Addresses of the frontend, with commas | `http://localhost:5173` | Production |
| `AI_ORCHESTRATOR_ENABLED` | `true` uses the agents. `false` uses one model without documents | `false` | |
| `AI_SERVICE_BASE_URL` | Address of the ai-service | `http://localhost:8001` | With agents |
| `INTERNAL_TOKEN` | Shared with the ai-service, at least 32 characters | `openssl rand -hex 32` | With agents |
| `AI_SERVICE_RETRY_DELAY` | Pause before calling a sleeping ai-service again | `1s` | |
| `AI_SERVICE_GOOGLE_METADATA` | Only on Google Cloud Run | empty | |
| `S3_BUCKET`, `AWS_REGION` | Storage for PDFs | `neuronix-ai-documents`, `eu-north-1` | For uploads |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | Read by the AWS library, also for other S3-compatible storage | | For uploads |
| `API_DOCS_ENABLED` | Swagger UI | `false` | |
| `MAIL_MODE` | `log` (only with `dev`) or `smtp` | `smtp` | |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | Mail provider | port `587` | For emails |
| `AUTH_EMAIL_VERIFICATION_ENABLED` | New accounts must enter an emailed code | `false` | |
| `JWT_ACCESS_TTL`, `JWT_REFRESH_TTL` | How long tokens live | `15m`, `14d` | |
| `AUTH_COOKIE_SECURE`, `AUTH_COOKIE_SAME_SITE` | Refresh cookie | `true`, `Strict` | |
| `FORWARD_HEADERS_STRATEGY` | `native` behind a trusted proxy | `none` | |
| `PROXY_SECRET` | Only behind the Cloudflare Worker. `/api` then answers nobody else | empty | |
| `REDIS_URL` | Shared counters for several servers | `redis://localhost:6380` | |
| `JOBS_WORKERS` | PDFs processed at the same time | `2` | |
| `DOCUMENTS_MAX_PER_USER`, `DOCUMENTS_MAX_PAGES` | Limits for PDFs | `100`, `300` | |
| `AUTH_`, `CHAT_`, `UPLOAD_`, `API_RATE_LIMIT_PER_MINUTE` | Requests per minute | `30`, `20`, `120`, `300` | |
| `CHAT_TOKENS_PER_DAY` | AI tokens per user in 24 hours | `200000` | |
| `LOG_FORMAT` | `ecs` for JSON logs | empty | |
| `METRICS_TOKEN` | Opens `/actuator/prometheus`. Not the same value as `INTERNAL_TOKEN` | empty: closed | |

### Tests

```bash
./mvnw verify
node --test cloudflare/api-worker.test.mjs
```

Docker must be running: the tests start their own PostgreSQL. OpenAI, S3 and email are replaced, so tests cost nothing and need no keys. Tests of the whole system in a browser are in the [frontend repository](https://github.com/akumi07/NeuronixAi-frontend#tests).

### Common problems

| Problem | Solution |
| --- | --- |
| `Could not resolve placeholder 'DB_URL'` | The `.env` file is not loaded. See above |
| The Neon database is not found (`UnknownHostException`), for example with Jio in India | The provider's DNS does not know the address. Use `1.1.1.1` or `8.8.8.8` as DNS server in Windows |
| Flyway: `Migration checksum mismatch` | A merged migration was changed. Undo that and add a new file |
| `MAIL_MODE=log` stops the start | It works only with `SPRING_PROFILES_ACTIVE=dev` |
| Sign-in works, but a reload signs you out | The browser refuses the cookie. Locally use the `dev` profile; live, frontend and API must share one domain |
| Chat answers 503 `AI_UNAVAILABLE` | Is the ai-service running, with the same `INTERNAL_TOKEN`? Is the OpenAI key valid? |
| Every search fails with many documents | pgvector is older than 0.8 |
| Port 8080 is in use | Another backend is running, perhaps in the IDE or in Docker |

## API

All addresses start with `/api/v1`. Send `Authorization: Bearer <access token>`, except for the sign-in endpoints.

| Area | Endpoints |
| --- | --- |
| Sign-in (`/auth`) | `POST register`, `login`, `refresh`, `logout`, `change-password`, `forgot-password/request`, `forgot-password/verify-otp`, `forgot-password/reset`, `verify-email-otp`, `resend-otp` |
| Chat | `POST /chat/stream` (live events), `POST /chat` (one answer) |
| Conversations (`/conversations`) | `GET` list and search, `GET /{id}/messages`, `PATCH /{id}`, `DELETE /{id}`, `POST /{id}/stop`, `GET /{id}/attachments` |
| Documents (`/documents`) | `POST` one PDF, `POST /batch` up to 10, `GET`, `GET /{id}`, `POST /{id}/process` try again, `DELETE /{id}` |
| Knowledge bases (`/knowledge-bases`) | `GET`, `POST`, `GET`, `PUT`, `DELETE /{id}`, `GET /{id}/documents`, `PUT`, `DELETE /{id}/documents/{documentId}` |
| Notifications (`/notifications`) | `GET`, `GET /unread-count`, `POST /read?upToId=`, `GET`, `PUT /preferences`, `GET /stream` (live events) |
| Account | `GET /users/me`, `DELETE /users/me/data` (needs the password), `GET /usage` |

```bash
curl -N http://localhost:8080/api/v1/chat/stream \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"message": "How many vacation days do I get?", "agent": "knowledge", "attachments": {"documentIds": [15]}}'
```

Only `message` is required. The stream sends `start`, `route`, `stage`, `tool` and `token`, and ends with `done` or `error`.

Lists are arrays; the header `X-Has-More` says whether there is another page. Every error has the same shape, and `error` is a stable code:

```json
{"timestamp": "...", "status": 404, "error": "DOCUMENT_NOT_FOUND", "message": "...", "path": "/api/v1/..."}
```

**Internal:** `POST /internal/v1/rag/retrieve` finds passages for the ai-service. It needs the header `X-Internal-Token`. Don't make `/internal/**` reachable from the internet. Both directions are described in [docs/contracts/ai-service.yaml](docs/contracts/ai-service.yaml).

## Security

- **Sessions:** access tokens live 15 minutes. Refresh tokens change on every use, are in an `HttpOnly` cookie and are stored only as a keyed hash. A stolen one that is used again ends the session.
- **Access:** every query contains the user. Other users' things answer 404. A test reads all endpoints from Spring and fails when a new one is not protected.
- **Password reset:** 6-digit codes, 10 minutes, 5 guesses, the same answer for unknown emails.
- **Limits:** per minute, 3 answers at a time, a daily token budget. Too many requests get 429 with `Retry-After`.
- **Uploads:** the content must be a PDF; limits for size, pages and number; random names in the storage.
- **Secrets** come only from environment variables. The ai-service, the metrics and the proxy have separate ones.

[SECURITY_REVIEW.md](SECURITY_REVIEW.md) has the findings, the checks and the open points. Found a problem? Please contact the author and don't open a public issue.

## Deployment and monitoring

The live site runs on Railway (this backend, the ai-service, the file storage), Neon (PostgreSQL), Vercel (frontend) and a Cloudflare Worker for `api.neuronixai.site`. All steps, other hosting options and the way back to an earlier version are in **[DEPLOYMENT.md](DEPLOYMENT.md)**.

- **CI:** every pull request runs all tests (`.github/workflows/ci.yml`).
- **CD:** Railway deploys every merge into `main`. `deploy.yml` does the same for Google Cloud, once its variables are set.
- **After a deployment:** `scripts/smoke-test.sh` checks the real site.
- **Health:** `/actuator/health/liveness` and `/readiness` don't touch the database, so a serverless one can sleep. `/actuator/health` does.
- **Logs:** each request has an id in every log line, in the header `X-Correlation-Id`, and in the ai-service.
- **Metrics:** set `METRICS_TOKEN`, run `docker compose --profile monitoring up -d` and open Grafana at http://localhost:3000 (user `admin`, password `admin` or `GRAFANA_PASSWORD`).

## Limitations and roadmap

- Live notifications, "stop" and the limit of 3 answers work inside one server. Several servers would need Redis for them.
- Scanned PDFs without text are not supported.
- Emails need a mail provider. The live site has none yet, so "forgot password" can't deliver a code there.
- Next: search by words **and** meaning, regular tests of answer quality, an index for the list of conversations, alerts.

Load test results and their conditions: [load-test/README.md](load-test/README.md).

## Contributing

1. Create a branch from `main`: `feature/<name>` or `fix/<name>`.
2. Make small commits that say what changes, for example `Add retry for failed uploads`.
3. Run `./mvnw verify`.
4. Open a pull request: what, why, how you tested it, new settings and migrations. Akash reviews and merges. Nobody pushes to `main`.

**A change of the database:** add `src/main/resources/db/migration/V<next number>__what_it_does.sql`. Never change a file that is merged. The application applies it at the next start, and Hibernate checks that the entities fit.

**A new kind of background work:** add a `JobType` and a `JobConsumer`.

**A new agent:** most of the work is in the [ai-service](https://github.com/akumi07/NeuronixAi-pythonservice#contributing). Here, add the name to `AgentName` and to the contract.

Never commit `.env`, keys or tokens. More rules for this repository are in [CLAUDE.md](CLAUDE.md).

## Author

**Akash Mishra** · [GitHub](https://github.com/akumi07) · LinkedIn: _add your address here_

Thanks to everyone in the [list of contributors](https://github.com/akumi07/NeuronixAI/graphs/contributors).

**License:** none has been chosen yet, so all rights are reserved.
