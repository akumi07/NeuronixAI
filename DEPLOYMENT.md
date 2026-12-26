# Deployment guide

How to put NeuronixAI online: backend, ai-service and frontend. Written in December 2026. Prices come from the providers' websites; check them before you rely on them.

**None of these steps has been run on a real cloud account yet.** The containers were tried on a computer with the limits and the secret files of option B, with stand-ins for OpenAI and S3, and passed the smoke test. If a step fails, keep the error message and ask.

## Choose a hosting

| | A. AWS (ECS Fargate) | B. Google Cloud Run | C. Railway | D. One AWS server |
| --- | --- | --- | --- | --- |
| Cost per month | About $70 | About $0 for a demo | $5, plus use above that. Probably $10 to $20 | $17 to $20 when always on, about half if it is off at night. AWS credits pay for it |
| When nobody visits | Runs and costs money | Sleeps, costs nothing | Runs | Runs, unless you stop it |
| First visit after a break | Fast | Slow: 10 to 25 seconds, and the site says so | Fast | Fast |
| ai-service is private | Yes | Yes | Yes, over its private network | Yes, and no port is open at all |
| Work | High | Medium, once | Low | Medium, once |
| Good for | Showing AWS knowledge, steady traffic | Friends and interviewers | No waiting, little work | Using AWS credits, no Google billing account |

In all of them, the frontend is on Vercel (free, for personal projects) and the database on Neon (free, sleeps when unused). Render's free plan is not suitable: 512 MB and a tenth of a processor are too little for Java, and the ai-service could not be private.

**How the costs come about**

- **Cloud Run:** every month 240,000 processor-seconds are free for the backend, which are about 66 hours awake. It sleeps at most 15 minutes after the last request. An open, visible NeuronixAI tab keeps it awake. After that an hour costs about $0.07. Both services are limited to one instance, so even without a break the backend could not cost more than about $50 a month. Data sent to browsers and images above 0.5 GB cost cents.
- **AWS:** two containers with half a processor and 1 GB are $36, the load balancer $17, four public addresses $15, secrets $1. These are the prices of US East; Stockholm can differ.
- **One AWS server:** a `t4g.small` is $12 to $15, its public address $4, the disk about $2. While it is stopped, only the disk costs money.
- **Always extra:** OpenAI. Set a monthly limit in the OpenAI account. S3 costs cents.

## Before you start

1. **Accounts:** GitHub, Neon, AWS (for S3), OpenAI, Vercel, Cloudflare (it already manages the DNS of `neuronixai.site`), and Google Cloud for option B. Google asks for a card.
2. **S3 bucket:** private, "Block all public access" on. Create an IAM user only for this app with this policy, and an access key for it:
   `{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Action":["s3:GetObject","s3:PutObject","s3:DeleteObject"],"Resource":"arn:aws:s3:::YOUR_BUCKET/*"}]}`
3. **Neon:** create a database (or a new branch) for production, near the hosting. Copy the address **without** `-pooler`; both services use it. Make a snapshot or branch before the first start, because the backend creates its tables then.
4. **Random values:** run `openssl rand -hex 32` once for each of `JWT_SECRET`, `INTERNAL_TOKEN` and, if you want metrics, `METRICS_TOKEN`. Never use the old JWT secret from the git history.
5. **Optional:** Tavily for web search, Upstash for Redis, Resend for email (see below).

## Production settings

These differ from your computer. Everything else has a good default; see `.env.example` in each repository.

| Backend | Value |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://HOST/neondb?sslmode=require` |
| `DB_USERNAME`, `DB_PASSWORD` | From Neon |
| `JWT_SECRET`, `INTERNAL_TOKEN` | The new random values |
| `OPENAI_API_KEY` | From OpenAI |
| `APP_CORS_ALLOWED_ORIGINS` | `https://neuronixai.site` |
| `AWS_REGION`, `S3_BUCKET` | Your bucket |
| `AI_ORCHESTRATOR_ENABLED` | `true` |
| `AI_SERVICE_BASE_URL` | Address of the ai-service |
| `FORWARD_HEADERS_STRATEGY` | `native` |
| `LOG_FORMAT` | `ecs` |
| `REDIS_URL` | Upstash, or leave it out. Without it, limits start again after every restart |

| ai-service | Value |
| --- | --- |
| `INTERNAL_TOKEN` | The same as in the backend |
| `OPENAI_API_KEY`, `TAVILY_API_KEY` | Your keys |
| `JAVA_BASE_URL` | Address of the backend |
| `CHECKPOINT_DB_URL` | `postgresql://USER:PASSWORD@HOST/neondb?sslmode=require`, without `-pooler` |

Do **not** set `SPRING_PROFILES_ACTIVE=dev`, `API_DOCS_ENABLED=true` or `FAKE_AI=true` in production.

## Option B: Google Cloud Run

Do everything in [Cloud Shell](https://shell.cloud.google.com), a terminal in the browser. Nothing has to be installed. The region `europe-north1` (Finland) is close to an S3 bucket in Stockholm, and allows your own domain. If your Neon database is elsewhere, choose the region nearest to it that has domain mapping: `asia-east1`, `asia-northeast1`, `asia-southeast1`, `europe-north1`, `europe-west1`, `europe-west4`, `us-central1`, `us-east1`, `us-east4` or `us-west1`.

### 1. Project and warning about costs

Create a project at [console.cloud.google.com](https://console.cloud.google.com), link a billing account, and under **Billing, Budgets & alerts** create a budget of $1 with email alerts. It warns; it does not stop anything.

```bash
export PROJECT=your-project-id REGION=europe-north1
gcloud config set project $PROJECT
export NUMBER=$(gcloud projects describe $PROJECT --format='value(projectNumber)')
export IMAGES=$REGION-docker.pkg.dev/$PROJECT/neuronix
gcloud services enable run.googleapis.com artifactregistry.googleapis.com secretmanager.googleapis.com iamcredentials.googleapis.com
gcloud artifacts repositories create neuronix --repository-format=docker --location=$REGION
gcloud iam service-accounts create neuronix-backend
gcloud iam service-accounts create neuronix-ai
```

After a break, run the `export` lines again.

### 2. Secrets

Three small files, one secret each. More than six active secret versions cost a few cents.

```bash
mkdir -p ~/secrets && cd ~/secrets && nano backend.properties
```

`backend.properties`, without quotes. If a value contains `\`, write `\\`:

```
DB_URL=jdbc:postgresql://HOST/neondb?sslmode=require
DB_USERNAME=
DB_PASSWORD=
JWT_SECRET=
INTERNAL_TOKEN=
OPENAI_API_KEY=
```

`ai.env`, with single quotes around values that contain `$` or `#`:

```
INTERNAL_TOKEN=
OPENAI_API_KEY=
TAVILY_API_KEY=
CHECKPOINT_DB_URL=
```

`aws-credentials`, the key of the S3 user:

```
[default]
aws_access_key_id=
aws_secret_access_key=
```

Save them, allow only the right service to read each one, and delete the files:

```bash
gcloud secrets create backend-properties --data-file=backend.properties
gcloud secrets create aws-credentials --data-file=aws-credentials
gcloud secrets create ai-env --data-file=ai.env
for s in backend-properties aws-credentials; do gcloud secrets add-iam-policy-binding $s \
  --member=serviceAccount:neuronix-backend@$PROJECT.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor; done
gcloud secrets add-iam-policy-binding ai-env \
  --member=serviceAccount:neuronix-ai@$PROJECT.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
cd ~ && rm -r ~/secrets
```

### 3. Build the containers

```bash
gcloud auth configure-docker $REGION-docker.pkg.dev --quiet
git clone https://github.com/akumi07/NeuronixAI.git backend
git clone https://github.com/akumi07/NeuronixAi-pythonservice.git ai-service
docker build -t $IMAGES/neuronix-backend:first backend && docker push $IMAGES/neuronix-backend:first
docker build -t $IMAGES/neuronix-ai:first ai-service && docker push $IMAGES/neuronix-ai:first
```

### 4. Start the ai-service, private

```bash
gcloud run deploy neuronix-ai --image $IMAGES/neuronix-ai:first --region $REGION \
  --service-account neuronix-ai@$PROJECT.iam.gserviceaccount.com --no-allow-unauthenticated \
  --cpu 1 --memory 1Gi --min-instances 0 --max-instances 1 --concurrency 40 --timeout 300 --cpu-boost \
  --set-secrets /secrets/ai.env=ai-env:latest \
  --set-env-vars ENV_FILE=/secrets/ai.env,JAVA_BASE_URL=https://neuronix-backend-$NUMBER.$REGION.run.app
gcloud run services add-iam-policy-binding neuronix-ai --region $REGION \
  --member=serviceAccount:neuronix-backend@$PROJECT.iam.gserviceaccount.com --role=roles/run.invoker
export AI_URL=$(gcloud run services describe neuronix-ai --region $REGION --format='value(status.url)')
```

### 5. Start the backend

```bash
gcloud run deploy neuronix-backend --image $IMAGES/neuronix-backend:first --region $REGION \
  --service-account neuronix-backend@$PROJECT.iam.gserviceaccount.com --allow-unauthenticated \
  --cpu 1 --memory 1Gi --min-instances 0 --max-instances 1 --concurrency 200 --timeout 3600 \
  --cpu-boost --no-cpu-throttling \
  --set-secrets /secrets/app/backend.properties=backend-properties:latest,/secrets/aws/credentials=aws-credentials:latest \
  --set-env-vars "SPRING_CONFIG_IMPORT=file:/secrets/app/backend.properties,AWS_SHARED_CREDENTIALS_FILE=/secrets/aws/credentials,AWS_REGION=eu-north-1,S3_BUCKET=YOUR_BUCKET,APP_CORS_ALLOWED_ORIGINS=https://neuronixai.site,AI_ORCHESTRATOR_ENABLED=true,AI_SERVICE_BASE_URL=$AI_URL,AI_SERVICE_GOOGLE_METADATA=http://metadata.google.internal,FORWARD_HEADERS_STRATEGY=native,LOG_FORMAT=ecs"
curl https://neuronix-backend-$NUMBER.$REGION.run.app/actuator/health
```

The last line must show `"status":"UP"`.

- 1 GB is enough: the backend used about 450 MB, the ai-service 140 MB.
- `--no-cpu-throttling` lets the backend finish PDFs and send emails after it has answered the browser.
- `--max-instances 1` keeps the costs low, and live answers and notifications need a single server.

### 6. Domain

```bash
gcloud domains verify neuronixai.site   # opens Search Console; follow it, the DNS record goes into Cloudflare
gcloud beta run domain-mappings create --service neuronix-backend --domain api.neuronixai.site --region $REGION
gcloud beta run domain-mappings describe --domain api.neuronixai.site --region $REGION
```

Enter the record that it shows in Cloudflare, then wait for the certificate (15 minutes, at most a day). Google calls domain mapping a preview and does not recommend it for important production sites; for a demo it is fine.

Then go to [Frontend](#frontend).

### 7. Automatic deployment

After this, every merge into `main` runs the tests and puts the new version online. GitHub signs in without a stored key.

```bash
gcloud iam service-accounts create github-deploy
export DEPLOY=github-deploy@$PROJECT.iam.gserviceaccount.com
for r in run.developer artifactregistry.writer; do gcloud projects add-iam-policy-binding $PROJECT \
  --member=serviceAccount:$DEPLOY --role=roles/$r --condition=None; done
for a in neuronix-backend neuronix-ai; do gcloud iam service-accounts add-iam-policy-binding \
  $a@$PROJECT.iam.gserviceaccount.com --member=serviceAccount:$DEPLOY --role=roles/iam.serviceAccountUser; done
gcloud iam workload-identity-pools create github --location=global
gcloud iam workload-identity-pools providers create-oidc github --location=global --workload-identity-pool=github \
  --issuer-uri=https://token.actions.githubusercontent.com \
  --attribute-mapping=google.subject=assertion.sub,attribute.repository=assertion.repository \
  --attribute-condition="assertion.repository_owner=='akumi07' && assertion.ref=='refs/heads/main'"
for r in NeuronixAI NeuronixAi-pythonservice; do gcloud iam service-accounts add-iam-policy-binding $DEPLOY \
  --role=roles/iam.workloadIdentityUser \
  --member=principalSet://iam.googleapis.com/projects/$NUMBER/locations/global/workloadIdentityPools/github/attribute.repository/akumi07/$r; done
```

In **both** GitHub repositories, under Settings, Secrets and variables, Actions, **Variables**, add:

| Variable | Value |
| --- | --- |
| `GCP_PROJECT_ID` | Your project id. While it is missing, nothing is deployed |
| `GCP_REGION` | `europe-north1` |
| `GCP_DEPLOY_SERVICE_ACCOUNT` | `github-deploy@PROJECT.iam.gserviceaccount.com` |
| `GCP_WORKLOAD_IDENTITY_PROVIDER` | `projects/NUMBER/locations/global/workloadIdentityPools/github/providers/github` |

Protect `main` first: whoever can push there can deploy. Keep the images below the free 0.5 GB: in Artifact Registry, set a cleanup policy that keeps the two newest versions.

### Change a secret

```bash
gcloud secrets versions add backend-properties --data-file=backend.properties
gcloud run services update neuronix-backend --region $REGION --update-labels changed=$(date +%s)
gcloud secrets versions list backend-properties      # then destroy the old one:
gcloud secrets versions destroy OLD_NUMBER --secret=backend-properties
```

### Rollback

```bash
gcloud run revisions list --service neuronix-backend --region $REGION
gcloud run services update-traffic neuronix-backend --region $REGION --to-revisions OLD_REVISION=100
```

This takes seconds. Afterwards new deployments get no visitors until you run `gcloud run services update-traffic neuronix-backend --region $REGION --to-latest`. For the ai-service, use its name.

**The database does not go back.** Flyway only moves forward. So far, all migrations only add things, and the previous version works with the newer database. If data was damaged, restore the Neon branch to a time before the problem (the free plan keeps only a short history).

### Logs and alerts

- Logs: `gcloud run services logs read neuronix-backend --region $REGION --limit 100`, or Cloud Run in the console. To follow one request, search both services for its `X-Correlation-Id`.
- Alert: in Logs Explorer, search `resource.type="cloud_run_revision" severity>=ERROR`, then **Create alert** with your email.
- Don't add an uptime check that calls the site every few minutes: it keeps everything awake and uses up the free hours.
- Prometheus and Grafana need services that are always on. Use them on your computer, or with options A and C.

## Option A: AWS

ECS Fargate with a load balancer. App Runner is closed to new customers. You know most of it from your first deployment; new are the ai-service, HTTPS and the private network. Region `eu-north-1`, in the console:

1. **ECR:** repositories `neuronix-backend` and `neuronix-ai`. Build and push both images (the console shows the commands under "View push commands").
2. **Secrets Manager:** one secret `neuronix/production` with the secret values from the tables above. The task **execution** role may read only this secret. Refer to single values with `arn...:secret:neuronix/production-XXXX:JWT_SECRET::`.
3. **Roles:** give the backend's **task** role the S3 policy from "Before you start". Then it needs no access key.
4. **Security groups:** `alb` allows 443 and 80 from everywhere. `backend` allows 8080 only from `alb` and `ai`. `ai` allows 8001 only from `backend`. Remove the old rule that opens 8080 to `0.0.0.0/0`.
5. **Cluster** with a Service Connect namespace `neuronix`.
6. **Task definitions**, Fargate, 0.5 vCPU, 1 GB each, logs to CloudWatch:
   - `neuronix-ai`, port 8001, `JAVA_BASE_URL=http://backend:8080`
   - `neuronix-backend`, port 8080, settings from the table, `AI_SERVICE_BASE_URL=http://ai:8001`
7. **Certificate (ACM)** for `api.neuronixai.site`. Enter its CNAME in Cloudflare.
8. **Load balancer:** HTTPS on 443 to a target group for port 8080 (type IP), health check `/actuator/health/liveness`; 80 redirects to 443. Set **idle timeout to 300 seconds**, or long answers are cut off.
9. **Services**, one task each, with a public address (this avoids a NAT gateway for about $35), Service Connect names `backend` and `ai`, and the deployment circuit breaker with rollback on. Only the backend is attached to the load balancer.
10. **DNS** in Cloudflare: CNAME `api` to the load balancer, "DNS only".

**Update:** push a new image, make a new task definition revision, update the service. **Rollback:** update the service to the previous revision. **Alerts:** a CloudWatch alarm for `HTTPCode_Target_5XX_Count`. **Stop the costs:** set both services to 0 tasks; the load balancer costs money until you delete it.

## Option D: one AWS server

One small server runs the backend and the ai-service in Docker. Cloudflare's tunnel connects them to `api.neuronixai.site`: the server calls Cloudflare, so no port is open, the address of the server may change, and HTTPS is included.

**Credits:** on the AWS free plan, the account closes when the credits or the six months are used up. AWS keeps the data for 90 days. If you change to the paid plan before that, the rest of the credits stays valid, but afterwards the card is charged. This also concerns the S3 bucket.

### 1. Stop what costs money now

In the AWS console, look in **every region you used** (Stockholm, `eu-north-1`): ECS services (set them to 0 tasks or delete them), load balancers, NAT gateways, Elastic IPs, RDS. **Billing, Bills** shows what used the credits. Do not delete the S3 bucket.

### 2. Tunnel in Cloudflare

1. [Zero Trust dashboard](https://one.dash.cloudflare.com), Networks, Tunnels (or Connectors), create a tunnel of the type **Cloudflared**, name `neuronix`.
2. It shows a command for Docker. Copy only the long text after `--token`. It is a secret.
3. Add a public hostname (also called published application): subdomain `api`, domain `neuronixai.site`, path empty, service type `HTTP`, URL `backend:8080`. Cloudflare creates the DNS record itself. If there is an old record `api`, delete it first.

### 3. Create the server

1. IAM, Roles, Create role: AWS service, EC2, policy `AmazonSSMManagedInstanceCore`, name `neuronix-server`. It lets you open a terminal in the browser.
2. Region `us-east-2` (Ohio), next to the Neon database. EC2, **Launch instance**:
   - Name `neuronix`, **Ubuntu Server 24.04 LTS**, architecture **64-bit (Arm)**
   - Type **t4g.small** (2 GB). Smaller ones have too little memory
   - Key pair: **Proceed without a key pair**
   - Network: create a security group and remove the tick at **Allow SSH traffic**. No rule is needed
   - Storage: **20 GB gp3**
   - Advanced details: IAM instance profile `neuronix-server`. Leave Credit specification on **Unlimited**: a build uses more processor time than is included, which costs a few cents. With "Standard" it would be very slow
3. After about three minutes: select it, **Connect**, **Session Manager**, **Connect**. A terminal opens.

### 4. Install

```bash
curl -fsSL https://raw.githubusercontent.com/akumi07/NeuronixAI/main/scripts/server-setup.sh | sudo bash
sudo nano /opt/neuronix/backend/.env
```

Fill in your values, then `Ctrl+O`, `Enter`, `Ctrl+X`. The passwords between the services are already there. Then start it:

```bash
sudo /opt/neuronix/backend/scripts/deploy.sh
```

The first time takes 10 to 20 minutes and ends with "NeuronixAI is running." Open `https://api.neuronixai.site/actuator/health`; it must show `"status":"UP"`. If the terminal closes meanwhile, connect again and repeat the last command.

Then go to [Frontend](#frontend). Do not create a record for `api`; the tunnel has done it.

### 5. Every day

| | |
| --- | --- |
| Update after a merge | `sudo /opt/neuronix/backend/scripts/deploy.sh` |
| Back to the version before | `sudo /opt/neuronix/backend/scripts/deploy.sh --rollback` |
| Logs | `cd /opt/neuronix/backend && sudo docker compose -f docker-compose.prod.yml logs -f --tail 100` |
| After a change in `.env` | Run `deploy.sh` again |
| Save money | EC2, Instance state, **Stop** (never **Terminate**, it deletes the server). **Start** brings everything back by itself in about two minutes |
| Security updates | Ubuntu installs them by itself. Restart the server once a month |

**Switch it off at night automatically:** Amazon EventBridge, Schedules, two schedules with your time zone: target **EC2 StopInstances** at 23:00 and **StartInstances** at 09:00, input `{"InstanceIds":["i-YOUR-ID"]}`.

**Alert:** Billing, Budgets, create a budget with an email. It warns; it does not stop anything.

## Option C: Railway

1. New project, deploy both GitHub repositories. Railway finds the Dockerfiles and deploys every merge into `main`.
2. Enter the variables from the tables, plus `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY` for the backend. Private addresses: `http://SERVICE.railway.internal:PORT`. If the ai-service cannot be reached there, set its `HOST=::`.
3. Give only the backend a public domain, `api.neuronixai.site`, health check `/actuator/health/liveness`.
4. Set a spending limit. Rollback: Deployments, an older one, Redeploy.

## Frontend

1. In [Vercel](https://vercel.com/new), import `NeuronixAi-frontend`. It reads `vercel.json`; don't change the build settings.
2. Environment variable: `VITE_API_BASE_URL` = `https://api.neuronixai.site`. It is not a secret. After a change, deploy again.
3. Settings, Domains: add `neuronixai.site` and `www.neuronixai.site` (redirect to the first).
4. Rollback: Deployments, an older one, **Instant Rollback**.

**DNS in Cloudflare**, with the grey cloud ("DNS only"), otherwise certificates can fail:

| Name | Type | Value |
| --- | --- | --- |
| `@` | A or CNAME | As shown by Vercel |
| `www` | CNAME | As shown by Vercel |
| `api` | CNAME | As shown by Cloud Run, or the AWS load balancer, or Railway. Option D: created by the tunnel, with the orange cloud |

**Without your own domain**, for a first try with `*.vercel.app` and `*.run.app`: set `APP_CORS_ALLOWED_ORIGINS` to the Vercel address and `AUTH_COOKIE_SAME_SITE=None`. Some browsers block such cookies, and then you must sign in again after every reload.

## Email

Without it, accounts work but "forgot password" cannot. In Resend, add `neuronixai.site` and enter its DNS records in Cloudflare. Then in the backend: `MAIL_HOST=smtp.resend.com`, `MAIL_PORT=587`, `MAIL_USERNAME=resend`, `MAIL_PASSWORD` = the API key (a secret), `MAIL_FROM=no-reply@neuronixai.site`. Keep `AUTH_EMAIL_VERIFICATION_ENABLED` off until finding 8 in `SECURITY_REVIEW.md` is solved.

## Check the result

```bash
AI_URL=$AI_URL scripts/smoke-test.sh https://api.neuronixai.site https://neuronixai.site
```

It works in Cloud Shell and in Git Bash, needs one or two minutes, and costs less than a cent. Then look yourself: sign in, reload the page, upload a PDF, ask about it, and open the site on a phone.

| Problem | Usual reason |
| --- | --- |
| The backend does not start, "Could not resolve placeholder" | A name in the secret is wrong or missing |
| "url must start with jdbc" | `DB_URL` needs `jdbc:postgresql://`, `CHECKPOINT_DB_URL` needs `postgresql://` |
| Sign-in works, but not after a reload | Frontend and backend are not on the same domain |
| "CORS" in the browser console | `APP_CORS_ALLOWED_ORIGINS` is not exactly the address of the frontend, without `/` at the end |
| Uploads fail | S3 key, bucket name or region |
| "The AI service is not available" | `INTERNAL_TOKEN` differs, or the `run.invoker` step is missing (log: HTTP 403) |
| Answers from documents fail, other answers work | `JAVA_BASE_URL` is wrong |

## Prices were read here

[Cloud Run](https://cloud.google.com/run/pricing), [billing settings](https://docs.cloud.google.com/run/docs/configuring/billing-settings), [domain mapping](https://docs.cloud.google.com/run/docs/mapping-custom-domains), [Secret Manager](https://cloud.google.com/secret-manager/pricing), [Artifact Registry](https://cloud.google.com/artifact-registry/pricing), [Fargate](https://aws.amazon.com/fargate/pricing/), [load balancer](https://aws.amazon.com/elasticloadbalancing/pricing/), [public addresses](https://aws.amazon.com/vpc/pricing/), [AWS secrets](https://aws.amazon.com/secrets-manager/pricing/), [Railway](https://railway.com/pricing), [Render](https://render.com/docs/free), [Vercel](https://vercel.com/docs/plans/hobby).
