# CivicCipher on Vercel (private fictional demonstration)

Vercel Container Runtime is beta. It uses Vercel Functions, scales down when idle, and may incur charges or hit plan limits. This repository uses one container for Nginx and Java, listening publicly on 8080 and internally on loopback 8081. Supabase continues to hold all data. Do not run this as an official election service.

## CLI migration

From a reviewed clean main branch: install Vercel CLI with `npm install -g vercel`, run `vercel login`, `vercel link` in the repository root (not frontend/), and select a new dedicated Vercel project. Select the detected `civiccipher` container service from `vercel.json`. Do not set a top-level `framework` when `services` is present. Use a project with Fluid compute enabled.

Configure the production environment with `vercel env add NAME production`, entering values in the CLI prompt. Use `--sensitive` for secrets. Never commit secrets; the ignore files exclude private data. Required variables:

- PORT: 8080
- POOLER_HOST: original Supabase session pooler hostname only
- DB_USER: original pooler username
- DB_PASSWORD: original database password
- ID_PEPPER: exact original value used to import the existing demo voter roll
- APP_REVIEW_PASSWORD: a fresh strong password (16–128 characters), not the exposed legacy reviewer password
- ADMIN_ID and ADMIN_PASSWORD: optional together; provision a dedicated eight-digit staff administrator (not an existing analyst). Choose a unique ID and a strong private password of at least 12 characters. Store the password as a production secret. On an initialized registry, startup adds the admin without replacing analysts or voters; changing the same admin's password revokes their sessions.
- REGISTRATION_OPENS_AT, REGISTRATION_CLOSES_AT, VOTING_OPENS_AT, VOTING_CLOSES_AT: optional first-start seed, using four ISO 8601 timestamps with explicit offsets. After the database schedule row exists, these values do not overwrite it. Leave them unset for a new locked/unconfigured demo and use the staff settings below.
- PUBLIC_ORIGIN: optionally override the canonical HTTPS origin; otherwise the server uses VERCEL_PROJECT_PRODUCTION_URL. Use the stable production alias in the browser, not a deployment-specific URL.

Vercel image startup requires the existing initialized fictional import registry; it does not upload raw voter CSVs, reset the roll, or generate new production voters. The Supabase TLS CA is checksum-verified at build time. The Java API checks a secure, HTTP-only reviewer cookie and independently enforces staff/voter access. Reviewer tokens expire in 30 minutes; locking clears both cookies and deletes the current voter/staff session. A copied reviewer token remains valid until expiration, or until the shared review password is rotated. Authentication throttles are per container, so this design is for a small controlled demonstrator, not national scale.

Deploy only after the CI checks pass: `vercel deploy --prod`. Use the production alias returned by the CLI. Verify `/health`, the branded login at `/` and `/staff`, and the unauthenticated JSON denial from `/api/v1/context` (HTTP 401, REVIEW_REQUIRED, no Basic Auth challenge). Do not submit integration-test ballots to the hosted registry. Test with an isolated initialized fictional database if a full hosted trial is needed.

Keep the previous deployment intact until Vercel health and authorization checks pass. Avoid concurrent voting on different deployments sharing the same registry. After migration, close/suspend the previous Render demo once the team confirms the cutover. The legacy Render config remains for rollback; its browser Basic Auth behavior is intentionally unchanged.

## Reviewer login troubleshooting

Use the stable project URL, not a unique preview or deployment URL. Set `PUBLIC_ORIGIN` to the same HTTPS origin without a trailing slash. The reviewer username is `reviewer`; its password is `APP_REVIEW_PASSWORD` in the environment for that deployment, not Render’s `REVIEW_PASSWORD` or an analyst password. To rotate that secret, run `vercel env add APP_REVIEW_PASSWORD production --sensitive --force` interactively, then `vercel deploy --prod` from the reviewed branch. Never enter a literal secret in a command or commit it. Do not change the registry pepper or re-import the dataset to fix a password.

Check `https://dec-democracy-e-voting-civic-cipher.vercel.app/health` and the API response code: `REVIEW_INVALID` = invalid reviewer credential; `CREDENTIALS` = invalid analyst credential; `ORIGIN` = URL and `PUBLIC_ORIGIN` disagree; `REVIEW_REQUIRED` after a successful login = missing/expired reviewer session. `NOT_READY` points to database availability. Preview deployments require separately configured preview secrets and must not be used against the shared registry for ballot tests.

On a cold start, the container waits for the Java API's loopback `/health` check before starting Nginx. The wait is bounded; if Java exits or readiness times out, check the deployment's **runtime** logs (`vercel logs --since 10m --limit 50`) for the preceding Java startup error. A successful build is not proof of runtime health. Do not reset the database, change the existing registry pepper, or change election dates to troubleshoot startup.

Reference: https://vercel.com/docs/functions/runtimes/container


## Staff-managed election dates

1. Set the administrator environment variables above before a production deploy, then sign in at `/staff` through the reviewer gate using the new eight-digit admin ID and password. Analysts remain read-only.
2. Select **Election settings**, fill in the four South African Standard Time dates, and save. Registration must begin before it closes, voting must start at or after registration closes, and voting must close after it opens.
3. Use the confirmed **Open registration now**, **Close registration now**, **Open voting now**, and **Close voting now** actions if immediate transitions are needed. Only the next valid action is available; the API rejects skipped phases and stale edits. Completed dates are locked. Closing voting is irreversible for this single-election demonstration.
4. Voter terminals refresh the schedule automatically. No further Vercel redeploy is required for a date change.

The startup migration creates a versioned singleton schedule and an audit table with row-level security, without deleting the existing dataset, accounts, registrations, or ballots. The database clock and transaction locks protect registration and voting against concurrent schedule changes. Do not run an older gateway against the same live demo database while staff-managed scheduling is being used.
