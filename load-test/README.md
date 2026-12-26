# Load test

Uses [k6](https://k6.io) in Docker. It creates accounts and sends chat messages and PDFs, so **run it only against a local server with a stand-in for OpenAI**, otherwise it costs money. `npm run e2e` in the frontend starts such a stack; `e2e/stack.mjs` keeps it running.

```bash
docker run --rm -v "$PWD/load-test:/t:ro" -e BASE_URL=http://host.docker.internal:8080 -e USERS=10 grafana/k6 run /t/chat.js
docker run --rm -v "$PWD/load-test:/t:ro" -e BASE_URL=http://host.docker.internal:8080 -e USERS=5 grafana/k6 run /t/upload.js
```

In Git Bash on Windows, put `MSYS_NO_PATHCONV=1` in front. Set `AUTH_RATE_LIMIT_PER_MINUTE` higher than `USERS`.

## Results, 26 December 2026

Everything ran on one laptop (8 cores, 8 GB, also used by k6 and the databases). OpenAI and S3 were stand-ins that answer almost at once, except for a slower answer to the coding question. So this measures **our own overhead**. Real answers take longer because of the model.

| Test | Failed | Middle value | 95 % faster than |
| --- | --- | --- | --- |
| Chat, 10 users for 40 s: 168 answers | 0 | 0.5 s | 3.9 s |
| Chat, 40 users for 30 s: 320 answers | 0 | 2.4 s | 5.5 s |
| Upload, 5 users, 20 PDFs of 20 pages: accepted and searchable | 0 | 1.2 s | 4.0 s |

- **Limit:** the ai-service. It is one Python process and needs about 30 to 45 ms of computing time per answer, spread over the framework and saving progress to Postgres. With 40 users it kept about 80 % of one core busy. More processes would help; for a few dozen users it is not needed.
- **Not the limit:** the backend used less than half of the computer's processors and at most 5 of 10 database connections; no request waited for one.
- **Fixed:** the ai-service created a new HTTP client for every moderation check. Without that, the middle value went from 0.7 to 0.5 s with 10 users and from 2.7 to 2.4 s with 40.
- **Not tested:** the free hosting (much less processor and memory), the real OpenAI and S3, and long runs.
