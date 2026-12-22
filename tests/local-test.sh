#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p backend/target/classes backend/target/test-classes
find backend/src/main/java -name '*.java' > backend/target/main-sources.txt
find backend/src/test/java -name '*.java' > backend/target/test-sources.txt
javac --release 21 -encoding UTF-8 -d backend/target/classes @backend/target/main-sources.txt
cp -R backend/src/main/resources/. backend/target/classes/
javac --release 21 -encoding UTF-8 -cp backend/target/classes -d backend/target/test-classes @backend/target/test-sources.txt
java -ea -cp backend/target/classes:backend/target/test-classes org.civiccipher.CoreTests
(cd frontend && npm run check && npm test && npm run build)
export STORAGE=memory DATA_MODE=generated DEMO_ANALYST_PASSWORD='local-ci-fixture-password' ADMIN_ID=99999999 ADMIN_PASSWORD='local-ci-admin-password' PORT=18080 BIND=127.0.0.1
# Configure a fresh isolated test election.
set -a
eval "$(python3 tests/schedule_fixture.py --format env)"
set +a
# These are ephemeral test-only passwords and must never be used on deployments.
java -cp backend/target/classes org.civiccipher.App > backend/target/test-api.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for _ in {1..45}; do
  if curl -fsS http://127.0.0.1:18080/health >/dev/null 2>&1; then break; fi
  sleep 1
done
BASE_URL=http://127.0.0.1:18080 python3 tests/integration_test.py
