"""Black-box tests for a fresh generated mock election; never run on a shared deployment."""
import concurrent.futures, http.cookiejar, json, os, urllib.error, urllib.request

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
request(guest,"/api/v1/results",expect=401)
request(guest,"/api/v1/ballot",{"party":"RED"},expect=401)
request(guest,"/api/v1/voter/verify",{"id":"123","province":"BALLOTIA"},expect=400)
request(guest,"/api/v1/voter/verify",{"id":mock_id(1000),"province":"BALLOTIA"},expect=404)
request(guest,"/api/v1/voter/verify",{"id":mock_id(1),"province":"VOTARA"},expect=403)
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
    assert r["registered"]==25 and r["participated"]==r["ballots"]==1 and r["reconciled"] and len(r["parties"])==4
overall=request(analyst,"/api/v1/results?province=ALL")
assert overall["registered"]==100 and overall["participated"]==overall["ballots"]==4 and overall["reconciled"]
assert [p["votes"] for p in overall["parties"]]==[1]*4 and [p["rank"] for p in overall["parties"]]==[1]*4
# The reporting payload only has aggregate keys, no identity fields.
assert set(overall)=={"scope","registered","participated","ballots","turnout","reconciled","parties","provinces","asOf"}
assert all(set(p)=={"code","name","color","votes","rank"} for p in overall["parties"])
registration="/api/v1/voter/register"
new={"id":mock_id(1001),"province":"LIBERIA"}
bad=dict(new,id="0000000000001")
assert not luhn(bad["id"])
assert request(guest,"/api/v1/voter/verify",bad,expect=404)["code"]=="NOT_REGISTERED"
assert request(guest,registration,bad,expect=400)["code"]=="CHECKSUM"
assert request(guest,"/api/v1/voter/verify",bad,expect=404)["code"]=="NOT_REGISTERED"
request(analyst,registration,new,expect=403)
request(guest,registration,new,guard=False,expect=403)
for invalid in [dict(new,id="123"),dict(new,province="UNKNOWN"),dict(new,party="RED")]:
    request(guest,registration,invalid,expect=400)
request(guest,registration,dict(new,id=mock_id(26)),expect=409)
assert request(guest,registration,new)=={"registered":True,"province":"LIBERIA"}
assert request(guest,"/api/v1/session")["role"]=="GUEST"
request(guest,registration,dict(new,province="VOTARA"),expect=409)
request(guest,"/api/v1/voter/verify",dict(new,province="VOTARA"),expect=403)
assert request(guest,"/api/v1/voter/verify",new)["role"]=="VOTER"
request(guest,registration,new,expect=403)
request(guest,"/api/v1/logout",{})
after=request(analyst,"/api/v1/results")
assert after["registered"]==101 and after["ballots"]==after["participated"]==4 and after["reconciled"]
request(analyst,"/api/v1/logout",{});request(analyst,"/api/v1/results",expect=401)
if os.environ.get("ADMIN_ID"):
    admin=client()
    assert request(admin,"/api/v1/analyst/login",{"id":os.environ["ADMIN_ID"],"password":os.environ["ADMIN_PASSWORD"]})["role"]=="ADMIN"
    assert request(admin,"/api/v1/results")["ballots"]==4
print("HTTP integration passed: eligibility, province restriction, concurrent duplicate rejection, role separation, four province/overall reports and reconciliation.")
