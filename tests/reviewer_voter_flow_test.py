"""Reviewer-gated voter flow against isolated generated demo data only."""
import http.cookiejar
import json
import os
import urllib.error
import urllib.request

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:18080").rstrip("/")
ORIGIN = os.environ.get("PUBLIC_ORIGIN", BASE)


def client():
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))


def luhn(value):
    return sum(
        int(number) if index % 2 == 0 else int(number) * 2 - 9 if int(number) * 2 > 9 else int(number) * 2
        for index, number in enumerate(value[::-1])
    ) % 10 == 0


def mock_id(serial):
    prefix = f"9900{serial:08d}"
    return next(prefix + str(check) for check in range(10) if luhn(prefix + str(check)))


def request(opener, path, data=None, expect=200):
    headers = {"Accept": "application/json"}
    if data is not None:
        headers.update({"Content-Type": "application/json", "Origin": ORIGIN, "X-CivicCipher-Request": "1"})
    request_data = json.dumps(data).encode() if data is not None else None
    request = urllib.request.Request(BASE + path, data=request_data, headers=headers)
    try:
        with opener.open(request, timeout=20) as response:
            status = response.status
            body = json.load(response)
    except urllib.error.HTTPError as error:
        status = error.code
        body = json.load(error)
    assert status == expect, (path, status, expect, body.get("code"))
    return body


reviewer = client()
admin = client()
reviewer_password = os.environ["APP_REVIEW_PASSWORD"]
admin_id = os.environ["ADMIN_ID"]
admin_password = os.environ["ADMIN_PASSWORD"]
analyst_password = os.environ["DEMO_ANALYST_PASSWORD"]

request(reviewer, "/api/v1/reviewer/login", {"username": "reviewer", "password": reviewer_password})
assert request(reviewer, "/api/v1/context")["reviewerEnabled"]
new_voter = {"id": mock_id(1001), "province": "LIBERIA"}
assert request(reviewer, "/api/v1/voter/self-register", new_voter)["registered"]

# The browser must unlock the private portal before signing in at /staff too.
request(admin, "/api/v1/reviewer/login", {"username": "reviewer", "password": reviewer_password})
request(admin, "/api/v1/analyst/login", {"id": admin_id, "password": admin_password})
schedule = request(admin, "/api/v1/admin/schedule")
assert schedule["phase"] == "REGISTRATION_OPEN"
schedule = request(admin, "/api/v1/admin/schedule", {"version": schedule["version"], "action": "CLOSE_REGISTRATION"})
schedule = request(admin, "/api/v1/admin/schedule", {"version": schedule["version"], "action": "OPEN_VOTING"})
assert schedule["phase"] == "VOTING_OPEN"

assert request(reviewer, "/api/v1/voter/verify", new_voter)["role"] == "VOTER"
assert request(reviewer, "/api/v1/ballot", {"party": "BLUE"})["accepted"]
request(admin, "/api/v1/logout", {})
request(admin, "/api/v1/analyst/login", {"id": "90000001", "password": analyst_password})
report = request(admin, "/api/v1/results?province=LIBERIA")
assert report["participated"] == report["ballots"] == 1
assert report["reconciled"]
print("Reviewer voter flow passed: reviewer login, ID registration, voting, and staff results.")
