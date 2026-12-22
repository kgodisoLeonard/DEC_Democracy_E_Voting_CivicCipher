#!/bin/bash
set -euo pipefail
umask 077
: "${POOLER_HOST:?Missing Supabase session pooler host}" "${DB_USER:?Missing database user}"
: "${DB_PASSWORD:?Missing database password}" "${ID_PEPPER:?Missing existing registry pepper}"
: "${REVIEW_PASSWORD:?Missing reviewer password}"
[[ $POOLER_HOST =~ ^[a-z0-9-]+\.pooler\.supabase\.com$ ]] || { echo 'Invalid pooler hostname'; exit 1; }
[[ $DB_USER =~ ^postgres\.[a-z0-9]{20}$ ]] || { echo 'Invalid session pooler user'; exit 1; }
[[ $PORT =~ ^[0-9]{4,5}$ && $PORT != 8080 ]] || exit 1
[[ ${#REVIEW_PASSWORD} -ge 16 && ${#REVIEW_PASSWORD} -le 72 && $REVIEW_PASSWORD != *$'\n'* ]] || { echo 'Use a 16-72 character reviewer password'; exit 1; }
export PUBLIC_ORIGIN="${PUBLIC_ORIGIN:-${RENDER_EXTERNAL_URL:?Missing HTTPS origin}}"
export JDBC_URL="jdbc:postgresql://$POOLER_HOST:5432/postgres?sslmode=verify-full&sslrootcert=/etc/supabase-ca.crt&connectTimeout=5&socketTimeout=15"
export STORAGE=postgresql DATA_MODE=import COOKIE_SECURE=true BIND=127.0.0.1
unset DEMO_ANALYST_PASSWORD APP_REVIEW_PASSWORD
work=$(mktemp -d)
printf '%s\n' "$REVIEW_PASSWORD" | htpasswd -iBc -C 10 "$work/users" reviewer
unset REVIEW_PASSWORD
cat > "$work/nginx.conf" <<EOF
worker_processes 1;
pid $work/nginx.pid;
error_log stderr warn;
events { worker_connections 512; }
http {
    include /etc/nginx/mime.types;
    access_log off;
    client_body_temp_path $work/body;
    proxy_temp_path $work/proxy;
    fastcgi_temp_path $work/fastcgi;
    uwsgi_temp_path $work/uwsgi;
    scgi_temp_path $work/scgi;
    auth_basic "CivicCipher reviewers";
    auth_basic_user_file $work/users;
    include $work/site.conf;
}
EOF
sed -e "s/listen 8080;/listen $PORT;/" \
    -e 's|http://backend:8080|http://127.0.0.1:8080|g' \
    -e '/location = \/health {/a\        auth_basic off;' \
    -e '/proxy_set_header Host/a\        proxy_set_header Authorization "";' \
    -e 's/X-Forwarded-Proto $scheme/X-Forwarded-Proto https/' \
    /app/site.conf > "$work/site.conf"
nginx -t -c "$work/nginx.conf"
PORT=8080 java -XX:MaxRAMPercentage=60 -jar /app/dec-api.jar &
api=$!
unset DB_PASSWORD ID_PEPPER JDBC_URL DB_USER ADMIN_ID ADMIN_PASSWORD
trap 'kill "$api" 2>/dev/null || true' EXIT
trap 'exit 0' TERM INT
deadline=$((SECONDS + 60))
until curl -fs --connect-timeout 1 --max-time 5 http://127.0.0.1:8080/health >/dev/null; do
  kill -0 "$api" 2>/dev/null || { echo 'Java exited before readiness'; exit 1; }
  (( SECONDS < deadline )) || { echo 'Java readiness timed out'; exit 1; }
  sleep 1
done
nginx -c "$work/nginx.conf" -g 'daemon off;' &
ui=$!
trap 'kill "$api" "$ui" 2>/dev/null || true' EXIT
trap 'exit 0' TERM INT
wait -n "$api" "$ui"
exit 1
