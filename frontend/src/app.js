import { api } from "./api.js";
import { el, button, field, heading, card, badge, notice, emptyStatus, replaceStatus, provinceName, formatNumber, formatPercent } from "./components.js";

const root=document.querySelector("#main");
const tab=location.pathname==="/staff"?"analyst":"voter";
const signOut=document.querySelector("#sign-out");
const breadcrumb=document.querySelector("#breadcrumb");
const connection=document.querySelector("#connection");
let context=null,session={role:"GUEST"},poll=null,generation=0,scope="ALL";

function setConnection(online,text) {
  connection.className="badge "+(online?"badge-success":"badge-neutral");
  connection.replaceChildren(el("span",{className:"status-dot"}),text);
}
function stopPolling(){ if(poll!==null)clearInterval(poll);poll=null;generation++; }
function name(code){ return provinceName(context.provinces,code); }
function savedTerminal(){try{return sessionStorage.getItem("dec-terminal")??"BALLOTIA";}catch{return "BALLOTIA";}}
function saveTerminal(value){try{sessionStorage.setItem("dec-terminal",value);}catch{}}
function updateShell() {
  signOut.hidden=session.role==="GUEST";
  breadcrumb.textContent=tab==="voter"?"Voting terminal":"Election analytics";
}
async function logout(){
  stopPolling();
  signOut.disabled=true;
  try{await api("/api/v1/logout",{method:"POST"});session={role:"GUEST"};render();}
  catch(error){root.prepend(notice(error.message,"error"));if(["ANALYST","ADMIN"].includes(session.role)&&tab==="analyst")renderDashboard();}
  finally{signOut.disabled=false;}
}
signOut.addEventListener("click",logout);

function stepper(active){
  return el("ol",{className:"stepper","aria-label":"Voting progress"},["Verify eligibility","Select party","Confirmation"].map((label,i)=>
    el("li",{className:i===active?"active":i<active?"complete":"", "aria-current":i===active?"step":undefined},
      el("span",{className:"step-number","aria-hidden":"true"},i<active?"✓":i+1),el("span",{},label))));
}
function renderRegistration(voterId,selected){
  breadcrumb.textContent="Voter registration";
  const id=el("input",{id:"registration-id",name:"id",type:"text",inputmode:"numeric",pattern:"[0-9]{13}",maxlength:"13",autocomplete:"off",required:true,"aria-describedby":"registration-id-hint"});
  id.value=voterId;
  const province=el("select",{id:"registration-province",name:"province",required:true},
    context.provinces.map(p=>el("option",{value:p.code},p.name)));
  province.value=selected;
  const feedback=emptyStatus();
  const back=button("Back to voting",{className:"button button-outline",onClick:()=>{
    renderVoter(voterId,selected);root.focus();
  }});
  const submit=button("Register voter",{type:"submit",className:"button button-primary"});
  const form=el("form",{className:"form-stack"},
    field("Voter ID",id,"Use only your assigned 13-digit DEC voter ID."),
    field("Ballot province",province,"You will vote in this province. Check your selection before registering."),
    feedback,submit,back);
  form.addEventListener("submit",async event=>{
    event.preventDefault();
    const body={id:id.value,province:province.value};
    submit.disabled=back.disabled=id.disabled=province.disabled=true;
    submit.textContent="Registering?";feedback.replaceChildren();
    try{
      const result=await api("/api/v1/voter/register",{method:"POST",body});
      saveTerminal(result.province);
      renderVoter(body.id,result.province,true);
      root.focus();
    }catch(error){replaceStatus(feedback,error.message);}
    finally{
      submit.disabled=back.disabled=id.disabled=province.disabled=false;
      submit.textContent="Register voter";
    }
  });
  root.replaceChildren(heading("Voter registration","Register to vote in your province."),
    el("div",{className:"narrow"},card("Confirm your details","You can select a party after verifying your registration.",form)));
  root.focus();
}
function renderVoter(voterId="",previous=savedTerminal(),registered=false){
  breadcrumb.textContent="Voting terminal";
  const province=el("select",{id:"terminal",name:"province",required:true},context.provinces.map(p=>el("option",{value:p.code},p.name)));
  if(context.provinces.some(p=>p.code===previous))province.value=previous;
  province.addEventListener("change",()=>saveTerminal(province.value));
  const id=el("input",{id:"voter-id",name:"id",type:"text",inputmode:"numeric",pattern:"[0-9]{13}",maxlength:"13",autocomplete:"off",required:true,placeholder:"13-digit voter ID","aria-describedby":"voter-id-hint"});
  id.value=voterId;
  const submit=button("Verify eligibility",{type:"submit",className:"button button-primary button-full"});
  const feedback=emptyStatus();
  if(registered)replaceStatus(feedback,"Registration successful. Verify your ID to continue to your ballot.","success");
  id.addEventListener("input",()=>feedback.replaceChildren());
  province.addEventListener("change",()=>feedback.replaceChildren());
  const form=el("form",{className:"form-stack"},field("Terminal province",province),
    field("Voter ID",id,"Enter the 13 digits on your DEC voter ID, including any leading zeros."),submit,feedback);
  form.addEventListener("submit",async event=>{
    event.preventDefault();submit.disabled=true;submit.textContent="Verifying…";feedback.replaceChildren();
    try{
      session=await api("/api/v1/voter/verify",{method:"POST",body:{id:id.value,province:province.value}});
      id.value="";render();root.focus();
    }catch(error){
      replaceStatus(feedback,error.message);
      if(error.code==="NOT_REGISTERED"){
        feedback.append(button("Register to vote",{className:"button button-outline button-full",
          onClick:()=>renderRegistration(id.value,province.value)}));
      }
    }finally{submit.disabled=false;submit.textContent="Verify eligibility";}
  });
  const regions=el("div",{className:"province-grid"},context.provinces.map((p,i)=>el("div",{className:"province-item"},el("span",{className:"province-icon","aria-hidden":"true"},["N","E","W","S"][i]),el("div",{},el("strong",{},p.name),el("small",{},p.motto)))));
  root.replaceChildren(
    heading("Voting terminal","Verify your eligibility to vote.",badge("Voter portal","success")),
    stepper(0),
    el("div",{className:"portal-grid"},
      card("Verify your eligibility","Select the province where this terminal is configured.",form),
      el("div",{className:"stack"},card("Democracy Land","Four provinces participate in this election.",regions),
        notice("Vote in the province where you are registered. Checking your ID does not cast a vote.")))
  );
}
function renderBallot(){
  let selected="";
  const feedback=emptyStatus(),submit=button("Confirm vote",{type:"submit",className:"button button-primary",disabled:true});
  const choices=el("fieldset",{className:"party-fieldset"},el("legend",{className:"sr-only"},"Choose one party"),
    context.parties.map(p=>{
      const radio=el("input",{type:"radio",name:"party",value:p.code,required:true});
      radio.addEventListener("change",()=>{selected=p.code;submit.disabled=false;});
      return el("label",{className:"party-option"},radio,el("span",{className:"party-symbol party-"+p.code.toLowerCase(),"aria-hidden":"true"},p.name.charAt(0)),el("span",{className:"party-name"},p.name),el("span",{className:"radio-visual","aria-hidden":"true"}));
    }));
  const form=el("form",{className:"form-stack"},choices,notice("Your choice is submitted only once you confirm. The dashboard displays combined counts, never your identity or individual choice."),
    el("div",{className:"button-row"},button("Cancel",{className:"button button-outline",onClick:logout}),submit),feedback);
  form.addEventListener("submit",async event=>{
    event.preventDefault();submit.disabled=true;submit.textContent="Recording…";feedback.replaceChildren();
    try{
      await api("/api/v1/ballot",{method:"POST",body:{party:selected}});
      session={...session,voted:true};selected="";render();root.focus();
    }catch(error){
      // If a network interruption hides a committed response, query the server before suggesting another submission.
      if(error.code==="NETWORK"||error.code==="ALREADY_VOTED"){
        try{
          const current=await api("/api/v1/session");
          if(current.role==="VOTER"&&current.voted){session=current;render();root.focus();return;}
        }catch{}
      }
      replaceStatus(feedback,error.message);
    }finally{submit.disabled=!selected;submit.textContent="Confirm vote";}
  });
  root.replaceChildren(heading("Choose your party","Province: "+name(session.province),badge("Eligibility verified","success")),stepper(1),
    el("div",{className:"narrow"},card("Ballot","Select one party.",form)));
}
function renderConfirmation(){
  root.replaceChildren(heading("Vote recorded","Your ballot has been accepted.",badge("Complete","success")),stepper(2),
    el("section",{className:"card confirmation"},el("span",{className:"success-icon","aria-hidden":"true"},"✓"),
      el("h2",{},"Thank you for participating"),el("p",{},"Your participation in "+name(session.province)+" has been recorded. You cannot submit another ballot."),
      button("Finish and return to terminal",{className:"button button-primary",onClick:logout})));
}
function renderAnalystLogin(){
  const id=el("input",{id:"analyst-id",name:"id",type:"text",inputmode:"numeric",pattern:"[0-9]{8}",maxlength:"8",autocomplete:"username",required:true,placeholder:"8-digit analyst ID"});
  const pass=el("input",{id:"password",name:"password",type:"password",maxlength:"256",autocomplete:"current-password",required:true,placeholder:"Password"});
  const submit=button("Sign in",{type:"submit",className:"button button-primary button-full"});
  const feedback=emptyStatus();
  const form=el("form",{className:"form-stack"},field("Analyst ID",id),field("Password",pass),submit,feedback);
  form.addEventListener("submit",async event=>{
    event.preventDefault();submit.disabled=true;submit.textContent="Signing in…";feedback.replaceChildren();
    try{session=await api("/api/v1/analyst/login",{method:"POST",body:{id:id.value,password:pass.value}});pass.value="";scope="ALL";render();root.focus();}
    catch(error){replaceStatus(feedback,error.message);pass.value="";}
    finally{submit.disabled=false;submit.textContent="Sign in";}
  });
  root.replaceChildren(heading("Election analytics","Authorised analysts and CivicCipher administrators can monitor the election."),el("div",{className:"portal-grid"},
    card("Analyst sign in","Use your DEC analyst ID and password.",form),
    card("Grand Parliament","The dashboard shows combined counts across all provinces.",el("div",{className:"feature-list"},
      ["Registered voters and turnout","Party counts and rankings","Province and overall reporting","Ballot and participation reconciliation"].map(t=>el("div",{},el("span",{"aria-hidden":"true",className:"feature-check"},"✓"),el("span",{},t)))))));
}
function metric(label,value,detail){
  return el("article",{className:"card metric"},el("p",{},label),el("strong",{},value),el("small",{},detail));
}
function partyChart(report){
  return card("Party results","Live ballot counts and shared ranks when parties tie.",
    el("div",{className:"chart-list"},report.parties.map(p=>el("div",{className:"chart-item"},
      el("div",{className:"chart-label"},el("span",{className:"party-dot party-"+p.code.toLowerCase(),"aria-hidden":"true"}),el("strong",{},p.name),el("span",{className:"rank"},"Rank "+p.rank),el("strong",{className:"chart-value"},formatNumber(p.votes))),
      el("progress",{className:"party-progress party-"+p.code.toLowerCase(),value:p.votes,max:Math.max(1,report.ballots),"aria-label":p.name+" votes: "+p.votes+" of "+report.ballots})))));
}
function participationCard(report){
  return card("Participation by province","Accepted ballots compared with the registered electorate.",
    el("div",{className:"chart-list"},report.provinces.map(p=>el("div",{className:"chart-item"},el("div",{className:"chart-label"},el("strong",{},p.name),el("strong",{className:"chart-value"},formatNumber(p.participated)+" / "+formatNumber(p.registered))),
      el("progress",{className:"turnout-progress",value:p.participated,max:Math.max(1,p.registered),"aria-label":p.name+" participation: "+p.participated+" of "+p.registered})))));
}
function reportView(report){
  return [
    el("div",{className:"metrics"},metric("Registered voters",formatNumber(report.registered),"In selected view"),metric("Votes cast",formatNumber(report.ballots),"Accepted ballots"),metric("Turnout",formatPercent(report.turnout),"Share of registered voters"),metric("Reconciliation",report.reconciled?"Matched":"Mismatch",report.reconciled?"Ballots match participation":"Review required")),
    el("div",{className:"analytics-grid"},partyChart(report),participationCard(report)),
    notice(report.reconciled?"Counts reconcile for the selected provinces.":"An inconsistency was detected between ballot and participation totals.",""+(report.reconciled?"success":"error"))
  ];
}
function renderDashboard(){
  const reportNode=el("div",{className:"stack",id:"report"});
  const status=el("p",{className:"refresh-status","aria-live":"polite"},"Loading results…");
  const select=el("select",{id:"results-region","aria-label":"Result scope"},el("option",{value:"ALL"},"Overall (all provinces)"),
    context.provinces.map(p=>el("option",{value:p.code},p.name)));
  select.value=scope;
  const refresh=button("Refresh",{className:"button button-outline"});
  const currentGeneration=++generation;
  let request=0,loading=false;
  async function load(force=false){
    if(currentGeneration!==generation||(!force&&loading))return;
    const rid=++request;loading=true;refresh.disabled=true;
    try{
      const report=await api("/api/v1/results?province="+encodeURIComponent(scope));
      if(currentGeneration!==generation||rid!==request)return;
      reportNode.replaceChildren(...reportView(report));status.textContent="Updated "+new Date(report.asOf).toLocaleTimeString("en-ZA");
      setConnection(true,"Connected");
    }catch(error){
      if(currentGeneration!==generation||rid!==request)return;
      if(error.status===401||error.status===403){session={role:"GUEST"};render();root.prepend(notice("Your session has ended. Please sign in again.","error"));return;}
      status.textContent="Results may be stale. "+error.message;
      if(!reportNode.childElementCount)reportNode.replaceChildren(notice(error.message,"error"));
    }finally{if(rid===request){loading=false;refresh.disabled=false;}}
  }
  select.addEventListener("change",()=>{scope=select.value;reportNode.replaceChildren();status.textContent="Loading results…";load(true);});
  refresh.addEventListener("click",()=>load(true));
  root.replaceChildren(heading("Election analytics","Monitor participation and party totals.",badge(session.role==="ADMIN"?"CMS administrator":"Authorised analyst","success")),
    el("div",{className:"card dashboard-toolbar"},field("Result view",select),el("div",{className:"toolbar-actions"},status,refresh)),reportNode);
  load();poll=setInterval(()=>{if(!document.hidden)load();},3000);
}
function render(){
  stopPolling();updateShell();
  if(session.role!=="GUEST" && (tab==="voter")!==(session.role==="VOTER")){
    root.replaceChildren(heading("Session in progress","Sign out of the current session before continuing."));
    return;
  }
  if(tab==="voter"){
    if(session.role==="VOTER")session.voted?renderConfirmation():renderBallot();
    else renderVoter();
  }else if(session.role==="ANALYST"||session.role==="ADMIN")renderDashboard();
  else renderAnalystLogin();
}
async function init(){
  try{
    context=await api("/api/v1/context");session=await api("/api/v1/session");
    setConnection(true,"Connected");
    render();
  }catch(error){
    setConnection(false,"Unavailable");
    root.replaceChildren(heading("Service unavailable","The voting portal needs the Java API to operate."),
      card("Connection problem",null,notice(error.message,"error"),button("Retry",{className:"button button-primary",onClick:init})));
  }
}
init();
