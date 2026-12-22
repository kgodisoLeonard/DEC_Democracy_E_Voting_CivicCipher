# CivicCipher on Render

[Create the Render service](https://render.com/deploy?repo=https://github.com/kgodisoLeonard/DEC_Democracy_E_Voting_CivicCipher) after the render-image CI check passes. Review the free web service and Frankfurt region before confirming. The Docker image serves both portals at one HTTPS origin. Render terminates TLS. Nginx listens on PORT and Java listens only on loopback. No Vercel or separate database service is required.

Enter these values directly in the Render dashboard. Never paste the entire .env or a connection URL into the hostname field.

| Variable | Value |
| --- | --- |
| POOLER_HOST | Hostname only from the Supabase session pooler on port 5432 |
| DB_USER | Session pooler username in the form postgres.PROJECT_REF |
| DB_PASSWORD | Existing database password without URL encoding |
| ID_PEPPER | Exact original value used when the registry was imported |
| REVIEW_PASSWORD | New random reviewer password, 16 to 72 ASCII characters |

The deployment uses the initialized import registry. Leave ADMIN_ID and ADMIN_PASSWORD unset to preserve existing database administrators. To provision an administrator intentionally, set both in Render as private environment variables. Use an unused eight-digit ID and a password of 12 or more characters. Setting an existing administrator ID with a different password rotates it and revokes sessions. Never configure competing passwords on different hosts.

After first initialization, use /staff as an administrator and choose Election settings. The four schedule environment variables only seed a new database. Confirm the same phase and version on each active host. Disable obsolete deployments that do not read the shared schedule before admitting voters.

The Supabase public CA is downloaded and checksum-verified during the build. For a custom domain, set PUBLIC_ORIGIN to the exact HTTPS origin without a trailing slash. Otherwise the app uses RENDER_EXTERNAL_URL.

After deployment open /health and check for PostgreSQL and status ok. This endpoint is public for readiness checks. Other paths require the username reviewer and REVIEW_PASSWORD. Verify / opens the voter terminal, /staff prompts for staff credentials and /api/v1/results returns 401 without a staff session. Use separate browser profiles. Share the reviewer password only with invited participants. Voting writes to the connected database. Use a separate initialized database for trials.

The Blueprint tracks main and deploys after CI passes. For an existing service, confirm the Blueprint is synced or set Auto-Deploy to After CI Checks Pass in the Render dashboard. If the current version predates the Blueprint sync, manually deploy the latest passing commit once. The separate Docker Compose and SSH workflows are for self-hosted staging only.

## Verify an existing analyst

The backend reads accounts from Supabase at sign-in. A new account in the shared registry is available immediately to both deployments using the same ID_PEPPER. Keep ANALYST_ID and ANALYST_PASSWORD only in your ignored local .env for verification. Set REVIEW_PASSWORD there for the hosted check. Quote values containing a hash character.

Run from the project root with Node 22 or later. The hosted check targets https://civiccipher.onrender.com only. Verify the address before using it.

```sh
node --env-file=.env tests/analyst_access.mjs local
node --env-file=.env tests/analyst_access.mjs render
```

Each check opens a session, reads aggregate results, signs out and verifies that the expired session cannot retrieve results. No ballots are submitted.
