"""Admin lifecycle test against a disposable generated, initially unscheduled election."""
import datetime as dt
import http.cookiejar
import json
import os
import urllib.error
import urllib.request

BASE=os.environ.get("BASE_URL","http://127.0.0.1:18082").rstrip("/")
ENDPOINT="/api/v1/admin/schedule"

def client():
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def request(opener,path,data=None,expect=200,guard=True):
    headers={"Accept":"application/json"}
    if data is not None:
        headers["Content-Type"]="application/json"
        if guard: headers["X-CivicCipher-Request"]="1"
    req=urllib.request.Request(BASE+path,data=json.dumps(data).encode() if data is not None else None,headers=headers)
    try:
        with opener.open(req,timeout=20) as res: status=res.status;out=json.load(res)
    except urllib.error.HTTPError as err:
        status=err.code;out=json.load(err)
    assert status==expect,(path,status,expect,out.get("code"))
    return out

def mock_id(serial):
    prefix=f"9900{serial:08d}"
    def valid(s):
        return sum(int(n) if i%2==0 else int(n)*2-9 if int(n)*2>9 else int(n)*2 for i,n in enumerate(s[::-1]))%10==0
    return next(prefix+str(i) for i in range(10) if valid(prefix+str(i)))

guest,analyst,admin=client(),client(),client()
assert request(guest,"/api/v1/context")["electionSchedule"]["phase"]=="UNSCHEDULED"
request(guest,ENDPOINT,expect=401)
request(guest,ENDPOINT,{"action":"OPEN_REGISTRATION","version":0},expect=401)
assert request(analyst,"/api/v1/analyst/login",{"id":"90000001","password":os.environ["DEMO_ANALYST_PASSWORD"]})["role"]=="ANALYST"
request(analyst,ENDPOINT,expect=403)
request(analyst,ENDPOINT,{"action":"OPEN_REGISTRATION","version":0},expect=403)
assert request(admin,"/api/v1/analyst/login",{"id":os.environ["ADMIN_ID"],"password":os.environ["ADMIN_PASSWORD"]})["role"]=="ADMIN"
state=request(admin,ENDPOINT)
assert state["version"]==0
request(admin,ENDPOINT,{"action":"OPEN_REGISTRATION","version":0},expect=409)
now=dt.datetime.now(dt.timezone.utc).replace(microsecond=0)
dates={key:(now+dt.timedelta(minutes=mins)).isoformat() for key,mins in [
    ("registrationOpensAt",2),("registrationClosesAt",60),("votingOpensAt",120),("votingClosesAt",180)]}
request(admin,ENDPOINT,{"version":0,"action":"SAVE",**{**dates,"votingClosesAt":dates["registrationOpensAt"]}},expect=400)
request(admin,ENDPOINT,{"version":0,"action":"SAVE",**dates},expect=403,guard=False)
state=request(admin,ENDPOINT,{"version":0,"action":"SAVE",**dates})
assert state["version"]==1 and state["phase"]=="BEFORE_REGISTRATION"
request(admin,ENDPOINT,{"version":0,"action":"OPEN_REGISTRATION"},expect=409)
request(admin,ENDPOINT,{"version":1,"action":"OPEN_VOTING"},expect=409)
state=request(admin,ENDPOINT,{"version":1,"action":"OPEN_REGISTRATION"})
assert state["phase"]=="REGISTRATION_OPEN" and state["version"]==2
assert request(guest,"/api/v1/context")["electionSchedule"]["version"]==2
voter={"id":mock_id(1),"province":"BALLOTIA"}
assert request(guest,"/api/v1/voter/register",voter)["registered"]
enroll="/api/v1/voter/self-register"
new={"id":mock_id(1001),"province":"BALLOTIA"}
assert request(guest,enroll,new)["registered"]
request(guest,enroll,new,expect=409)
request(guest,"/api/v1/voter/verify",voter,expect=409)
before=state["registrationOpensAt"]
request(admin,ENDPOINT,{"version":2,"action":"SAVE",**dates},expect=409)
state=request(admin,ENDPOINT,{"version":2,"action":"CLOSE_REGISTRATION"})
assert state["phase"]=="REGISTRATION_CLOSED" and state["registrationOpensAt"]==before
request(guest,"/api/v1/voter/register",{"id":mock_id(2),"province":"BALLOTIA"},expect=409)
request(guest,enroll,{"id":mock_id(1002),"province":"BALLOTIA"},expect=409)
request(admin,ENDPOINT,{"version":3,"action":"OPEN_REGISTRATION"},expect=409)
state=request(admin,ENDPOINT,{"version":3,"action":"OPEN_VOTING"})
assert state["phase"]=="VOTING_OPEN" and state["version"]==4
request(guest,"/api/v1/voter/verify",{"id":mock_id(2),"province":"BALLOTIA"},expect=403)
assert request(guest,"/api/v1/voter/verify",voter)["role"]=="VOTER"
state=request(admin,ENDPOINT,{"version":4,"action":"CLOSE_VOTING"})
assert state["phase"]=="ELECTION_CLOSED" and state["version"]==5
request(guest,"/api/v1/ballot",{"party":"RED"},expect=409)
request(admin,ENDPOINT,{"version":5,"action":"OPEN_VOTING"},expect=409)
assert request(analyst,"/api/v1/results")["ballots"]==0
print("Staff schedule HTTP test passed: role isolation, date validation, stale-version rejection, registration/voting gates and irreversible closure.")
