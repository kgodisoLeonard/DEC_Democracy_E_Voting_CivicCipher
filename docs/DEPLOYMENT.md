# Setup outside GitHub

For password-protected hosting with the existing Supabase registry, follow [Private hosting](../deploy/HOSTING.md).

The automated pipeline runs build and test jobs, then publishes two images to GitHub Container Registry (GHCR) for each successful main commit. Manual deployment is restricted to a staging environment. **Do not publish the mock election to the unrestricted public internet.** Use private staging, synthetic data, and access restrictions.

## 1. Local development

Install Git, Docker Desktop/Engine with Compose, or Java 21 JDK + Maven 3.9 and Node.js 22+ for source development. Docker Compose includes a private PostgreSQL 16 service. For local generated data, copy `.env.example` to `.env`, set unique values for:

- DB_PASSWORD: strong database password.
- ID_PEPPER: at least 32 random characters. Keep this secret stable; changing it prevents existing key lookups.
- DEMO_ANALYST_PASSWORD: at least 12 random characters, for generated fixture accounts.
- Optional ADMIN_ID (eight digits, distinct from the ten analyst IDs) and ADMIN_PASSWORD (12+ characters). The admin views combined reporting, not individual votes.

A password manager or Python `secrets.token_urlsafe(32)` can generate random strings. Do not paste actual secrets into chats or commit them. Keep `.env` private. In PowerShell, `Copy-Item .env.example .env`.

Run:

```sh
mkdir -p private-data
docker compose up --build
```

Visit http://localhost:3000. Only the frontend reverse proxy is exposed to loopback. PostgreSQL and the API are on an internal Compose network. Run `docker compose logs -f backend` for startup troubleshooting. The initial password/administrator configuration is seeded once; modifying those values in the environment does not rotate already-imported accounts. For a fresh disposable fixture database only, `docker compose down -v` removes the entire data volume. Never reset a shared or important database.

## 2. Use the supplied DEC test dataset

In the challenge resource spreadsheet, export the **Voter Data** tab as CSV and save it to `private-data/voters.csv` with headers `Id,Province`. Export **Analyst Data** as CSV and save it to `private-data/analysts.csv` with headers `Name,Surname,AnalystId,Password`. Preserve all digits and leading zeroes. The backend accepts only the expected 100 mock IDs, 25 per province, and ten analyst accounts. Names/surnames are discarded; passwords are hashed. Do not publish these files to GitHub.

Set `DATA_MODE=import` before initializing a **new** database. The supplied IDs are not universally Luhn-compatible, so lookup rather than checksum determines eligibility. No real IDs or real voter registry is permitted. For staging, provide these private files at the path mounted into the service. A Linux staging host must allow its container UID 10001 to read them but must restrict access for others.

## 3. Provision private PostgreSQL

For a shared staging demo use a managed PostgreSQL database or a dedicated private instance, separate from any production data. Create:

- Database: `civiccipher`.
- Dedicated database user, not the provider superuser.
- Connection settings: host, port, database, username and password.
- TLS with CA validation (`sslmode=verify-full` and appropriate provider CA in backend trust configuration).
- Network rule allowing only the backend/managed pool to connect; do not expose port 5432 publicly.
- Automated encrypted backups, restore testing, storage/connection monitoring and a retention policy for fictional data.

The current prototype bootstraps schema and seeds data using its DB role. Before a hardened long-lived deployment split schema migration and restricted runtime roles. The current schema bootstrap is version 1; future changes should use a formal migration pipeline. Do not expose raw connection strings to the frontend.

## 4. Provision the staging host and ingress

Provision a Linux host with Docker and the Compose plugin, and a dedicated non-root deployment user with access to run only the intended deployment. A managed container endpoint can be used instead with equivalent service configuration. Host the backend and frontend as **two separate containers**. Provide a private DNS hostname or authenticated reverse proxy with HTTPS/TLS, access control and rate limits. Restrict the frontend port to loopback; proxy only authorised test traffic. Set `PUBLIC_ORIGIN` to the exact HTTPS origin and enable secure cookies. Do not expose the backend directly. Tune the ingress trusted proxy and rate-limit configuration for your network.

On the host, copy `deploy/compose.release.yaml` and `deploy/.env.release.example` into a dedicated staging directory. Rename the env example to `.env.release`, set `IMAGE_PREFIX`, the exact tested `RELEASE_TAG`, DB settings, stable ID pepper, and HTTPS origin. Keep file permissions restrictive. The staging compose config expects a separately provisioned PostgreSQL endpoint; it does not start a new DB. Create `private-data/` there for import mode. GHCR packages may require explicit project access or a read-only package credential on the host.

To deploy after successful CI:
```sh
docker compose --env-file .env.release -f compose.release.yaml pull
docker compose --env-file .env.release -f compose.release.yaml up -d --wait
curl -fsS http://127.0.0.1:3000/health
```

Pin the two image digests or commit-specific tags from the passing publish job. Store the prior tag and rollback plan. Roll back by setting the previous tested tag and running pull/up; never roll back data blindly across schema changes. The workflow uses loopback port 3000; if changed, update the health check.

## 5. GitHub owner configuration

- Install/authorise the GitHub integration for this repository with **Contents: read/write**; include permission to write Actions workflow files for the initial CI/CD commit. Repository collaborator access alone did not guarantee the integration could write.
- Enable GitHub Actions, and grant the release job permission to publish GHCR packages. Confirm package access for the deployment host.
- Protect `main`, require PR review and passing core/PostgreSQL CI jobs, prohibit force pushes. Configure repository Dependabot/secret scanning, dependency review and image scanning. Pin third-party workflow actions to reviewed immutable SHAs for production workflows; the initial workflow uses major version tags.
- Create a GitHub Actions environment called `staging` and require reviewer approval if available. Add environment secrets: `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_PORT` (optional), `DEPLOY_SSH_KEY`, `DEPLOY_KNOWN_HOSTS` (verified trusted host key, not a blindly accepted key), and `DEPLOY_PATH` (directory containing staging compose and env).
- Generate a deployment-specific SSH key and install its public key in the restricted deployment account. Never reuse a personal key or send secrets in chat.

Only after the publish job succeeds, manually run the “Deploy tested images to private staging” workflow with the exact commit SHA. It pulls SHA-tagged images, starts the services and checks health. No real host, DB, credentials, domain or deployment has been provisioned by this repository.

## 6. Operational readiness checklist

Before a team demonstration: CI green (including PostgreSQL persistence), test CSV imports, verify four provinces and four parties, wrong-province and duplicate rejection, cross-role access and all five reports, trusted TLS, accessible navigation, restore a backup in a test environment, and exercise the staging rollout/rollback. Load test separately against synthetic data and document measurements.

The application is a production-oriented **mock election prototype**, not a certified or independently audited election platform. Do not use it with real national IDs, ballots, official political results or public elections. See the limitations in ARCHITECTURE.md.
