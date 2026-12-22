// Opt-in check for an existing analyst. Only login and logout change session state.
import assert from "node:assert/strict";
const {ANALYST_ID:id, ANALYST_PASSWORD:password, REVIEW_PASSWORD:review} = process.env;
const target = process.argv[2];
assert(["local", "render"].includes(target), "Specify local or render");
const hosted = target === "render";
const origin = hosted ? "https://civiccipher.onrender.com" : "http://localhost:3000";
assert(id && password && (!hosted || review), "Missing analyst or reviewer settings");
const auth = hosted ? {Authorization:"Basic "+Buffer.from("reviewer:"+review).toString("base64")} : {};
let cookie = "";
async function request(path, status, body) {
  const headers = {...auth};
  if (cookie) headers.Cookie = cookie;
  if (body) Object.assign(headers, {Origin:origin, "Content-Type":"application/json", "X-CivicCipher-Request":"1"});
  const res = await fetch(origin+path, {
    method:body ? "POST" : "GET", headers, redirect:"error",
    signal:AbortSignal.timeout(90000), body:JSON.stringify(body)
  });
  assert.equal(res.status,status,target+" "+path+" HTTP "+res.status);
  return res;
}
const health = await (await fetch(origin+"/health", {redirect:"error",signal:AbortSignal.timeout(120000)})).json();
assert(health.status==="ok" && health.storage==="postgresql");
assert((await (await request("/staff",200)).text()).includes("CivicCipher"));
await request("/api/v1/results",401);
const login = await request("/api/v1/analyst/login",200,{id,password});
const session = login.headers.get("set-cookie");
assert(session?.startsWith("cc_session="));
cookie = session.split(";")[0];
try {
  assert.equal((await login.json()).role,"ANALYST");
  if (hosted) assert(/; Secure/i.test(session));
  for (const scope of ["","?province=BALLOTIA"]) {
    const report = await (await request("/api/v1/results"+scope,200)).json();
    assert(report.reconciled && report.registered===(scope ? 25 : 100));
  }
} finally {
  await request("/api/v1/logout",200,{});
}
// Reuse the old cookie to verify server-side invalidation.
await request("/api/v1/results",401);
console.log(target+" passed: PostgreSQL, analyst login, overall and provincial reports, logout");
