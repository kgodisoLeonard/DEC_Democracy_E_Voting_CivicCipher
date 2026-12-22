# CivicCipher | VoteIntegrity SA

[Render hosting guide](deploy/RENDER.md) | [Deploy to Render](https://render.com/deploy?repo=https://github.com/kgodisoLeonard/DEC_Democracy_E_Voting_CivicCipher)

A production-oriented **mock-election prototype** for the fictional Democracy Land Electoral Commission (DEC) hackathon. Synthetic data only; never enter a real national ID. This is not a real election system or an IEC service.

Team: Matome Tjale ([@itumeleng-itu](https://github.com/itumeleng-itu)) and Kgodiso Lebese ([@kgodisoLeonard](https://github.com/kgodisoLeonard)).

## What is included

- Separate Java 21 API and PostgreSQL backend; independent JavaScript frontend with accessible, shadcn-inspired CSS components in CivicCipher navy and green. The UI does not require React or third-party runtime packages.
- DEC terminal: 100 generated mock voters, four provinces and four fictional parties, with private import support for the supplied DEC resource data.
- Registry eligibility, configurable mock terminal province, one ballot, transactional duplicate prevention, role isolation.
- Ten generated analyst accounts, optional CivicCipher admin, live provincial and overall counts, rank, participation and reconciliation.
- PostgreSQL persistent storage, separate ballot and participation records, hashed account passwords, expiring sessions, guarded requests.
- CI builds and tests both services, runs a PostgreSQL integration/persistence job, and publishes separate GHCR images. Manual private-staging deployment is configured, not activated.

## Quick start (Docker Compose)

1. Install Docker Desktop or Docker Engine with Compose.
2. Copy `.env.example` to `.env`. Set `DB_PASSWORD`, `ID_PEPPER` (32+ random characters), and a unique `DEMO_ANALYST_PASSWORD` (12+ characters). Optionally set `ADMIN_ID` (eight digits, distinct from generated analyst IDs) and `ADMIN_PASSWORD`. Keep .env private.
3. Run from the repository root:
   ```sh
   mkdir -p private-data
   docker compose up --build
   ```
4. Open **http://localhost:3000**. PostgreSQL and Java stay private inside Compose.
5. Generated analyst IDs are 90000001–90000010; use your configured password. For an unused fictional voter ID, see the disposable demo below. Do not use credentials from a real election or a real identity number.

`docker compose down` retains the local DB. Do not delete the volume unless intentionally resetting disposable data.

For the supplied hackathon CSV import, private staging, database creation, TLS, hosting and GitHub environment secrets, follow [Deployment guide](docs/DEPLOYMENT.md).

## Demo login credentials and step-by-step flow (local, disposable data only)

The following are **public test fixtures**, not the credentials for the shared Vercel deployment or Supabase. They work only when starting the separate generated-data demo with the environment below. Never use them for a hosted or imported registry.

| Account | Username or ID | Local demo password |
|---|---|---|
| Reviewer | `reviewer` | `CivicCipher-Local-Review-2026` |
| Administrator | `99000001` | `CivicCipher-Local-Admin-2026` |
| Analyst | `90000001` (through `90000010`) | `CivicCipher-Local-Analyst-2026` |
| Fictional new voter | `9900000098766` | No password; register first, selecting Ballotia |

Start the independent local demo in a fresh PowerShell window at the repository root. The separate Compose project and localhost port prevent it from using the shared database. The local database password and registry key are randomly generated and retained in an ignored file; do not overwrite this file between runs.

```powershell
if (-not (Test-Path .env.demo.local)) {
    @(
        "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))"
        "ID_PEPPER=$([guid]::NewGuid().ToString('N'))$([guid]::NewGuid().ToString('N'))"
        "DATA_MODE=generated"
        "APP_REVIEW_PASSWORD=CivicCipher-Local-Review-2026"
        "ADMIN_ID=99000001"
        "ADMIN_PASSWORD=CivicCipher-Local-Admin-2026"
        "DEMO_ANALYST_PASSWORD=CivicCipher-Local-Analyst-2026"
        "COOKIE_SECURE=false"
        "PUBLIC_ORIGIN=http://127.0.0.1:3003"
        "FRONTEND_PORT=3003"
    ) | Set-Content -Encoding ASCII .env.demo.local
}
docker compose --env-file .env.demo.local -p civiccipher-local-demo up --build -d
```

- Local voter portal: <http://127.0.0.1:3003/>
- Local staff portal: <http://127.0.0.1:3003/staff>
- Reviewer login: open `/`, enter username `reviewer` and password `CivicCipher-Local-Review-2026`. This unlocks the private local demo portal; it does not create a voter or staff session.
- Administrator login: open `/staff`, enter ID `99000001` and password `CivicCipher-Local-Admin-2026`. Open **Election settings**, save the four suggested dates, then choose **Open registration now**.
- Voter registration: sign out of the staff session, return to `/`, enter `9900000098766`, choose `Ballotia`, and select **Register to vote**. Confirm the details. Registration does not cast a vote.
- Voting: in staff settings choose **Close registration now**, then **Open voting now**. Return to `/`, enter the same ID and province, verify eligibility, select a party, and confirm the vote.
- View votes: return to `/staff`, sign in as administrator or analyst (`90000001` through `90000010`, password `CivicCipher-Local-Analyst-2026`), and open the results dashboard. It shows aggregate overall/provincial totals and never exposes a voter's individual choice.
- Do not close voting until the demo is finished. Stop this isolated demo with `docker compose --env-file .env.demo.local -p civiccipher-local-demo down`; this preserves the local data and credentials.

### Shared Vercel demo login

The deployment at <https://dec-democracy-e-voting-civic-cipher.vercel.app/> uses secrets configured in Vercel Production, not the public localhost password table. Enter `reviewer` with `APP_REVIEW_PASSWORD` first; then enter the configured eight-digit `ADMIN_ID` (the team's chosen ID is `99000001`) and `ADMIN_PASSWORD` at `/staff`. Imported analyst accounts use their assigned credentials. Do not publish live reviewer, staff, database passwords, or the existing registry key in this README or in an issue.

If the staff sign-in says **Invalid analyst credentials**, the backend uses that message for both analysts and administrators. First confirm `/health` is healthy, the production deployment is current, and the ID/password match the Production environment. When changing `ADMIN_PASSWORD`, redeploy the production branch and use only the canonical project alias. Do not visit old deployment-specific URLs: old containers with different administrator passwords can contend over credentials in the same database. The backend provisions or updates the administrator during initialization; changing a Vercel environment variable without redeploying does not update it. See [Vercel deployment and troubleshooting](deploy/VERCEL.md).

## Repository structure

```
backend/                 Java 21 API, JDBC repository, SQL schema, Dockerfile
frontend/                JavaScript components, CSS, dev proxy, independent Dockerfile
tests/                   Java/HTTP/frontend contract checks, fixture generator
deploy/                  Staging release configuration (no actual secrets)
.github/workflows/       CI, GHCR publishing, manual SSH staging rollout
docs/                    Requirements, architecture and setup
```

## Source development (two terminal windows)

With JDK 21 and Maven:
```sh
cd backend
mvn package
# Bash only: use a password unique to your local disposable demo
STORAGE=memory DATA_MODE=generated DEMO_ANALYST_PASSWORD=your-local-random-password java -jar target/dec-api.jar
```

In a second terminal with Node 22+:
```sh
cd frontend
npm run dev
```

Open http://localhost:3000/ on voting terminals. Staff sign in separately at http://localhost:3000/staff on a dedicated browser or device. Both paths share a session within one browser profile. Sign out before changing roles. Memory mode is deliberately loopback-only and resets on shutdown. For Windows, set environment variables with `$env:NAME="value"` before the Java command. Use Docker Compose for persistent PostgreSQL.

## New voter IDs

During the registration window, enter the assigned DEC ID and province. For an unknown ID, choose **Register to vote** and confirm the details. Only new IDs require a valid Luhn checksum. Registration adds the ID to the voter roll without recording a vote. Supplied IDs remain exempt from Luhn. The registration deadline, province check and one-vote rule apply to everyone.

## API contract

| Method | Route | Purpose |
|---|---|---|
| GET | /health | Readiness and storage mode |
| GET | /api/v1/context | Fictional provinces/parties and fixture configuration |
| GET | /api/v1/session | Current role and voter participation status |
| POST | /api/v1/voter/self-register | Add an unused, Luhn-valid DEC ID during registration |
| POST | /api/v1/voter/verify | Registry and province check |
| POST | /api/v1/ballot | Submit one mock party choice (voter only) |
| POST | /api/v1/analyst/login | Analyst or optional admin sign-in |
| GET | /api/v1/results?province=ALL | Five aggregate views (analyst/admin only) |
| POST | /api/v1/logout | Revoke session |

POST requests require JSON and the `X-CivicCipher-Request: 1` header. Sessions use HttpOnly cookies; no IDs or tokens in browser storage. A voter and analyst cannot use each other's restricted endpoints.

## Testing

With a full JDK, Node 22+ and Python 3, run `bash tests/local-test.sh` for Java core, frontend checks and memory HTTP smoke tests. The PostgreSQL CI job additionally starts the real containers and tests HTTP through Nginx, persistence on restart and frontend wiring. See [requirements](docs/REQUIREMENTS.md) and [architecture](docs/ARCHITECTURE.md).

## Current limits

The initial dataset is intentionally the fictional DEC challenge; no South African national ward/party dataset is activated. The Luhn check applies to generated fixture IDs; 92 supplied IDs do not pass it, so import uses the exact private registry. The selectable terminal province models the challenge setting, not verified physical terminals. The 10m-user capacity plan is not a tested production SLA. The design does not provide cryptographic end-to-end election verifiability, full anonymity against privileged operators or independent election certification.

Restrict use to educational mock demonstrations, private infrastructure, and synthetic records.


### Pre-election voter registration (mock election)

The registration window supports both activating existing IDs and enrolling new IDs. Existing province assignments cannot be changed. Staff administrators can configure persistent dates using Election settings. For the initial bootstrap, the optional four environment variables below each accept an ISO-8601 timestamp with an explicit offset (for example, `2030-01-01T08:00:00+02:00`). Leave all four blank for a new unscheduled election; partial or out-of-order seed settings fail startup. Existing persisted dates are retained. Registration opens before it closes, registration closes no later than voting opens, and voting opens before it closes. Opening instants are inclusive and closing instants exclusive.

- `REGISTRATION_OPENS_AT`
- `REGISTRATION_CLOSES_AT`
- `VOTING_OPENS_AT`
- `VOTING_CLOSES_AT`

During registration, the portal accepts an eligible, not-yet-voted ID in its assigned province. `POST /api/v1/voter/register` records the registration timestamp without creating a voting session. After registration closes, late registration is rejected; during voting, verification and ballot submission both require an in-window registration. The dashboard adds an aggregate pre-registration count (the existing registered-voter count remains the eligible roll). PostgreSQL adds a nullable column on startup without dropping, reseeding, or resetting voters or ballots. Previous ballots remain counted, and previous voters cannot vote twice.

Keep the same four dates for the duration of this single mock election; changing dates after registration begins can invalidate registrations. This patch does not create new election cycles. Never run integration tests against the shared review deployment. The generated test fixture creates disposable local dates and uses only generated fictional voters. Existing imported fictional IDs retain their original checksum policy; an ID or a Luhn result alone is not proof of identity. This software is not an official election system.


### Vercel deployment and branded reviewer sign-in

Vercel Container Runtime (beta) can host the existing Java and JavaScript application together. See [Vercel CLI deployment guide](deploy/VERCEL.md). This is a private fictional demonstration only. The photo/map used on the entry pages is supplied by the project team. The Vercel entry point mandates a reviewer password, while local Docker Compose can optionally enable the same gate with APP_REVIEW_PASSWORD. Staff and voter sessions remain independent. Existing Render files are retained for rollback; the Vercel pipeline tests a new container independently.


### Staff election settings

For this fictional DEC demo, sign in at `/staff` with a separately provisioned administrator account (`ADMIN_ID` is eight digits, and `ADMIN_PASSWORD` is a strong secret). The **Election settings** screen saves the registration/voting dates in PostgreSQL, displays each panel's status and provides confirmed immediate phase controls. Analysts can only read aggregate analytics. Dates that have already taken effect cannot be rewritten; voting can open only after registration closes, and a closed election cannot be reopened. See [Vercel provisioning](deploy/VERCEL.md#staff-managed-election-dates) for administrator setup. The database migration preserves the existing voter roll and ballots.
