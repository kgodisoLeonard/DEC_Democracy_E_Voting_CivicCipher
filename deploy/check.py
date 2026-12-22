"""Validate the private Supabase deployment without printing secrets."""
import json
import re
import ssl
import subprocess
import sys
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

root = Path(__file__).resolve().parent
def require(ok, message):
    if not ok:
        sys.exit(message)

envfile = root / ".env.release"
require(envfile.is_file(), "Create deploy/.env.release from the release example.")
cmd = ["docker", "compose", "--env-file", ".env.release", "-f", "compose.release.yaml",
       "-f", "compose.https.yaml", "config", "--format", "json"]
result = subprocess.run(cmd, cwd=root, capture_output=True, text=True)
require(result.returncode == 0, "Compose validation failed. Check required release variables and Docker Compose.")
services = json.loads(result.stdout)["services"]
backend = services["backend"]["environment"]
gateway = services["gateway"]["environment"]
origin = backend["PUBLIC_ORIGIN"]
require(re.fullmatch(r"https://[a-zA-Z0-9.-]+[.][a-zA-Z]{2,}", origin) and origin == gateway["PUBLIC_ORIGIN"],
        "Use an HTTPS hostname with no trailing slash.")
require(backend["DATA_MODE"] == "import" and len(backend["ID_PEPPER"]) >= 32,
        "Use import mode and the existing ID_PEPPER.")
require(not backend.get("ADMIN_ID") and not backend.get("ADMIN_PASSWORD"),
        "Leave optional admin settings empty for the existing imported registry.")
require(re.fullmatch(r"[a-zA-Z0-9_-]+", gateway["REVIEW_USER"]) and
        re.fullmatch(r"[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}", gateway["REVIEW_HASH"].replace("$$", "$")),
        "Check the reviewer username and single-quoted bcrypt hash.")
url = backend["JDBC_URL"]
require(re.fullmatch(r"jdbc:postgresql://[a-z0-9-]+[.]pooler[.]supabase[.]com:5432/postgres[?].+", url)
        and re.fullmatch(r"postgres[.][a-z0-9]{20}", backend["DB_USER"]),
        "Use the Supabase session pooler JDBC URL and project username.")
params = parse_qs(urlsplit(url[5:]).query)
require(params.get("sslmode") == ["verify-full"] and
        params.get("sslrootcert") == ["/run/dec-data/supabase-ca.crt"],
        "Use full certificate verification and the mounted Supabase CA.")
try:
    ssl.create_default_context(cafile=str(root / "private-data" / "supabase-ca.crt"))
except (OSError, ssl.SSLError):
    sys.exit("Missing or invalid deploy/private-data/supabase-ca.crt.")
require("REPLACE" not in services["backend"]["image"], "Set the release image tag.")
print("Release configuration passed. DNS, database access and HTTPS still require live checks.")
