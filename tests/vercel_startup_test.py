"""Regression test for the container supervisor without Docker or an external DB."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]


class StartupTest(unittest.TestCase):
    def run_startup(self, scenario):
        with tempfile.TemporaryDirectory() as work:
            here = Path(work)
            bin_dir = here / "bin"
            bin_dir.mkdir()
            shutil.copyfile(ROOT / "deploy/vercel-start.sh", here / "vercel-start.sh")
            shutil.copyfile(ROOT / "frontend/nginx.conf", here / "site.conf")
            events = here / "events"
            events.touch()
            # The fakes emulate child processes and curl outcomes only. No live
            # credentials, database, Nginx server, or production URL are used.
            scripts = {
                "java": '''#!/bin/bash
echo java-start >> "$EVENTS"
if [[ $SCENARIO == exit ]]; then exit 9; fi
trap 'echo java-stop >> "$EVENTS"; exit 0' TERM
while true; do sleep 0.1; done
''',
                "curl": '''#!/bin/bash
echo probe >> "$EVENTS"
if [[ $SCENARIO == exit ]]; then sleep 0.1; exit 7; fi
if [[ $(grep -c '^probe$' "$EVENTS") -lt 3 ]]; then exit 7; fi
echo ready >> "$EVENTS"
''',
                "nginx": '''#!/bin/bash
if [[ $1 == -t ]]; then exit 0; fi
echo nginx-start >> "$EVENTS"
if ! grep -q '^ready$' "$EVENTS"; then exit 8; fi
if [[ -n ${DB_PASSWORD:-}${ID_PEPPER:-}${APP_REVIEW_PASSWORD:-}${ADMIN_PASSWORD:-} ]]; then
  echo leaked-env >> "$EVENTS"; exit 10
fi
exit 0
''',
            }
            for name, content in scripts.items():
                path = bin_dir / name
                path.write_text(content)
                path.chmod(0o755)
            env = {
                "PATH": str(bin_dir) + os.pathsep + os.environ["PATH"],
                "HOME": str(here),
                "TMPDIR": str(here),
                "EVENTS": str(events),
                "SCENARIO": scenario,
                "POOLER_HOST": "ci.pooler.supabase.com",
                "DB_USER": "postgres.abcdefghijklmnopqrst",
                "DB_PASSWORD": "test-only-db-password",
                "ID_PEPPER": "test-only-pepper-not-a-registry-secret",
                "APP_REVIEW_PASSWORD": "test-only-review-password",
                "ADMIN_PASSWORD": "test-only-admin-password",
                "PUBLIC_ORIGIN": "https://example.invalid",
                "PORT": "8080",
            }
            result = subprocess.run(
                ["bash", str(here / "vercel-start.sh")], env=env,
                capture_output=True, text=True, timeout=15,
            )
            return result, events.read_text().splitlines()

    def test_gateway_waits_for_java_and_removes_secrets(self):
        result, events = self.run_startup("delayed")
        self.assertEqual(result.returncode, 1, result.stderr)  # Fake Nginx exits.
        self.assertIn("CivicCipher Java API ready", result.stdout)
        self.assertEqual(events.count("probe"), 3)
        self.assertLess(events.index("ready"), events.index("nginx-start"))
        self.assertNotIn("leaked-env", events)
        self.assertIn("java-stop", events)

    def test_failing_java_never_starts_gateway(self):
        result, events = self.run_startup("exit")
        self.assertEqual(result.returncode, 1, result.stderr)
        self.assertIn("exited before readiness (exit 9)", result.stderr)
        self.assertNotIn("nginx-start", events)


if __name__ == "__main__":
    unittest.main()
