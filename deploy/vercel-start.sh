#!/bin/bash
set -euo pipefail
umask 077
: "${POOLER_HOST:?Missing Supabase session pooler host}" "${DB_USER:?Missing database user}"
: "${DB_PASSWORD:?Missing database password}" "${ID_PEPPER:?Missing existing registry pepper}"
: "${APP_REVIEW_PASSWORD:?Set a new private reviewer password}"
[[ $POOLER_HOST =~ ^[a-z0-9-]+\.pooler\.supabase\.com$ ]] || { echo 'Invalid pooler hostname'; exit 1; }
[[ $DB_USER =~ ^postgres\.[a-z0-9]{20}$ ]] || { echo 'Invalid pooler database user'; exit 1; }
[[ ${#APP_REVIEW_PASSWORD} -ge 16 && ${#APP_REVIEW_PASSWORD} -le 128 ]] || { echo 'Set a 16–128 character reviewer password'; exit 1; }
port=${PORT:-8080}
[[ $port == 8080 ]] || { echo 'Set PORT to 8080'; exit 1; }
if [[ -z ${PUBLIC_ORIGIN:-} ]]; then
  export PUBLIC_ORIGIN="https://${VERCEL_PROJECT_PRODUCTION_URL:?Missing production hostname (set PUBLIC_ORIGIN)}"
fi
export JDBC_URL="jdbc:postgresql://$POOLER_HOST:5432/postgres?sslmode=verify-full&sslrootcert=/etc/supabase-ca.crt&connectTimeout=5&socketTimeout=15"
export STORAGE=postgresql DATA_MODE=import COOKIE_SECURE=true BIND=127.0.0.1
unset ADMIN_ID ADMIN_PASSWORD DEMO_ANALYST_PASSWORD
work=$(mktemp -d)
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
    include $work/site.conf;
}
EOF
sed -e 's|http://backend:8080|http://127.0.0.1:8081|g' \
    -e '/proxy_set_header Host/a\        proxy_set_header Authorization "";' \
    -e 's/X-Forwarded-Proto $scheme/X-Forwarded-Proto https/' \
    /app/site.conf > "$work/site.conf"
nginx -t -c "$work/nginx.conf"
PORT=8081 java -XX:MaxRAMPercentage=55 -jar /app/dec-api.jar &
api=$!
unset DB_PASSWORD ID_PEPPER JDBC_URL DB_USER APP_REVIEW_PASSWORD
nginx -c "$work/nginx.conf" -g 'daemon off;' &
ui=$!
trap 'kill "$api" "$ui" 2>/dev/null || true' EXIT
trap 'exit 0' TERM INT
wait -n "$api" "$ui"
exit 1
