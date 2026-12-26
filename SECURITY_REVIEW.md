# Security review

26 December 2026, before the first deployment. It covers the backend, the ai-service and the frontend as merged after Phase 5, plus the Phase 6 branches.

**Result:** no critical problem is open in the code. Three things need the repository owner: replace the old JWT secret, turn on Dependabot alerts, and protect `main`. The checks ran against local services with stand-ins for OpenAI, S3 and email. Nothing was tested on a real deployment, because there is none yet.

## Findings

| # | Severity | Finding | State |
| --- | --- | --- | --- |
| 1 | High | An old JWT secret is in the git history of this public repository (removed from the files on 25 December 2026). Whoever has it can sign in as any user of a server that still uses it. | **Owner:** use a new `JWT_SECRET` everywhere. Whether the old one is still used could not be checked from here. |
| 2 | Medium | Dependabot alerts are off in all three repositories, so nobody is told about a new vulnerability. Version updates are on. | **Owner:** Settings, Advanced Security, enable Dependabot alerts. |
| 3 | Medium | `main` is not protected in any repository. A push can skip review and tests. | **Owner:** Settings, Branches, require a pull request and the CI check. |
| 4 | Low here (rated high in general) | `jjwt-impl` 0.13.0 has CVE-2026-142242: unpacking an encrypted token can use up all memory. There is no fixed version yet. | **Not reachable:** we accept only signed tokens. `EndpointAccessTest` proves that encrypted and unsigned ones get 401. Update when a fix is released. |
| 5 | Low | The backend container ran as root. | **Fixed:** it runs as the user `app`. |
| 6 | Low | The AWS account number and the Neon host name are in the git history: an earlier version of the AWS deployment document showed them. The current version has placeholders; only role names and a security group id are left. None of these is a password. | Accepted: the document stays, for reading. The access keys and passwords protect the accounts, not these names. |
| 7 | Low | Monitoring would have needed `INTERNAL_TOKEN`, which also opens the search in users' documents. | **Fixed:** separate `METRICS_TOKEN`; without it the metrics are closed. |
| 8 | Low | Before `AUTH_EMAIL_VERIFICATION_ENABLED=true`: registering an unverified address again replaces its password. | Open. Decide before turning it on (see PR #25). |
| 9 | Low | Email addresses are case-sensitive, so `A@x.com` and `a@x.com` are two accounts. | Open, no access problem. |
| 10 | Info | GitHub Actions are pinned to versions such as `v7`, not to exact commits. | Accepted: official actions, read-only token, no secrets in CI. |

## What was checked

| Check | Result |
| --- | --- |
| Python packages, `pip-audit` | No known vulnerabilities |
| Java runtime packages, 245 looked up at osv.dev | One, finding 4 |
| Frontend packages, `npm audit` | 0 vulnerabilities |
| Git history, Gitleaks in all three repositories | "No leaks found", which was wrong for the backend. A second search by hand found finding 1 and 6. A database password in the history was for localhost only. |
| Secret scanning and push protection on GitHub | On in all three repositories |
| Every endpoint without a token | 401, except the public list in `EndpointAccessTest` |
| Every endpoint with an id, called by another user | 404, and nothing was changed |
| Guardrail tests of the ai-service | Pass |
| Security headers of the running backend | CSP, `nosniff`, `X-Frame-Options: DENY`, `no-referrer`, `no-store` are present |

`EndpointAccessTest` asks the application for its endpoints. A new endpoint without protection makes the build fail.

## OWASP Top 10 (2025)

| Risk | How it is handled |
| --- | --- |
| A01 Broken access control | Every query contains the current user. Other users' things answer 404. Tested for all endpoints with an id. The page reader refuses private addresses, checks each redirect and connects to the address it checked (SSRF). |
| A02 Security misconfiguration | Strict CORS list, security headers, API docs off by default, only health is public in Actuator. HTTPS and HSTS come from the host: Phase 7. |
| A03 Software supply chain | Lock files or fixed versions, Dependabot updates, audits above. Findings 2, 4 and 10. |
| A04 Cryptographic failures | BCrypt for passwords; one-time codes and refresh tokens are stored only as HMAC. Secrets come from the environment. Finding 1. |
| A05 Injection | SQL uses parameters. React escapes text, and Markdown answers cannot contain HTML. Request bodies are validated. |
| A06 Insecure design | Limits for sign-in, chat, uploads, all requests and AI tokens per day; 3 running answers per user. |
| A07 Authentication failures | 15-minute access tokens; refresh tokens change on every use, in an HttpOnly cookie. Codes last 10 minutes, work once and allow 5 attempts. Sign-out and a password change end sessions. |
| A08 Integrity failures | Uploads must start with `%PDF-`, within limits for size and pages. Files get random names. No objects are deserialized from users. |
| A09 Logging and alerting | One id per request across both services. Logs contain ids, not messages, codes, tokens or document text. There are metrics, but no alerts yet: Phase 7. |
| A10 Exceptional conditions | Clients get one error format without stack traces. Failed jobs are tried again and then reported to the user. |

## OWASP Top 10 for LLM applications (2025)

| Risk | How it is handled |
| --- | --- |
| LLM01 Prompt injection | Documents and web pages are marked as data. It cannot be prevented completely, so agents have few powers (LLM06). |
| LLM02 Sensitive information | Search returns only documents of the current user that are attached to the chat. Messages are sent to OpenAI; users should be told: Phase 7. |
| LLM03 Supply chain | Models by name from OpenAI. MCP servers only from our configuration. |
| LLM04 Poisoning | Nothing is trained. A bad document affects only its owner. |
| LLM05 Output handling | Answers are shown as Markdown without HTML. Generated code is never run. |
| LLM06 Excessive agency | Our own tools only read. MCP servers are off by default, and each of their tools must be allowed by name. |
| LLM07 System prompt leakage | Prompts contain no secrets; asking for them is refused and leaked parts are removed. |
| LLM08 Vectors | The search filters by user in the database query. |
| LLM09 Misinformation | Answers from documents show sources and say when nothing was found. |
| LLM10 Unbounded consumption | Tokens per user and day, length limits, time limits, at most 3 answers at a time. |

## To check at the deployment (Phase 7)

1. HTTPS, HSTS and the security headers of the frontend host.
2. `SPRING_PROFILES_ACTIVE` without `dev`, new values for `JWT_SECRET`, `INTERNAL_TOKEN` and `METRICS_TOKEN`.
3. The ai-service is reachable only for the backend, if the host allows it.
4. `FORWARD_HEADERS_STRATEGY` is right, so limits count real addresses.
5. A spending limit in the OpenAI account.
