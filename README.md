# NeuronixAI

> **An AI-powered multi-agent platform built with Spring Boot, RAG, and specialized AI agents.**

NeuronixAI is a full-stack AI application designed to provide specialized AI capabilities through a modular **multi-agent architecture**.

The platform is being built to support multiple domain-specific AI agents such as:

* 🧠 RAG / Knowledge Agent
* ✍️ Writer Agent
* 💻 Code Writing Agent
* 🔍 Code Reviewer Agent
* 📅 Event Planner Agent
* ▶️ YouTube Video Summary Agent

The long-term goal is to build a scalable AI platform where new specialized agents can be added without changing the core application architecture.

---

## Table of Contents

* [Project Vision](#project-vision)
* [Architecture](#architecture)
* [Technology Stack](#technology-stack)
* [Repository Structure](#repository-structure)
* [Prerequisites](#prerequisites)
* [Getting Started](#getting-started)
* [Database](#database)
* [Running the Backend](#running-the-backend)
* [API Health Check](#api-health-check)
* [Development Workflow](#development-workflow)
* [Git Branching Strategy](#git-branching-strategy)
* [Commit Convention](#commit-convention)
* [Pull Request Guidelines](#pull-request-guidelines)
* [Environment Configuration](#environment-configuration)
* [Database Migration](#database-migration)
* [Testing](#testing)
* [AI / Agent Architecture](#ai--agent-architecture)
* [RAG Architecture](#rag-architecture)
* [Future Agents](#future-agents)
* [Documentation](#documentation)
* [Contributing](#contributing)
* [Project Status](#project-status)

---

# Project Vision

NeuronixAI is being developed as a modular AI platform rather than a single-purpose chatbot.

The core idea is:

```text
                         User
                           │
                           ▼
                    NeuronixAI API
                           │
                           ▼
                  Agent Orchestrator
                           │
            ┌──────────────┼──────────────┐
            │              │              │
            ▼              ▼              ▼
        RAG Agent      Writer Agent    Code Agent
            │              │              │
            ▼              ▼              ▼
       Knowledge        Writing         Coding
                           │
            ┌──────────────┼──────────────┐
            │              │              │
            ▼              ▼              ▼
      Code Reviewer   Event Planner   YouTube Summary
            │              │              │
            └──────────────┼──────────────┘
                           ▼
                    LLM / AI Models
                           │
                           ▼
                        Response
```

Each agent should eventually be an expert in its own domain with its own:

* System prompt
* Instructions
* Tools
* Knowledge sources
* RAG configuration
* Input/output contract
* Evaluation strategy

This allows the platform to evolve without creating one large, unmaintainable AI service.

---

# Architecture

The project follows a modular backend architecture based on Spring Boot.

At a high level:

```text
Frontend
   │
   │ REST API
   ▼
Spring Boot Backend
   │
   ├── Security
   │
   ├── User Management
   │
   ├── Conversation Management
   │
   ├── Agent Orchestration
   │
   ├── RAG
   │
   ├── Agent Implementations
   │
   ├── LLM Integration
   │
   └── Persistence
          │
          ▼
      PostgreSQL
```

The architecture is designed so that AI functionality remains separated from core application concerns.

---

# Technology Stack

## Backend

| Technology      | Purpose                          |
| --------------- | -------------------------------- |
| Java 21         | Backend programming language     |
| Spring Boot     | Backend framework                |
| Spring Security | Authentication and authorization |
| Spring Data JPA | Database access                  |
| PostgreSQL      | Relational database              |
| Flyway          | Database migrations              |
| Maven           | Dependency management and build  |
| Docker          | Local infrastructure             |
| Spring AI       | AI/LLM integration               |

## AI

The AI layer is designed to support:

* Large Language Models
* RAG
* Embeddings
* Vector search
* Specialized agents
* Prompt engineering
* Tool calling

The exact model/provider configuration may evolve as the project develops.

---

# Repository Structure

The repository is organized approximately as follows:

```text
NeuronixAi/
│
├── backend-spring/
│   │
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/
│   │   │   │   └── com/
│   │   │   │       └── neuronix/
│   │   │   │
│   │   │   └── resources/
│   │   │       ├── application.properties
│   │   │       └── db/
│   │   │           └── migration/
│   │   │
│   │   └── test/
│   │
│   ├── pom.xml
│   ├── Dockerfile
│   └── docker-compose.yml
│
├── docs/
│   ├── architecture/
│   ├── api/
│   ├── database/
│   ├── agents/
│   └── development/
│
├── .gitignore
├── CONTRIBUTING.md
└── README.md
```

The exact structure may evolve as new modules are introduced.

---

# Prerequisites

Before running NeuronixAI locally, install:

### Required

* Git
* JDK 21
* IntelliJ IDEA
* Docker Desktop

### Recommended

* Postman
* GitHub account with repository access

Verify installations:

```bash
git --version
java -version
docker --version
docker compose version
```

---

# Getting Started

## 1. Clone the repository

Clone the repository:

```bash
git clone <YOUR_GITHUB_REPOSITORY_URL>
```

Move into the project:

```bash
cd NeuronixAi
```

---

## 2. Open the project

Open the project in IntelliJ IDEA.

IntelliJ should automatically detect the Maven project from:

```text
pom.xml
```

Allow Maven to download the required dependencies.

---

# Database

NeuronixAI currently uses PostgreSQL.

PostgreSQL is intended to run locally using Docker.

The current development configuration uses:

```text
Host: localhost
Port: 5433
Database: neuronix
Username: neuronix
```

Do not manually modify the database schema.

Database changes should be handled through Flyway migrations.

---

# Starting PostgreSQL

From the directory containing the Docker Compose configuration:

```bash
docker compose up -d
```

Verify the container:

```bash
docker ps
```

The PostgreSQL container should be running.

To stop the containers:

```bash
docker compose down
```

---

# Running the Backend

Copy `.env.example` to `.env`, fill it in, and load it as environment variables (in IntelliJ: Run configuration, Environment variables).

Set `SPRING_PROFILES_ACTIVE=dev` on your computer. It prints emails, including one-time codes, to the console and turns on the document and RAG test endpoints. Never use it in production.

### Windows

```powershell
.\mvnw.cmd spring-boot:run
```

### macOS / Linux

```bash
./mvnw spring-boot:run
```

Alternatively, run the main Spring Boot application directly from IntelliJ IDEA.

---

# API Health Check

Once the application has started, verify that the backend is running.

Endpoint:

```text
GET /actuator/health
```

Expected response:

```json
{
  "status": "UP"
}
```

If the response is `UP`, the local backend is running successfully.

For a hosting platform there are two more addresses: `/actuator/health/liveness` (restart the app if this fails) and `/actuator/health/readiness` (send no traffic while this fails). They don't ask the database, so a serverless database can sleep. `/actuator/health` does ask it; don't call that one regularly.

---

# Development Workflow

Developers should **not work directly on `main`**.

The standard workflow is:

```text
Issue
  │
  ▼
Feature Branch
  │
  ▼
Development
  │
  ▼
Local Testing
  │
  ▼
Push Branch
  │
  ▼
Pull Request
  │
  ▼
Code Review
  │
  ▼
CI / Tests
  │
  ▼
Merge
  │
  ▼
main
```

---

# Git Branching Strategy

`main` represents the stable branch.

Create a separate branch for every feature or fix.

### Feature

```bash
git checkout main
git pull origin main

git checkout -b feature/<feature-name>
```

Examples:

```text
feature/rag
feature/writer-agent
feature/code-agent
feature/event-planner-agent
feature/youtube-summary-agent
```

### Bug Fix

```text
fix/<issue-name>
```

Example:

```text
fix/authentication-error
```

### Documentation

```text
docs/<topic>
```

Example:

```text
docs/api-documentation
```

---

# Commit Convention

Use clear and meaningful commit messages.

Recommended prefixes:

```text
feat:
fix:
refactor:
test:
docs:
chore:
```

Examples:

```bash
git commit -m "feat: add document ingestion"
```

```bash
git commit -m "feat: implement writer agent"
```

```bash
git commit -m "fix: handle invalid authentication token"
```

```bash
git commit -m "test: add RAG retrieval tests"
```

```bash
git commit -m "docs: update API documentation"
```

---

# Pull Request Guidelines

When a feature is complete:

```bash
git add .
git commit -m "feat: implement <feature>"
git push -u origin feature/<feature-name>
```

Create a Pull Request on GitHub.

Every PR should clearly explain:

### What changed?

Describe the implementation.

### Why?

Explain the reason for the change.

### Testing

Mention:

* Unit tests
* Integration tests
* API testing
* Manual testing

### Example

```text
## What
Implemented document retrieval for the RAG pipeline.

## Changes
- Added document ingestion
- Added document chunking
- Added retrieval service
- Added relevant unit tests

## Testing
- Unit tests passed
- API tested using Postman
- Application starts successfully
```

---

# Environment Configuration

Never commit secrets to GitHub.

Examples of sensitive configuration:

```text
API keys
Database passwords
JWT secrets
LLM credentials
Cloud credentials
```

Use environment variables for sensitive values.

A sample configuration should be maintained using:

```text
.env.example
```

Developers should create their own local configuration.

Required: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (at least 32 random bytes) and `OPENAI_API_KEY`. Everything else in `.env.example` has a default.

Before going to production, set at least:

| Variable | Value |
| --- | --- |
| `APP_CORS_ALLOWED_ORIGINS` | The frontend address, such as `https://example.com` |
| `MAIL_HOST`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | Your SMTP provider |
| `FORWARD_HEADERS_STRATEGY` | `native` behind a trusted proxy, so rate limits see the real client address |
| `PROXY_SECRET` | Only behind `cloudflare/api-worker.js`. `/api` then answers nobody else |
| `AI_SERVICE_RETRY_DELAY` | `1s`. Longer when the ai-service may be asleep |

The actual `.env` file must remain local and should be included in `.gitignore`.

---

# Database Migration

NeuronixAI uses Flyway for database schema management.

Database changes must be implemented through migration files.

Example:

```text
db/migration/

V1__create_users.sql
V2__create_conversations.sql
V3__create_documents.sql
V4__create_document_chunks.sql
```

Never modify an already-applied migration in a shared development environment.

Instead, create a new migration.

Example:

```text
V5__add_agent_configuration.sql
```

Flyway automatically applies pending migrations when the application starts.

---

# Testing

```bash
./mvnw verify
```

Docker must be running: the tests start their own PostgreSQL. OpenAI, S3 and email are replaced by mocks, so tests cost nothing and need no secrets.

---

# Authentication

| Endpoint | Purpose |
| --- | --- |
| `POST /api/v1/auth/register`, `/login` | Return an access token (15 minutes) and set the refresh cookie (14 days) |
| `POST /api/v1/auth/refresh` | Exchanges the cookie for a new access token and a new cookie |
| `POST /api/v1/auth/logout` | Ends this session |
| `POST /api/v1/auth/change-password` | Needs the current password. Ends all sessions |
| `POST /api/v1/auth/forgot-password/request`, `/verify-otp`, `/reset` | Password reset with an emailed 6-digit code |
| `POST /api/v1/auth/verify-email-otp`, `/resend-otp` | Email verification, when `AUTH_EMAIL_VERIFICATION_ENABLED=true` |
| `DELETE /api/v1/users/me/data` | Needs the password. Deletes all chats, documents, knowledge bases and notifications; the account stays |

The refresh token is in an `HttpOnly` cookie that JavaScript cannot read. If a used refresh token appears again after 30 seconds, the whole session ends.

Every error has the same shape, and `error` is a stable code:

```json
{"timestamp": "...", "status": 404, "error": "DOCUMENT_NOT_FOUND", "message": "...", "path": "/api/v1/..."}
```

---

# Chat and agents

| Endpoint | Purpose |
| --- | --- |
| `POST /api/v1/chat` | Sends a message and returns the whole answer |
| `POST /api/v1/chat/stream` | The same as Server-Sent Events |
| `POST /api/v1/conversations/{id}/stop` | Stops the running answer. What was written stays |
| `GET /api/v1/conversations/{id}/attachments` | What the agents may read in this chat |
| `GET /api/v1/usage` | Tokens and messages of the last 24 hours, stored documents, and the limits |

```json
{"conversationId": 5, "message": "How many vacation days do I get?", "agent": "knowledge",
 "attachments": {"knowledgeBaseIds": [2], "documentIds": []}}
```

- Only `message` is required. Without `agent` (`general`, `knowledge`, `planning`, `coding`, `research`), NeuronixAI
  chooses one. `attachments` stay with the conversation until a message changes them.
- The stream sends `start`, then `route`, `stage`, `tool` and `token` while the agents work, and `done` or `error` at the
  end.
- If the browser leaves, the task goes on and the user gets a `TASK_DONE` notification.
- An answer with the status `INTERRUPTED` can be continued: send the message `continue`.

The agents run in the [ai-service](https://github.com/akumi07/NeuronixAi-pythonservice). To use them, start it, give both
services the same `INTERNAL_TOKEN` and set `AI_ORCHESTRATOR_ENABLED=true`. While it is `false`, chat uses a single model
without agents or documents. Both sides follow `docs/contracts/ai-service.yaml`.

---

# Background jobs

Slow work runs through a queue: the `jobs` table. A job is saved in the same transaction as the change that needs it, so a crash cannot lose it. After a restart, the server continues with unfinished jobs; one that was running is taken over within 2 minutes.

A failed job is tried 5 times, with growing pauses (about 40 minutes in total). Then it stays in the table as `DEAD` and the document shows `FAILED`; the user can start it again. To see dead jobs: `SELECT * FROM jobs WHERE status = 'DEAD';`

To add a kind of job, add a `JobType` and a `JobConsumer`. Jobs can run twice, so running one again must do no harm.

---

# Notifications

| Endpoint | Purpose |
| --- | --- |
| `GET /api/v1/notifications?page=0&size=20` | Newest first. Kept for 90 days |
| `GET /api/v1/notifications/unread-count` | `{"unread": 3}` |
| `POST /api/v1/notifications/read?upToId=42` | Marks this one and all older ones as read |
| `GET`, `PUT /api/v1/notifications/preferences` | `{"DOCUMENT_READY": true, "DOCUMENT_FAILED": true, "TASK_DONE": true}` |
| `GET /api/v1/notifications/stream` | Server-Sent Events with the usual `Authorization` header |

The stream ends after 10 minutes; connect again with a fresh token. Each connection starts with a `connected` event: read the list then, so nothing is missed. A stream only shows events of the server it is connected to. With several servers, other notifications appear at the next reconnect.

---

# Rate limits and Redis

Limits per minute: 30 sign-in requests per IP address; per user 20 chat messages, 120 uploads and 300 requests in total. Beyond that the API answers 429 with a `Retry-After` header. The values are in `.env.example`.

Counters and signed-out tokens are kept in Redis when `REDIS_URL` is set. Without it they stay in memory, which is fine for one server but is lost on a restart. If Redis fails, the app keeps working with its own memory. For local use, `docker compose up -d` starts Redis at `redis://localhost:6380`.

---

# Logs

Every request has an id. It is in each log line of that request and in the `X-Correlation-Id` response header, and the ai-service uses the same id. To trace a problem, search both logs for it. Set `LOG_FORMAT=ecs` in production for JSON logs.

---

# Run everything in Docker

This starts the frontend, the backend, the ai-service, the database and Redis. You need the three repositories next to each other: `backend`, `ai-service` and `frontend/NeuronixAi-frontend`. For other folders, set `AI_SERVICE_DIR` and `FRONTEND_DIR`.

1. Fill in the `.env` here (`JWT_SECRET`, `INTERNAL_TOKEN`, `OPENAI_API_KEY`; for uploads also `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY`) and in the ai-service (`OPENAI_API_KEY`). The database settings are not used.
2. Stop a backend that runs in your IDE, because it uses the same port.
3. `docker compose --profile app up -d --build`. The first time downloads a lot and can take 20 minutes.
4. Open http://localhost:5173.

To see the logs: `docker compose logs -f backend ai-service`. To stop: `docker compose --profile app down`. The data stays.

---

# Deployment

[DEPLOYMENT.md](DEPLOYMENT.md) describes the hosting options with their costs, all steps, and how to go back to an earlier version. `.github/workflows/deploy.yml` puts every merge into `main` online once the repository variables for Google Cloud are set; until then it does nothing. `scripts/smoke-test.sh` checks a deployed app.

---

# Monitoring

`GET /actuator/prometheus` shows numbers for Prometheus: answers, processed PDFs, background jobs, requests, memory and database connections. It needs `METRICS_TOKEN` as a bearer token, and rejects every request while that is blank. The ai-service offers its own numbers at `/metrics` (chosen agents, tokens, estimated cost).

To see both in a dashboard on your computer:

1. Create a token with `openssl rand -hex 32` and set it as `METRICS_TOKEN` in the `.env` of the backend and of the ai-service. Start both.
2. Run `docker compose --profile monitoring up -d` here. Compose reads the token from `.env`.
3. Open http://localhost:3000 and sign in as `admin` with the password `admin`, or the one in `GRAFANA_PASSWORD`.

The dashboard is `docker/monitoring/dashboard.json`. It can be imported into any Grafana, also the free cloud version.

---

# Documents

| Endpoint | Purpose |
| --- | --- |
| `POST /api/v1/documents` | Uploads one PDF (`file`, up to 10 MB) and starts processing |
| `POST /api/v1/documents/batch` | Uploads up to 10 PDFs (`files`, 50 MB together). Returns one result per file |
| `GET /api/v1/documents?page=0&size=100` | Newest first. The `X-Has-More` header says whether another page exists |
| `GET /api/v1/documents/{id}` | One document with its status |
| `POST /api/v1/documents/{id}/process` | Tries again after a failure |
| `DELETE /api/v1/documents/{id}` | Deletes the file, its text and its embeddings |

The status goes from `QUEUED` to `PROCESSING` to `READY` or `FAILED` (then `failureReason` explains why). `UPLOADED` marks documents from before processing was automatic; start them with `/process`. Uploading the same file twice returns the existing document. Limits: `DOCUMENTS_MAX_PER_USER` and `DOCUMENTS_MAX_PAGES`.

Both upload endpoints accept an optional `knowledgeBaseId`.

## Knowledge bases

A knowledge base is a named group of documents. A document can be in several of them and is stored once.

| Endpoint | Purpose |
| --- | --- |
| `GET`, `POST /api/v1/knowledge-bases` | List (with document counts) or create: `{"name": "...", "description": "..."}` |
| `GET`, `PUT`, `DELETE /api/v1/knowledge-bases/{id}` | Read, change or delete. Deleting keeps the documents |
| `GET /api/v1/knowledge-bases/{id}/documents` | Its documents |
| `PUT`, `DELETE /api/v1/knowledge-bases/{id}/documents/{documentId}` | Add or remove one document |

## Internal search API

`POST /internal/v1/rag/retrieve` returns the passages that match a question, with document and page. Only the ai-service may call it, with the header `X-Internal-Token`. Both services need the same `INTERNAL_TOKEN` (at least 32 characters); without one, Java rejects every call. The contract is in `docs/contracts/ai-service.yaml`. Do not make `/internal/**` reachable from the internet.

Searching needs pgvector 0.8 or later.

## File storage

The AWS user needs `s3:PutObject`, `s3:GetObject` and `s3:DeleteObject` on the bucket.

---

# AI / Agent Architecture

NeuronixAI is designed around specialized AI agents.

The core abstraction should allow agents to share a common contract while maintaining domain-specific behavior.

Conceptually:

```text
Agent
  │
  ├── WriterAgent
  ├── CodeAgent
  ├── CodeReviewerAgent
  ├── EventPlannerAgent
  ├── YouTubeSummaryAgent
  └── RagAgent
```

Each agent should define:

```text
Purpose
Input
Output
System Prompt
Tools
Knowledge Sources
Model Configuration
Evaluation
```

A future agent should be added without requiring major changes to existing agents.

---

# RAG Architecture

The RAG pipeline will allow NeuronixAI to retrieve relevant information before generating an answer.

Conceptually:

```text
Document
   │
   ▼
Text Extraction
   │
   ▼
Chunking
   │
   ▼
Embedding Generation
   │
   ▼
Vector Storage
   │
   ▼
User Query
   │
   ▼
Query Embedding
   │
   ▼
Similarity Search
   │
   ▼
Relevant Chunks
   │
   ▼
Context
   │
   ▼
LLM
   │
   ▼
Response
```

The RAG implementation will be expanded as the project progresses.

---

# Future Agents

NeuronixAI is planned to support specialized agents including:

## RAG / Knowledge Agent

Responsible for:

* Document understanding
* Knowledge retrieval
* Context generation
* Grounded responses

## Writer Agent

Responsible for:

* Articles
* Blogs
* Emails
* Social media content
* Creative writing
* Professional writing

## Code Writing Agent

Responsible for:

* Code generation
* Code explanation
* Refactoring
* Implementation assistance

## Code Reviewer Agent

Responsible for:

* Code quality analysis
* Bug detection
* Security concerns
* Performance issues
* Best-practice recommendations

## Event Planner Agent

Responsible for:

* Event planning
* Schedules
* Task planning
* Itineraries
* Event recommendations

## YouTube Summary Agent

Responsible for:

```text
YouTube URL
    ↓
Video information/transcript
    ↓
Content processing
    ↓
AI analysis
    ↓
Summary
    ↓
Key points / insights
```

Additional agents can be introduced later.

---

# Documentation

Detailed technical documentation should be maintained under:

```text
docs/
```

Recommended documentation areas:

```text
docs/
├── architecture/
│   ├── system-architecture.md
│   ├── agent-architecture.md
│   └── data-flow.md
│
├── api/
│   ├── authentication.md
│   ├── users.md
│   ├── conversations.md
│   └── agents.md
│
├── database/
│   ├── schema.md
│   └── migrations.md
│
├── agents/
│   ├── rag-agent.md
│   ├── writer-agent.md
│   ├── code-agent.md
│   ├── code-reviewer-agent.md
│   ├── event-planner-agent.md
│   └── youtube-summary-agent.md
│
└── development/
    ├── local-setup.md
    ├── coding-guidelines.md
    └── troubleshooting.md
```

The documentation should be updated whenever a significant architectural or API change is introduced.

---

# Contributing

Before contributing:

1. Pull the latest `main`.
2. Create a feature/fix branch.
3. Implement the change.
4. Write or update tests.
5. Verify the application locally.
6. Commit using the project's commit convention.
7. Push the branch.
8. Create a Pull Request.
9. Address review comments.
10. Merge only after approval.

Do not push directly to `main` unless explicitly authorized.

---

# Project Status

NeuronixAI is currently under active development.

### Current foundation

* Spring Boot backend
* Java 21
* PostgreSQL
* Docker
* Flyway
* Spring Security
* Initial user management
* REST API foundation
* AI architecture planning

### Upcoming development

```text
Core Backend
     ↓
Agent Architecture
     ↓
LLM Integration
     ↓
RAG Pipeline
     ↓
Specialized Agents
     ├── Writer
     ├── Code
     ├── Code Reviewer
     ├── Event Planner
     └── YouTube Summary
     ↓
Agent Orchestration
     ↓
Production-ready AI Platform
```

---

# Maintainers

NeuronixAI is developed collaboratively through GitHub.

All contributors are expected to follow the project's:

* Architecture
* API contracts
* Git workflow
* Coding standards
* Testing standards
* Documentation standards

---

## Quick Start

For an experienced developer, the basic setup is:

```bash
git clone <YOUR_GITHUB_REPOSITORY_URL>

cd NeuronixAi

cd backend-spring

docker compose up -d

.\mvnw.cmd spring-boot:run
```

Then verify:

```text
GET /actuator/health
```

Expected:

```json
{
  "status": "UP"
}
```

If this works, the NeuronixAI backend is successfully running locally.
