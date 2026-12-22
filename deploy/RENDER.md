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

The deployment uses the initialized import registry. Leave optional admin credentials unset. The Supabase public CA is downloaded and checksum-verified during the build. For a custom domain, set PUBLIC_ORIGIN to the exact HTTPS origin without a trailing slash. Otherwise the app uses RENDER_EXTERNAL_URL.

After deployment open /health and check for PostgreSQL and status ok. This endpoint is public for readiness checks. Other paths require the username reviewer and REVIEW_PASSWORD. Verify / opens the voter terminal, /staff prompts for staff credentials and /api/v1/results returns 401 without a staff session. Use separate browser profiles. Share the reviewer password only with invited participants. Voting writes to the connected database. Use a separate initialized database for trials.

Automatic deploys are disabled. Deploy a reviewed commit manually after CI passes. The separate Docker Compose and SSH workflows are for self-hosted staging only.
