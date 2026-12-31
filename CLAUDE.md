# NeuronixAI backend

Spring Boot REST API for NeuronixAI: accounts, chats, documents with vector search, background jobs, notifications and limits. The agents run in a separate Python service. `README.md` explains the architecture, the settings and how to run everything.

Other repositories: github.com/akumi07/NeuronixAi-pythonservice (ai-service) and github.com/akumi07/NeuronixAi-frontend.

## Stack
- Java 21, Spring Boot 4, Maven (use the wrapper)
- PostgreSQL with pgvector 0.8 or later, Flyway, Spring Data JPA (`ddl-auto=validate`) and plain SQL
- Spring AI with OpenAI (embeddings: text-embedding-3-small, 1536 dimensions; chat only while the ai-service is turned off)
- S3-compatible storage, PDFBox, jjwt (HS256), optional Redis

## Build and test
```
.\mvnw.cmd verify                # Windows: build + tests
./mvnw verify                    # macOS / Linux
.\mvnw.cmd spring-boot:run       # run locally (port 8080), needs the settings from .env.example
```
Docker must be running: the tests start their own PostgreSQL. They need no keys or settings.

## Package structure (`com.neuronix`)
- `auth`, `session`, `otp`, `security`: sign-in, refresh tokens, one-time codes, JWT
- `chat`, `agent`: conversations, live answers, the call to the ai-service
- `document`, `rag`, `knowledgebase`: uploads, processing, search, groups of documents
- `job`, `notification`: background queue, saved and live notifications
- `ratelimit`, `store`, `usage`: limits
- `internal`: search API for the ai-service
- `config`, `exception`: settings, filter chains, one error format

## NeuronixAI rules
- One ticket, one branch, one PR: feature/S1-02-short-name.
- Never commit .env, .venv, target/, .DS_Store, keys or tokens.
- Never force-push, rewrite history, or delete shared branches. Never push or merge without asking.
- Flyway: never edit a merged migration; ask for the next V number before creating one. V15 is the latest.
- Public API contracts don't change without lead approval.
- `docs/contracts/ai-service.yaml`, the Java records and `app/contracts.py` in the ai-service change together.
- Python deps only via uv add; commit pyproject.toml and uv.lock together.
- Python never rebuilds RAG; document questions go to the Java RAG API.
- A ticket is done only with evidence: build output, test counts, and anything not run stated.
- Open security points are in `SECURITY_REVIEW.md`.
