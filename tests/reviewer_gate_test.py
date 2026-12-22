"""Run against isolated generated/demo data only; no votes or registrations are submitted."""
import http.cookiejar
import json
import os
import urllib.error
import urllib.request

BASE=os.environ.get("BASE_URL","http://127.0.0.1:18080").rstrip("/")
SECRET=os.environ["APP_REVIEW_PASSWORD"]
opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def request(path,data=None,expect=200,extra_headers=None):
    headers={"Accept":"application/json"}
    if data is not None:
        headers.update({"Content-Type":"application/json","X-CivicCipher-Request":"1","Origin":os.environ.get("PUBLIC_ORIGIN",BASE)})
    headers.update(extra_headers or {})
    req=urllib.request.Request(BASE+path,data=json.dumps(data).encode() if data is not None else None,headers=headers)
    try:
        with opener.open(req,timeout=20) as res:
            status=res.status;response=json.load(res);cookies=res.headers.get_all("Set-Cookie") or []
    except urllib.error.HTTPError as e:
        status=e.code;response=json.load(e);cookies=[]
    assert status==expect,(status,expect,response.get("code"))
    return response,cookies

assert request("/health")[0]["status"]=="ok"
assert request("/api/v1/context",expect=401)[0]["code"]=="REVIEW_REQUIRED"
assert request("/api/v1/results",expect=401)[0]["code"]=="REVIEW_REQUIRED"
assert request("/api/v1/reviewer/login",{"username":"reviewer","password":"incorrect-password"},401)[0]["code"]=="REVIEW_INVALID"
_,cookies=request("/api/v1/reviewer/login",{"username":"reviewer","password":SECRET})
review_cookie=next(c for c in cookies if c.startswith("cc_review="))
assert "HttpOnly" in review_cookie and "SameSite=Strict" in review_cookie
assert request("/api/v1/context")[0]["reviewerEnabled"]
assert request("/api/v1/results",expect=401)[0]["code"]=="SIGN_IN"
assert request("/api/v1/session")[0]["role"]=="GUEST"
request("/api/v1/analyst/login",{"id":"90000001","password":os.environ["DEMO_ANALYST_PASSWORD"]})
assert request("/api/v1/results")[0]["registered"]==100
request("/api/v1/reviewer/logout",{})
assert request("/api/v1/context",expect=401)[0]["code"]=="REVIEW_REQUIRED"
assert request("/api/v1/context",expect=401,extra_headers={"Cookie":"cc_review=invalid"})[0]["code"]=="REVIEW_REQUIRED"
print("Reviewer gate passed: API protection, invalid login, signed session, separate analyst roles, logout and invalid token rejection.")
