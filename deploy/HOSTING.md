# Private hosting with Supabase

Use a Linux server with Docker Compose, Bash and Python 3. Point a hostname to the server. Allow TCP 80 and 443 for Caddy and restrict SSH to administrators. Keep ports 3000, 8080 and 5432 private. Transfer the reviewed source tree without local secrets or build outputs.

From the project root on the host run

```bash
cd deploy
umask 077
mkdir -p private-data
cp -n .env.release.example .env.release
docker run --rm -it caddy:2-alpine caddy hash-password
```

Edit .env.release on the host in a shell without exported application variables.

- Put the bcrypt output in single quotes in REVIEW_HASH. Share the unique reviewer password privately. All routes require it. Staff also sign in at /staff using separate browser profiles from voters.
- Set PUBLIC_ORIGIN to the exact HTTPS origin without a trailing slash.
- Use the Supabase session pooler hostname and username. Keep the example TLS options. Supply DB_PASSWORD and the existing ID_PEPPER separately in single quotes. Leave the optional admin and demo credentials empty.
- Keep DATA_MODE=import for the initialized registry. Place the public Supabase CA alone in private-data/supabase-ca.crt. No CSVs are needed. Votes persist, so use a separate database copy for trial voting.
- For source builds set IMAGE_PREFIX=civiccipher and RELEASE_TAG to a unique local tag. For verified GHCR images use their prefix and sha- tag, log in if necessary and omit compose.build.yaml and --build below.

Run from deploy using the same file list for each update. The two-service SSH workflow does not manage this gateway.

```bash
chmod 600 .env.release
chmod 755 private-data
chmod 644 private-data/supabase-ca.crt
python3 check.py
dc=(docker compose --env-file .env.release -f compose.release.yaml -f compose.https.yaml -f compose.build.yaml)
"${dc[@]}" run --rm --no-deps gateway caddy validate --config /etc/caddy/Caddyfile
"${dc[@]}" up -d --build --wait --wait-timeout 240
"${dc[@]}" ps
```

Replace review.example.org and reviewer below. Expect 401, a healthy PostgreSQL response, then 401 without a staff session. Curl prompts for the reviewer password.

```bash
curl -sS -o /dev/null -w '%{http_code}\n' https://review.example.org/
curl -fsS -u reviewer https://review.example.org/health
curl -sS -u reviewer -o /dev/null -w '%{http_code}\n' https://review.example.org/api/v1/results
```

Check / and /staff in a browser. Pause external access with `"${dc[@]}" stop gateway`. Retain certificate volumes and the previous release for rollback. Back up the database separately.
