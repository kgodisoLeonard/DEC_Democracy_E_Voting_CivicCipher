// Executes the shipping UI against real API responses with a minimal DOM double.
// This verifies browser event/data wiring, not visual layout or a real browser.
import assert from "node:assert/strict";
process.env.TZ="Africa/Johannesburg";
class Element {
  constructor(tag){this.tagName=tag;this.children=[];this.attrs={};this.events={};this.className="";this.disabled=false;this.hidden=false;this.value="";this._text="";this.classList={toggle: (name,on)=>{
    const values=new Set(this.className.split(/\s+/).filter(Boolean));on?values.add(name):values.delete(name);this.className=[...values].join(" ");
  }};}
  get textContent(){return this._text+this.children.map(c=>c.textContent??String(c)).join("");}
  set textContent(value){this._text=String(value);this.children=[];}
  get id(){return this.attrs.id??"";}
  get childElementCount(){return this.children.filter(x=>x instanceof Element).length;}
  setAttribute(k,v){this.attrs[k]=String(v);if(k==="disabled")this.disabled=true;if(k==="value")this.value=String(v);}
  addEventListener(k,fn){(this.events[k]??=[]).push(fn);}
  append(...c){this.children.push(...c);if(this.tagName==="select"&&!this.value){const first=c.find(x=>x.tagName==="option");if(first)this.value=first.value;}}
  prepend(...c){this.children.unshift(...c);}
  replaceChildren(...c){this._text="";this.children=[...c];}
  focus(){}
  async trigger(k){for(const fn of this.events[k]??[])await fn({preventDefault(){},target:this});}
}
const selectors=new Map(["#main","#sign-out","#breadcrumb","#connection"].map(id=>[id,new Element(id.includes("nav")||id.includes("sign")?"button":"div")]));
globalThis.Node=Element;
globalThis.document={createElement:tag=>new Element(tag),createTextNode:text=>({textContent:String(text)}),querySelector:s=>selectors.get(s),hidden:false};
globalThis.sessionStorage={getItem:()=>null,setItem:()=>{}};
const originalFetch=globalThis.fetch;
let cookie="";
const base=(process.env.BASE_URL??"http://127.0.0.1:3000").replace(/\/$/,"");
globalThis.fetch=async(path,opt={})=>{
  const headers=new Headers(opt.headers);
  if(cookie)headers.set("Cookie",cookie);
  if(opt.method==="POST")headers.set("Origin",base);
  const res=await originalFetch(base+path,{...opt,headers});
  const setCookie=res.headers.get("set-cookie");
  if(setCookie)cookie=setCookie.split(";")[0];
  return res;
};
const root=selectors.get("#main");
function descendants(node){return [node,...(node.children??[]).flatMap(descendants)];}
function find(pred){const v=descendants(root).find(pred);assert.ok(v,root.textContent);return v;}
function byId(id){return find(x=>x.id===id);}
function byTag(tag){return find(x=>x.tagName===tag);}
function byText(text){return find(x=>x.tagName==="button"&&x.textContent===text);}
async function waitFor(fn){for(let i=0;i<100;i++){if(fn())return;await new Promise(r=>setTimeout(r,70));}throw Error("Wait timed out: "+root.textContent);}
function generated(n){
 const prefix="9900"+String(n).padStart(8,"0");
 return Array.from({length:10},(_,i)=>prefix+i).find(s=>[...s].reverse().reduce((sum,x,i)=>sum+(i%2?+x*2>9?+x*2-9:+x*2:+x),0)%10===0);
}
try{
 globalThis.location={pathname:"/"};
 await import("../frontend/src/app.js");
 await waitFor(()=>root.textContent.includes("Verify your eligibility"));
 byId("terminal").value="VOTARA";byId("voter-id").value=generated(1002);
 await byTag("form").trigger("submit");
 await byText("Register to vote").trigger("click");
 assert.equal(byId("registration-id").value,generated(1002));
 assert.equal(byId("registration-province").value,"VOTARA");
 await byText("Back to voting").trigger("click");
 await byTag("form").trigger("submit");
 await byText("Register to vote").trigger("click");
 byId("registration-id").value="0000000000001";
 await byTag("form").trigger("submit");
 assert.match(root.textContent,/failed the registration check/);
 byId("registration-id").value=generated(1002);
 byId("registration-province").value="LIBERIA";
 await byTag("form").trigger("submit");
 assert.match(root.textContent,/Registration successful/);
 assert.equal(byId("terminal").value,"LIBERIA");
 assert.equal(byId("voter-id").value,generated(1002));
 await byTag("form").trigger("submit");
 assert.match(root.textContent,/Select one party/);
 await byText("Cancel").trigger("click");
 byId("terminal").value="VOTARA";byId("voter-id").value=generated(2);
 await byTag("form").trigger("submit");
 assert.match(root.textContent,/registered in another province/);
 assert.doesNotMatch(root.textContent,/Register to vote/);
 byId("terminal").value="BALLOTIA";
 await byTag("form").trigger("submit");
 assert.match(root.textContent,/Select one party/);
 const radio=find(x=>x.tagName==="input"&&x.attrs.value==="BLUE");
 await radio.trigger("change");
 await byTag("form").trigger("submit");
 assert.match(root.textContent,/Vote recorded/);
 await byText("Finish and return to terminal").trigger("click");
 assert.doesNotMatch(root.textContent,/analyst|admin|mock|synthetic|test ID/i);
 globalThis.location.pathname="/staff";
 selectors.set("#sign-out",new Element("button"));
 await import("../frontend/src/app.js?staff");
 await waitFor(()=>root.textContent.includes("Analyst sign in"));
 byId("analyst-id").value="90000001";byId("password").value=process.env.DEMO_ANALYST_PASSWORD;
 await byTag("form").trigger("submit");
 await waitFor(()=>root.textContent.includes("Party results"));
 assert.match(root.textContent,/Registered voters/);
 byId("results-region").value="BALLOTIA";await byId("results-region").trigger("change");
 await waitFor(()=>root.textContent.includes("25"));
 globalThis.location.pathname="/";
 selectors.set("#sign-out",new Element("button"));
 await import("../frontend/src/app.js?voter-return");
 await waitFor(()=>root.textContent.includes("Session in progress"));
 assert.doesNotMatch(root.textContent,/Party results|analyst|admin/i);
 await selectors.get("#sign-out").trigger("click");
 assert.match(root.textContent,/Verify your eligibility/);
 globalThis.location.pathname="/staff";
 await import("../frontend/src/app.js?staff-return");
 await waitFor(()=>root.textContent.includes("Analyst sign in"));
 assert.match(root.textContent,/Analyst sign in/);
 console.log("Frontend contract passed (real API + DOM double): wrong province, ballot confirmation, login, dashboard filter, logout.");
 process.exit(0);
}catch(error){
 console.error(error);process.exit(1);
}
