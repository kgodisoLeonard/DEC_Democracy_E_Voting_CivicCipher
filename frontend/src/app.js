import { api as rawApi } from "./api.js";
import { el, button, field, heading, card, badge, notice, emptyStatus, replaceStatus, provinceName, formatNumber, formatPercent } from "./components.js";

const root=document.querySelector("#main");
const tab=location.pathname==="/staff"?"analyst":"voter";
const signOut=document.querySelector("#sign-out");
const reviewLock=document.querySelector("#review-lock");
const breadcrumb=document.querySelector("#breadcrumb");
const connection=document.querySelector("#connection");
let context=null,session={role:"GUEST"},poll=null,generation=0,scope="ALL";

async function api(path,options){
  try{return await rawApi(path,options);}
  catch(error){
    if(error.code==="REVIEW_REQUIRED"){context=null;session={role:"GUEST"};renderReviewerLogin();}
    throw error;
  }
}
async function lockReview(){
  try{await rawApi("/api/v1/reviewer/logout",{method:"POST"});context=null;session={role:"GUEST"};renderReviewerLogin();}
  catch(error){root.prepend(notice(error.message,"error"));}
}
function authLayout(title,description,form,extra,reviewer=false){
  root.className="content auth-content";
  root.replaceChildren(el("section",{className:"auth-shell"},
    el("div",{className:"auth-map"},
      el("div",{className:"auth-map-brand"},el("span",{className:"brand-mark","aria-hidden":"true"},"✓"),el("div",{},el("strong",{},"CivicCipher"),el("small",{},"Democracy Land Electoral Commission"))),
      el("div",{className:"auth-map-caption"},el("h2",{},"The Cradle of Choice"),el("p",{},"Ballotia · Democracy Land"))),
    el("div",{className:"auth-panel"},
      el("div",{className:"auth-panel-inner"},
        el("div",{className:"auth-title"},el("h1",{},title),el("p",{},description)),
        form,extra,
        ...(!reviewer&&context?.reviewerEnabled?[button("Lock review portal",{className:"button button-outline button-full",onClick:lockReview})]:[]),
        el("p",{className:"auth-footer"},"CivicCipher · DEC election portal")))));
}
function renderReviewerLogin(){
  stopPolling();
  signOut.hidden=true;
  if(reviewLock)reviewLock.hidden=true;
  setConnection(true,"Sign-in required");
  const user=el("input",{id:"review-username",name:"username",type:"text",maxlength:"64",autocomplete:"username",required:true,placeholder:"Reviewer username"});
  const pass=el("input",{id:"review-password",name:"password",type:"password",maxlength:"128",autocomplete:"current-password",required:true,placeholder:"Enter your password"});
  const submit=button("Sign in",{type:"submit",className:"button button-primary button-full"});
  const feedback=emptyStatus();
  const form=el("form",{className:"form-stack"},field("Username",user),field("Password",pass),submit,feedback);
  form.addEventListener("submit",async event=>{
    event.preventDefault();submit.disabled=true;submit.textContent="Signing in…";feedback.replaceChildren();
    try{
      await rawApi("/api/v1/reviewer/login",{method:"POST",body:{username:user.value.trim(),password:pass.value}});
      pass.value="";
      try{await loadSession();}
      catch(error){
        if(error.code==="REVIEW_REQUIRED"){
          replaceStatus(feedback,"Sign-in was accepted, but the session was not retained. Use the official HTTPS address and allow site cookies.");
          return;
        }
        throw error;
      }
      root.focus();
    }catch(error){replaceStatus(feedback,error.message);pass.value="";}
    finally{submit.disabled=false;submit.textContent="Sign in";}
  });
  authLayout("Welcome to CivicCipher","Sign in with your invited reviewer account.",form,notice("Private demonstration access. Use only your assigned DEC credentials."),true);
}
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
  if(reviewLock)reviewLock.hidden=!context?.reviewerEnabled;
  breadcrumb.textContent=tab==="voter"?"Voting terminal":"Election analytics";
}
async function logout(){
  stopPolling();
  signOut.disabled=true;
  try{await api("/api/v1/logout",{method:"POST"});session={role:"GUEST"};render();}
  catch(error){if(error.code!=="REVIEW_REQUIRED"){root.prepend(notice(error.message,"error"));if(["ANALYST","ADMIN"].includes(session.role)&&tab==="analyst")renderDashboard();}}
  finally{signOut.disabled=false;}
}
signOut.addEventListener("click",logout);
reviewLock?.addEventListener("click",lockReview);

function stepper(active){
  return el("ol",{className:"stepper","aria-label":"Voting progress"},["Verify eligibility","Select party","Confirmation"].map((label,i)=>
    el("li",{className:i===active?"active":i<active?"complete":"", "aria-current":i===active?"step":undefined},
      el("span",{className:"step-number","aria-hidden":"true"},i<active?"✓":i+1),el("span",{},label))));
}
function scheduleCard(){
  const schedule=context.electionSchedule;
  const date=value=>value?new Date(value).toLocaleString("en-ZA",{timeZone:"Africa/Johannesburg",dateStyle:"medium",timeStyle:"short"}):"Not configured";
  return card("Election schedule","South African time (SAST)",el("dl",{className:"schedule-list"},
    ...[["Registration opens",schedule.registrationOpensAt],["Registration closes",schedule.registrationClosesAt],["Voting opens",schedule.votingOpensAt],["Voting closes",schedule.votingClosesAt]].flatMap(([label,value])=>[el("dt",{},label),el("dd",{},date(value))])));
}
function renderClosed(){
  const explanations={UNSCHEDULED:"Election dates have not been configured.",BEFORE_REGISTRATION:"Registration has not started.",REGISTRATION_CLOSED:"Registration has closed. Return when voting opens.",ELECTION_CLOSED:"Voting has ended."};
  const description=explanations[context.electionSchedule.phase]??"The election is not open.";
  if(session.role==="GUEST")authLayout("Election status",description,scheduleCard(),null);
  else root.replaceChildren(heading("Election status",description),scheduleCard());
}
function renderVoter(registration=false,details=null,success=""){
  const enrolling=registration && details!==null;
  const action=enrolling?"Confirm registration":registration?"Register voter ID":"Verify eligibility";
  const province=el("select",{id:"terminal",name:"province",required:true},context.provinces.map(p=>el("option",{value:p.code},p.name)));
  const previous=details?.province??savedTerminal();
  if(context.provinces.some(p=>p.code===previous))province.value=previous;
  province.addEventListener("change",()=>saveTerminal(province.value));
  const id=el("input",{id:"voter-id",name:"id",type:"text",inputmode:"numeric",pattern:"[0-9]{13}",maxlength:"13",autocomplete:"off",required:true,placeholder:"13-digit voter ID","aria-describedby":"voter-id-hint"});
  id.value=details?.id??"";
  const submit=button(action,{type:"submit",className:"button button-primary button-full"});
  const feedback=emptyStatus();
  if(success)replaceStatus(feedback,success,"success");
  id.addEventListener("input",()=>feedback.replaceChildren());
  const form=el("form",{className:"form-stack"},field(enrolling?"Ballot province":"Terminal province",province),
    field("Voter ID",id,"Enter the 13 digits on your DEC voter ID, including any leading zeros."),submit,feedback);
  if(enrolling)form.append(button("Back",{className:"button button-outline",onClick:()=>{if(!submit.disabled)renderVoter(true);}}));
  form.addEventListener("submit",async event=>{
    event.preventDefault();submit.disabled=true;submit.textContent=registration?"Registering…":"Verifying…";feedback.replaceChildren();
    try{
      const result=await api(enrolling?"/api/v1/voter/self-register":registration?"/api/v1/voter/register":"/api/v1/voter/verify",{method:"POST",body:{id:id.value,province:province.value}});
      id.value="";
      if(enrolling){saveTerminal(result.province);renderVoter(true,null,result.message);root.focus();}
      else if(registration){replaceStatus(feedback,result.message,"success");}
      else{session=result;render();root.focus();}
    }catch(error){
      replaceStatus(feedback,error.message);
      if(registration&&!enrolling&&error.code==="NOT_REGISTERED"){
        feedback.append(button("Register to vote",{className:"button button-outline button-full",
          onClick:()=>{renderVoter(true,{id:id.value,province:province.value});root.focus();}}));
      }
    }finally{submit.disabled=false;submit.textContent=action;}
  });
  authLayout(enrolling?"Confirm your voter ID and province":registration?"Register your voter ID":"Verify your eligibility",
    registration?"Complete registration before the voting period begins.":"Enter your DEC voter ID and assigned province.",
    form,el("div",{className:"auth-schedule"},scheduleCard(),
      notice(registration?"Registration does not cast a vote. Return during the voting window.":"Checking your ID does not cast a vote.")));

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
  const id=el("input",{id:"analyst-id",name:"id",type:"text",inputmode:"numeric",pattern:"[0-9]{8}",maxlength:"8",autocomplete:"username",required:true,placeholder:"8-digit staff ID"});
  const pass=el("input",{id:"password",name:"password",type:"password",maxlength:"256",autocomplete:"current-password",required:true,placeholder:"Password"});
  const submit=button("Sign in",{type:"submit",className:"button button-primary button-full"});
  const feedback=emptyStatus();
  const form=el("form",{className:"form-stack"},field("Staff ID",id),field("Password",pass),submit,feedback);
  form.addEventListener("submit",async event=>{
    event.preventDefault();submit.disabled=true;submit.textContent="Signing in…";feedback.replaceChildren();
    try{session=await api("/api/v1/analyst/login",{method:"POST",body:{id:id.value,password:pass.value}});pass.value="";scope="ALL";render();root.focus();}
    catch(error){replaceStatus(feedback,error.message);pass.value="";}
    finally{submit.disabled=false;submit.textContent="Sign in";}
  });
  authLayout("Analyst sign in","Sign in with your DEC staff ID and password.",form,
    notice("Analysts view combined statistics. Administrators can also manage election dates."));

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
    el("div",{className:"metrics"},metric("Registered voters",formatNumber(report.registered),"Eligible voter roll"),metric("Pre-registered",formatNumber(report.preRegistered),"Completed pre-registration"),metric("Votes cast",formatNumber(report.ballots),"Accepted ballots"),metric("Turnout",formatPercent(report.turnout),"Share of registered voters"),metric("Reconciliation",report.reconciled?"Matched":"Mismatch",report.reconciled?"Ballots match participation":"Review required")),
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
  root.replaceChildren(heading("Election analytics","Monitor participation and party totals.",el("div",{className:"staff-heading-actions"},badge(session.role==="ADMIN"?"CMS administrator":"Authorised analyst","success"),
      session.role==="ADMIN"?button("Election settings",{id:"election-settings",className:"button button-primary",onClick:renderScheduleSettings}):null)),
    el("div",{className:"card dashboard-toolbar"},field("Result view",select),el("div",{className:"toolbar-actions"},status,refresh)),reportNode);
  load();poll=setInterval(()=>{if(!document.hidden)load();},3000);
}
const scheduleFields=[
  ["registrationOpensAt","Registration opens"],["registrationClosesAt","Registration closes"],
  ["votingOpensAt","Voting opens"],["votingClosesAt","Voting closes"]
];
const phaseLabels={UNSCHEDULED:"Not configured",BEFORE_REGISTRATION:"Scheduled",REGISTRATION_OPEN:"Registration open",
  REGISTRATION_CLOSED:"Registration closed",VOTING_OPEN:"Voting open",ELECTION_CLOSED:"Election ended"};
const quickActions={
  BEFORE_REGISTRATION:["OPEN_REGISTRATION","Open registration now","Open the voter registration panel immediately?"],
  REGISTRATION_OPEN:["CLOSE_REGISTRATION","Close registration now","Close registration now? New registrations will no longer be accepted."],
  REGISTRATION_CLOSED:["OPEN_VOTING","Open voting now","Open voting now? Only eligible pre-registered voters can vote."],
  VOTING_OPEN:["CLOSE_VOTING","Close voting now","Close voting now? This ends the election and cannot be undone."]
};
// SAST is UTC+02:00 year round. Never interpret the staff member's browser-local time.
function sastInput(iso){return iso?new Date(Date.parse(iso)+7200000).toISOString().slice(0,19):"";}
function scheduleDefault(anchor,index){
  const offsets=[120000,3600000,7200000,10800000];
  return sastInput(new Date(Date.parse(anchor)+offsets[index]).toISOString());
}
async function renderScheduleSettings(){
  if(session.role!=="ADMIN")return;
  stopPolling();const currentGeneration=generation;
  breadcrumb.textContent="Election settings";
  const back=button("Back to analytics",{className:"button button-outline",onClick:render});
  const content=el("div",{className:"stack"},el("p",{className:"loading",role:"status"},"Loading election settings…"));
  root.replaceChildren(heading("Election settings","Set the registration and voting windows for this demonstration.",back),content);
  let state;
  try{state=await api("/api/v1/admin/schedule");}
  catch(error){
    if(currentGeneration===generation)content.replaceChildren(notice(error.message,"error"),
      button("Reload settings",{className:"button button-outline",onClick:renderScheduleSettings}));
    return;
  }
  if(currentGeneration!==generation)return;
  function draw(message){
    const phase=state.phase,lockedCount={UNSCHEDULED:0,BEFORE_REGISTRATION:0,REGISTRATION_OPEN:1,REGISTRATION_CLOSED:2,VOTING_OPEN:3,ELECTION_CLOSED:4}[phase];
    const feedback=emptyStatus(),confirmArea=el("div",{className:"schedule-confirmation"});
    const inputs=scheduleFields.map(([key,label],i)=>{
      const input=el("input",{id:"schedule-"+key,type:"datetime-local",step:"1",required:true,
        value:sastInput(state[key])||scheduleDefault(state.serverTime,i),disabled:i<lockedCount});
      return input;
    });
    const submit=button("Save schedule",{id:"save-schedule",type:"submit",className:"button button-primary",disabled:lockedCount===4});
    const reload=button("Reload settings",{className:"button button-outline",onClick:renderScheduleSettings});
    let busy=false;
    const quick=quickActions[phase];
    let quickButton=null;
    async function change(payload){
      if(busy)return;
      busy=true;submit.disabled=true;if(quickButton)quickButton.disabled=true;feedback.replaceChildren();confirmArea.replaceChildren();
      try{
        const result=await api("/api/v1/admin/schedule",{method:"POST",body:{version:state.version,...payload}});
        if(currentGeneration!==generation)return;
        state=result;context={...context,electionSchedule:result};
        draw(payload.action==="SAVE"?"Election schedule saved.":"Election status updated.");
      }catch(error){
        if(currentGeneration!==generation)return;
        replaceStatus(feedback,error.message+(error.code==="SCHEDULE_CONFLICT"?" Reload the settings before trying again.":""));
      }finally{busy=false;submit.disabled=lockedCount===4;if(quickButton)quickButton.disabled=false;}
    }
    if(quick){
      quickButton=button(quick[1],{id:"schedule-quick-action",className:"button button-outline",onClick:()=>{
        if(busy)return;
        confirmArea.replaceChildren(notice(quick[2]),el("div",{className:"button-row"},
          button("Cancel",{className:"button button-outline",onClick:()=>confirmArea.replaceChildren()}),
          button("Confirm",{id:"confirm-schedule-action",className:"button button-primary",onClick:()=>change({action:quick[0]})})));
      }});
    }
    const form=el("form",{className:"form-stack"},
      el("div",{className:"schedule-edit-grid"},scheduleFields.map(([key,label],i)=>field(label,inputs[i],i<lockedCount?"Locked because this phase has started or ended.":null))),
      el("div",{className:"button-row schedule-actions"},reload,submit),feedback);
    form.addEventListener("submit",event=>{
      event.preventDefault();if(busy||lockedCount===4)return;
      const payload={action:"SAVE"};
      for(let i=0;i<scheduleFields.length;i++){
        const key=scheduleFields[i][0],value=inputs[i].value;
        if(i<lockedCount){payload[key]=state[key];continue;}
        if(!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(value)){replaceStatus(feedback,"Enter all four valid dates and times.");return;}
        payload[key]=value===sastInput(state[key])?state[key]:value+"+02:00";
      }
      return change(payload);
    });
    const registrationStatus=phase==="REGISTRATION_OPEN"?"Open":lockedCount>=2?"Closed":"Not open";
    const votingStatus=phase==="VOTING_OPEN"?"Open":phase==="ELECTION_CLOSED"?"Closed":"Not open";
    content.replaceChildren(
      el("div",{className:"schedule-status-grid"},
        el("article",{className:"card schedule-status"},el("p",{},"Registration panel"),el("strong",{},registrationStatus),badge(registrationStatus,registrationStatus==="Open"?"success":"neutral")),
        el("article",{className:"card schedule-status"},el("p",{},"Voting panel"),el("strong",{},votingStatus),badge(votingStatus,votingStatus==="Open"?"success":"neutral"))),
      card("Manage election schedule","South African Standard Time (UTC+02:00). Dates are saved to the election database.",
        el("div",{className:"schedule-state"},badge(phaseLabels[phase],["REGISTRATION_OPEN","VOTING_OPEN"].includes(phase)?"success":"neutral"),
          el("small",{},"Version "+state.version)),
        message?notice(message,"success"):null,form),
      ...(quickButton?[card("Phase controls","Apply an immediate change to the published election schedule.",quickButton,confirmArea)]:[]),
      notice(phase==="ELECTION_CLOSED"?"The election is complete. Completed voting cannot be reopened.":"Registration must close before voting opens. Changes cannot invalidate completed registration or reopen a closed phase."));
  }
  draw();
}

function render(){
  stopPolling();root.className="content";updateShell();
  if(session.role!=="GUEST" && (tab==="voter")!==(session.role==="VOTER")){
    root.replaceChildren(heading("Session in progress","Sign out of the current session before continuing."));
    return;
  }
  if(tab==="voter"){
    const phase=context.electionSchedule.phase;
    if(session.role==="VOTER"&&session.voted)renderConfirmation();
    else if(phase==="VOTING_OPEN")session.role==="VOTER"?renderBallot():renderVoter();
    else if(phase==="REGISTRATION_OPEN"&&session.role==="GUEST")renderVoter(true);
    else renderClosed();
    const currentGeneration=generation;
    let loading=false;
    poll=setInterval(async()=>{
      if(document.hidden||loading||currentGeneration!==generation)return;
      loading=true;
      try{
        const updated=await api("/api/v1/context");
        if(currentGeneration!==generation)return;
        const changed=updated.electionSchedule.phase!==context.electionSchedule.phase||updated.electionSchedule.version!==context.electionSchedule.version;
        context=updated;
        setConnection(true,"Connected");
        if(changed)render();
      }catch{if(currentGeneration===generation)setConnection(false,"Unavailable");}
      finally{loading=false;}
    },5000);
  }else if(session.role==="ANALYST"||session.role==="ADMIN")renderDashboard();
  else renderAnalystLogin();
}
async function loadSession(){
  const nextContext=await rawApi("/api/v1/context");
  const nextSession=await rawApi("/api/v1/session");
  context=nextContext;session=nextSession;
  setConnection(true,"Connected");
  render();
}
async function init(){
  try{await loadSession();}
  catch(error){
    if(error.code==="REVIEW_REQUIRED"){
      context=null;session={role:"GUEST"};renderReviewerLogin();return;
    }
    root.className="content";
    setConnection(false,"Unavailable");
    root.replaceChildren(heading("Service unavailable","The voting portal needs the Java API to operate."),
      card("Connection problem",null,notice(error.message,"error"),button("Retry",{className:"button button-primary",onClick:init})));
  }
}
init();
