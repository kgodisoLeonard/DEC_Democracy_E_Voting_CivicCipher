"""Black-box tests for a fresh generated mock election; never run on a shared deployment."""
import concurrent.futures, datetime as dt, http.cookiejar, json, os, time, urllib.error, urllib.request

BASE=os.environ.get("BASE_URL","http://127.0.0.1:8080").rstrip("/")
PASSWORD=os.environ["DEMO_ANALYST_PASSWORD"]
PROVINCES=("BALLOTIA","LIBERIA","VOTARA","FRANCHISIA")
def luhn(s):
    return sum(int(n) if i%2==0 else int(n)*2-9 if int(n)*2>9 else int(n)*2 for i,n in enumerate(s[::-1]))%10==0
def mock_id(serial):
    prefix=f"9900{serial:08d}"
    return next(prefix+str(i) for i in range(10) if luhn(prefix+str(i)))
def client():
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
def request(opener,path,data=None,expect=200,guard=True,extra_headers=None):
    headers={"Accept":"application/json"}
    if data is not None:
        headers["Content-Type"]="application/json"
        if guard:headers["X-CivicCipher-Request"]="1"
    headers.update(extra_headers or {})
    req=urllib.request.Request(BASE+path, data=json.dumps(data).encode() if data is not None else None,headers=headers)
    try:
        with opener.open(req,timeout=20) as res: status=res.status;out=json.load(res)
    except urllib.error.HTTPError as err:
        status=err.code;out=json.load(err)
    assert status==expect,(path,status,expect,out.get("code"))
    return out

guest=client()
context=request(guest,"/api/v1/context")
assert context["simulation"] and not context["checksumRequired"] and context["registrationChecksumRequired"] and len(context["provinces"])==len(context["parties"])==4
assert request(guest,"/health")["status"]=="ok"
assert context["electionSchedule"]["phase"]=="REGISTRATION_OPEN"
request(guest,"/api/v1/voter/verify",{"id":mock_id(1),"province":"BALLOTIA"},expect=409)
request(guest,"/api/v1/voter/register",{"id":"123","province":"BALLOTIA"},expect=400)
request(guest,"/api/v1/voter/register",{"id":mock_id(1000),"province":"BALLOTIA"},expect=404)
request(guest,"/api/v1/voter/register",{"id":mock_id(2),"province":"VOTARA"},expect=403)
for serial,province in [(1,"BALLOTIA"),(2,"BALLOTIA"),(26,"LIBERIA"),(51,"VOTARA"),(76,"FRANCHISIA")]:
    assert request(guest,"/api/v1/voter/register",{"id":mock_id(serial),"province":province})["registered"]
request(guest,"/api/v1/voter/register",{"id":mock_id(2),"province":"BALLOTIA"},expect=409)
assert request(guest,"/api/v1/session")["role"]=="GUEST"
enroll="/api/v1/voter/self-register"
assert request(guest,enroll,{"id":"0000000000001","province":"LIBERIA"},expect=400)["code"]=="CHECKSUM"
new={"id":mock_id(1001),"province":"LIBERIA"}
assert request(guest,enroll,new)["registered"]
request(guest,enroll,dict(new,province="VOTARA"),expect=409)
assert request(guest,"/api/v1/session")["role"]=="GUEST"
print("Registration checks passed. Waiting for the voting window...",flush=True)
deadline=time.monotonic()+300
while request(guest,"/api/v1/context")["electionSchedule"]["phase"]!="VOTING_OPEN":
    assert time.monotonic()<deadline,"Voting window did not open"
    time.sleep(2)
assert request(guest,"/api/v1/voter/register",{"id":mock_id(3),"province":"BALLOTIA"},expect=409)["code"]=="REGISTRATION_NOT_OPEN"
assert request(guest,"/api/v1/voter/verify",{"id":mock_id(3),"province":"BALLOTIA"},expect=403)["code"]=="PRE_REGISTRATION_REQUIRED"
request(guest,enroll,dict(new,id=mock_id(1003)),expect=409)
assert request(guest,"/api/v1/voter/verify",new)["role"]=="VOTER"
request(guest,"/api/v1/logout",{})
request(guest,"/api/v1/results",expect=401)
request(guest,"/api/v1/ballot",{"party":"RED"},expect=401)
request(guest,"/api/v1/voter/verify",{"id":"123","province":"BALLOTIA"},expect=400)
request(guest,"/api/v1/voter/verify",{"id":mock_id(1000),"province":"BALLOTIA"},expect=404)
request(guest,"/api/v1/voter/verify",{"id":mock_id(2),"province":"VOTARA"},expect=403)
request(guest,"/api/v1/voter/verify",{"id":mock_id(1),"province":"BALLOTIA"},expect=403,guard=False)
request(guest,"/api/v1/voter/verify",{"id":mock_id(1),"province":"BALLOTIA"},expect=403,extra_headers={"Origin":"https://invalid.example"})
voters=[client() for _ in range(8)]
# Separate valid sessions race on a single voter; only one transaction may succeed.
for voter in voters:
    assert request(voter,"/api/v1/voter/verify",{"id":mock_id(1),"province":"BALLOTIA"})["province"]=="BALLOTIA"
request(voters[0],"/api/v1/results",expect=403)
request(voters[0],"/api/v1/analyst/login",{"id":"90000001","password":PASSWORD},expect=403)
request(voters[0],"/api/v1/ballot",{"party":"INVALID"},expect=400)
def cast(voter):
    try:
        request(voter,"/api/v1/ballot",{"party":"RED"})
        return 200
    except AssertionError as e:
        assert e.args[0][1]==409,e
        return 409
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
    results=list(pool.map(cast,voters))
assert results.count(200)==1 and results.count(409)==7
assert request(voters[0],"/api/v1/session")["voted"]
request(guest,"/api/v1/voter/verify",{"id":mock_id(1),"province":"BALLOTIA"},expect=409)
# Cast one vote in the other provinces.
for serial,province,party in [(26,"LIBERIA","BLUE"),(51,"VOTARA","GOLD"),(76,"FRANCHISIA","GREEN")]:
    voter=client();request(voter,"/api/v1/voter/verify",{"id":mock_id(serial),"province":province})
    assert request(voter,"/api/v1/ballot",{"party":party})["accepted"]
    request(voter,"/api/v1/logout",{})
analyst=client()
request(analyst,"/api/v1/analyst/login",{"id":"90000001","password":"invalid"},expect=401)
assert request(analyst,"/api/v1/analyst/login",{"id":"90000001","password":PASSWORD})["role"]=="ANALYST"
request(analyst,"/api/v1/voter/verify",{"id":mock_id(2),"province":"BALLOTIA"},expect=403)
request(analyst,"/api/v1/ballot",{"party":"RED"},expect=403)
for province in PROVINCES:
    r=request(analyst,"/api/v1/results?province="+province)
    assert r["registered"]==(26 if province=="LIBERIA" else 25) and r["participated"]==r["ballots"]==1 and r["reconciled"] and len(r["parties"])==4
overall=request(analyst,"/api/v1/results?province=ALL")
assert overall["preRegistered"]==6 and overall["registered"]==101 and overall["participated"]==overall["ballots"]==4 and overall["reconciled"]
assert [p["votes"] for p in overall["parties"]]==[1]*4 and [p["rank"] for p in overall["parties"]]==[1]*4
# The reporting payload only has aggregate keys, no identity fields.
assert set(overall)=={"scope","registered","preRegistered","participated","ballots","turnout","reconciled","parties","provinces","asOf"}
assert all(set(p)=={"code","name","color","votes","rank"} for p in overall["parties"])
request(analyst,"/api/v1/admin/schedule",expect=403)
request(analyst,"/api/v1/admin/schedule",{"version":0,"action":"OPEN_VOTING"},expect=403)
request(analyst,"/api/v1/logout",{});request(analyst,"/api/v1/results",expect=401)
if os.environ.get("ADMIN_ID"):
    admin=client()
    assert request(admin,"/api/v1/analyst/login",{"id":os.environ["ADMIN_ID"],"password":os.environ["ADMIN_PASSWORD"]})["role"]=="ADMIN"
    assert request(admin,"/api/v1/results")["ballots"]==4
    schedule=request(admin,"/api/v1/admin/schedule")
    assert schedule["phase"]=="VOTING_OPEN"
    dates={k:schedule[k] for k in ("registrationOpensAt","registrationClosesAt","votingOpensAt","votingClosesAt")}
    dates["votingClosesAt"]=(dt.datetime.fromisoformat(dates["votingClosesAt"].replace("Z","+00:00"))+dt.timedelta(minutes=10)).isoformat()
    changed=request(admin,"/api/v1/admin/schedule",{"version":schedule["version"],"action":"SAVE",**dates})
    assert changed["version"]==schedule["version"]+1 and changed["phase"]=="VOTING_OPEN"
    assert request(guest,"/api/v1/context")["electionSchedule"]["version"]==changed["version"]
print("HTTP integration passed: eligibility, province restriction, concurrent duplicate rejection, role separation, four province/overall reports and reconciliation.")
