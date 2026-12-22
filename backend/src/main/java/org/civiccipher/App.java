package org.civiccipher;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.civiccipher.Election.*;

public final class App {
    private static final String COOKIE="cc_session";
    private static final int SESSION_SECONDS=1800;
    private final Store store;
    private final Config cfg;
    private final ReviewerGate reviewer;
    private final Semaphore capacity=new Semaphore(64);
    private final Semaphore passwordCapacity=new Semaphore(8);
    private final RateLimiter limiter=new RateLimiter(20_000);
    private final String dummyHash=Security.password(Security.token());
    private record Problem(int status,String code,String detail) {}
    private static final class Failure extends RuntimeException{
        final Problem problem;
        Failure(int status,String code,String detail){super(detail);problem=new Problem(status,code,detail);}
    }
    App(Config cfg,Store store){this.cfg=cfg;this.store=store;this.reviewer=new ReviewerGate(cfg);}
    public static void main(String[] args)throws Exception {
        Config cfg=Config.from(System.getenv());
        Store store=cfg.storage().equals("memory")?new MemoryStore(Dataset.load(cfg),cfg.schedule()):new PostgresStore(cfg);
        App app=new App(cfg,store);
        HttpServer server=HttpServer.create(new InetSocketAddress(cfg.bind(),cfg.port()),128);
        var executor=Executors.newVirtualThreadPerTaskExecutor();
        var scheduler=Executors.newSingleThreadScheduledExecutor();
        server.createContext("/",app::handle);server.setExecutor(executor);
        scheduler.scheduleAtFixedRate(()->{try{store.prune();}catch(Exception e){System.err.println("Session cleanup failed: "+e.getClass().getSimpleName());}},1,5,TimeUnit.MINUTES);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            server.stop(5);scheduler.shutdownNow();executor.shutdown();
            try{store.close();}catch(Exception ignored){}
        }));
        server.start();
        System.out.printf("CivicCipher API listening on %s:%d (%s / %s)%n",cfg.bind(),cfg.port(),cfg.storage(),cfg.dataMode());
    }
    private void handle(HttpExchange x)throws IOException {
        boolean acquired=capacity.tryAcquire();
        try{
            headers(x);
            if(!acquired)throw new Failure(503,"BUSY","System busy. Please retry.");
            String path=x.getRequestURI().getPath(),method=x.getRequestMethod();
            if(!Set.of("GET","POST").contains(method))throw new Failure(405,"METHOD","Method not allowed");
            if(path.equals("/health")&&method.equals("GET")){
                try{store.health();}catch(Exception e){throw new Failure(503,"NOT_READY","Database not ready");}
                send(x,200,Map.of("status","ok","simulation",true,"storage",cfg.storage()));return;
            }
            if(method.equals("POST"))validateMutation(x);
            if(path.equals("/api/v1/reviewer/login")&&method.equals("POST")){
                send(x,200,reviewLogin(x,body(x)));return;
            }
            if(path.equals("/api/v1/reviewer/logout")&&method.equals("POST")){
                Session current=currentSession(x);
                logout(x,current);reviewer.clear(x);
                send(x,200,Map.of("ok",true));return;
            }
            if(!reviewer.allowed(x))throw new Failure(401,"REVIEW_REQUIRED","Sign in to the private review portal.");
            Session session=currentSession(x);
            Object response=switch(method+" "+path){
                case "GET /api/v1/context" -> Map.of("simulation",true,"storage",cfg.storage(),"dataMode",cfg.dataMode(),
                    "checksumRequired",false,"registrationChecksumRequired",true,"provinces",Arrays.stream(Province.values()).map(Province::json).toList(),
                    "parties",Arrays.stream(Party.values()).map(Party::json).toList(),"electionSchedule",store.schedule().json(Instant.now()),"reviewerEnabled",reviewer.enabled());
                case "GET /api/v1/session" -> sessionDetails(session);
                case "POST /api/v1/voter/self-register" -> selfRegister(x,session,body(x));
                case "POST /api/v1/voter/register" -> registerVoter(x,session,body(x));
                case "POST /api/v1/voter/verify" -> verifyVoter(x,session,body(x));
                case "POST /api/v1/analyst/login" -> login(x,session,body(x));
                case "POST /api/v1/logout" -> logout(x,session);
                case "POST /api/v1/ballot" -> cast(session,body(x));
                case "GET /api/v1/results" -> results(session,x);
                case "GET /api/v1/admin/schedule" -> adminSchedule(session);
                case "POST /api/v1/admin/schedule" -> changeSchedule(session,body(x));
                default -> throw new Failure(404,"NOT_FOUND","Endpoint not found");
            };
            send(x,200,response);
        }catch(Failure e){
            Problem p=e.problem;send(x,p.status(),Map.of("code",p.code(),"message",p.detail()));
        }catch(ScheduleState.Conflict e){
            send(x,409,Map.of("code","SCHEDULE_CONFLICT","message",e.getMessage()));
        }catch(IllegalArgumentException e){
            send(x,400,Map.of("code","INVALID_REQUEST","message","Invalid request."));
        }catch(java.sql.SQLTransientException e){
            send(x,503,Map.of("code","TEMPORARY_FAILURE","message","Storage busy. Please retry."));
        }catch(Exception e){
            // Do not log request bodies, raw IDs, credentials, session tokens, or ballot selections.
            System.err.println("API failure: "+e.getClass().getSimpleName());
            send(x,500,Map.of("code","SERVER_ERROR","message","Unexpected server error. Please try again."));
        }finally{if(acquired)capacity.release();x.close();}
    }
    private static void headers(HttpExchange x) {
        var h=x.getResponseHeaders();
        h.set("Cache-Control","no-store");h.set("X-Content-Type-Options","nosniff");
        h.set("Referrer-Policy","no-referrer");h.set("X-Frame-Options","DENY");
    }
    private void validateMutation(HttpExchange x) {
        if(!"1".equals(x.getRequestHeaders().getFirst("X-CivicCipher-Request")))
            throw new Failure(403,"REQUEST_GUARD","Request not permitted.");
        String origin=x.getRequestHeaders().getFirst("Origin");
        if(origin!=null){
            boolean valid=false;
            if(!cfg.publicOrigin().isEmpty())valid=cfg.publicOrigin().equals(origin);
            else {
                try{URI uri=URI.create(origin);valid="http".equals(uri.getScheme())&&Objects.equals(uri.getRawAuthority(),x.getRequestHeaders().getFirst("Host"));}
                catch(IllegalArgumentException ignored){}
            }
            if(!valid)throw new Failure(403,"ORIGIN","Cross-origin request denied.");
        }
        if(!"application/json".equalsIgnoreCase(Optional.ofNullable(x.getRequestHeaders().getFirst("Content-Type")).orElse("").split(";")[0].trim()))
            throw new Failure(415,"CONTENT_TYPE","Use application/json.");
    }
    private static Map<String,Object> body(HttpExchange x)throws IOException{
        byte[] bytes=x.getRequestBody().readNBytes(8193);
        if(bytes.length>8192)throw new Failure(413,"TOO_LARGE","Request body too large.");
        return Json.object(new String(bytes,StandardCharsets.UTF_8));
    }
    private static String string(Map<String,Object> body,String name,int max){
        if(!(body.get(name) instanceof String s)||s.isBlank()||s.length()>max)throw new IllegalArgumentException();
        return s;
    }
    private static void only(Map<String,Object> body,String... fields) {
        if(!body.keySet().equals(Set.of(fields)))throw new IllegalArgumentException();
    }
    private static void send(HttpExchange x,int status,Object value)throws IOException{
        byte[] bytes=Json.stringify(value).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");x.sendResponseHeaders(status,bytes.length);
        x.getResponseBody().write(bytes);
    }
    private static String cookie(HttpExchange x){
        for(String header:x.getRequestHeaders().getOrDefault("Cookie",List.of()))for(String part:header.split(";")){
            String s=part.trim();if(s.startsWith(COOKIE+"=")){
                String token=s.substring(COOKIE.length()+1);if(token.matches("[A-Za-z0-9_-]{43}"))return token;
            }
        }
        return "";
    }
    private Session currentSession(HttpExchange x)throws Exception{
        String token=cookie(x);return token.isEmpty()?null:store.session(Security.sha256(token));
    }
    private void setCookie(HttpExchange x,String token,int maxAge){
        x.getResponseHeaders().add("Set-Cookie",COOKIE+"="+token+"; Path=/; HttpOnly; SameSite=Strict; Max-Age="+maxAge+(cfg.secureCookie()?"; Secure":""));
    }
    private Session issue(HttpExchange x,Session previous,Role role,String key,Province province)throws Exception{
        if(previous!=null)store.deleteSession(previous.digest());
        String token=Security.token();
        Session s=new Session(Security.sha256(token),role,key,province,Instant.now().plusSeconds(SESSION_SECONDS));
        store.putSession(s);setCookie(x,token,SESSION_SECONDS);return s;
    }
    private Map<String,Object> sessionDetails(Session s)throws Exception{
        if(s==null)return Map.of("role","GUEST");
        if(s.role()==Role.VOTER){
            var v=store.voter(s.subject());
            if(v==null)return Map.of("role","GUEST");
            return Map.of("role",s.role().name(),"province",v.province().name(),"voted",v.voted());
        }
        return Map.of("role",s.role().name());
    }
    private void guestOr(Session s,Role... permitted) {
        if(s!=null&&!Set.of(permitted).contains(s.role()))throw new Failure(403,"ROLE","Sign out before changing portals.");
    }
    private static void role(Session s,Role... permitted){
        if(s==null)throw new Failure(401,"SIGN_IN","Sign in to continue.");
        if(!Set.of(permitted).contains(s.role()))throw new Failure(403,"ROLE","You cannot access this portal.");
    }
    private void rate(HttpExchange x,String key,int perIdentity,int global){
        String peer=x.getRemoteAddress().getAddress().getHostAddress();
        if(!limiter.allow("peer:"+peer,global,60_000)||!limiter.allow(key,perIdentity,60_000)){
            x.getResponseHeaders().set("Retry-After","60");
            throw new Failure(429,"RATE_LIMIT","Too many attempts. Please wait and try again.");
        }
    }
    private Object reviewLogin(HttpExchange x,Map<String,Object> b)throws Exception{
        if(!reviewer.enabled())throw new Failure(404,"NOT_FOUND","Reviewer sign in is not enabled.");
        only(b,"username","password");
        String user=string(b,"username",64),password=string(b,"password",128);
        rate(x,"reviewer-login",12,300);
        if(!passwordCapacity.tryAcquire())throw new Failure(503,"BUSY","Sign-in service busy.");
        try{
            if(!reviewer.authenticate(user,password))throw new Failure(401,"REVIEW_INVALID","Invalid reviewer username or password.");
            logout(x,currentSession(x));reviewer.issue(x);return Map.of("ok",true);
        }finally{passwordCapacity.release();}
    }
    private ElectionSchedule requirePhase(ElectionSchedule.Phase phase,String code,String message)throws Exception{
        ElectionSchedule schedule=store.schedule().schedule();
        if(schedule.phase(Instant.now())!=phase)throw new Failure(409,code,message);
        return schedule;
    }
    private String voterKey(HttpExchange x,Map<String,Object>b){
        only(b,"id","province");
        String id=string(b,"id",13);
        if(!id.matches("[0-9]{13}"))throw new Failure(400,"ID_FORMAT","Enter a 13-digit voter ID.");
        String key=Security.key(cfg.pepper(),"voter",id);rate(x,"voter:"+key,10,300);
        return key;
    }
    private Object selfRegister(HttpExchange x,Session s,Map<String,Object>b)throws Exception{
        if(s!=null)throw new Failure(403,"ROLE","Sign out before registering.");
        requirePhase(ElectionSchedule.Phase.REGISTRATION_OPEN,"REGISTRATION_NOT_OPEN","Voter registration is not open.");
        String key=voterKey(x,b);
        Province province=Province.parse(string(b,"province",20));
        if(!Security.luhn(string(b,"id",13)))throw new Failure(400,"CHECKSUM","Check all 13 digits of your voter ID and try again.");
        if(!store.enroll(key,province))
            throw new Failure(409,"REGISTRATION_REJECTED","This ID is already on the voter roll or registration has closed.");
        return Map.of("registered",true,"province",province.name(),"message","Registration successful. Return during the voting period.");
    }
    private Voter eligibleVoter(HttpExchange x,Map<String,Object>b)throws Exception{
        String key=voterKey(x,b);
        Province province=Province.parse(string(b,"province",20));
        Voter voter=store.voter(key);
        if(voter==null)throw new Failure(404,"NOT_REGISTERED","This voter ID is not registered. Check the number and try again.");
        if(voter.province()!=province)throw new Failure(403,"WRONG_PROVINCE","This voter is registered in another province.");
        if(voter.voted())throw new Failure(409,"ALREADY_VOTED","This voter has already voted.");
        return voter;
    }
    private Object registerVoter(HttpExchange x,Session s,Map<String,Object>b)throws Exception{
        guestOr(s,Role.VOTER);
        requirePhase(ElectionSchedule.Phase.REGISTRATION_OPEN,"REGISTRATION_NOT_OPEN","Voter registration is not open.");
        Voter voter=eligibleVoter(x,b);
        if(voter.registeredAt()!=null)throw new Failure(409,"ALREADY_REGISTERED","This voter ID has already completed registration.");
        if(!store.register(voter.key(),voter.province()))throw new Failure(409,"REGISTRATION_REJECTED","Registration could not be completed. It may already be registered or the window may have closed.");
        return Map.of("registered",true,"province",voter.province().name(),"message","Registration successful. Return during the voting period.");
    }
    private Object verifyVoter(HttpExchange x,Session s,Map<String,Object>b)throws Exception{
        guestOr(s,Role.VOTER);
        ElectionSchedule schedule=requirePhase(ElectionSchedule.Phase.VOTING_OPEN,"VOTING_NOT_OPEN","Voting is not open.");
        Voter voter=eligibleVoter(x,b);
        if(!schedule.registered(voter.registeredAt()))throw new Failure(403,"PRE_REGISTRATION_REQUIRED","This ID did not complete registration during the registration period.");
        return sessionDetails(issue(x,s,Role.VOTER,voter.key(),voter.province()));
    }
    private Object login(HttpExchange x,Session s,Map<String,Object>b)throws Exception{
        guestOr(s,Role.ANALYST,Role.ADMIN);only(b,"id","password");
        String id=string(b,"id",8),password=string(b,"password",256);
        if(!id.matches("[0-9]{8}"))throw new Failure(400,"ANALYST_FORMAT","Enter an eight-digit staff ID.");
        String key=Security.key(cfg.pepper(),"account",id);rate(x,"account:"+key,5,300);
        if(!passwordCapacity.tryAcquire())throw new Failure(503,"BUSY","Sign-in service busy. Try again.");
        Account account;
        boolean valid;
        try{account=store.account(key);valid=Security.verify(password,account==null?dummyHash:account.passwordHash());}
        finally{passwordCapacity.release();}
        if(account==null||!valid)throw new Failure(401,"CREDENTIALS","Invalid analyst credentials.");
        return sessionDetails(issue(x,s,account.role(),key,null));
    }
    private Object logout(HttpExchange x,Session s)throws Exception{
        if(s!=null)store.deleteSession(s.digest());setCookie(x,"",0);return Map.of("ok",true);
    }
    private Object cast(Session s,Map<String,Object>b)throws Exception{
        role(s,Role.VOTER);only(b,"party");
        requirePhase(ElectionSchedule.Phase.VOTING_OPEN,"VOTING_NOT_OPEN","Voting is not open.");
        Party party=Party.valueOf(string(b,"party",10));
        if(!store.cast(s.subject(),s.province(),party))throw new Failure(409,"ALREADY_VOTED","No new ballot was recorded. This voter has already voted, is ineligible, or voting has closed.");
        return Map.of("accepted",true,"province",s.province().name(),"message","Your ballot was recorded.");
    }
    private Object adminSchedule(Session s)throws Exception{
        role(s,Role.ADMIN);
        return store.schedule().json(Instant.now());
    }
    private Object changeSchedule(Session s,Map<String,Object>b)throws Exception{
        role(s,Role.ADMIN);
        if(!(b.get("version") instanceof Long version)||version<0)throw new IllegalArgumentException();
        var action=ScheduleState.Action.valueOf(string(b,"action",32));
        ElectionSchedule proposed=null;
        if(action==ScheduleState.Action.SAVE){
            only(b,"version","action","registrationOpensAt","registrationClosesAt","votingOpensAt","votingClosesAt");
            try{
                proposed=ElectionSchedule.from(Map.of("REGISTRATION_OPENS_AT",string(b,"registrationOpensAt",64),
                    "REGISTRATION_CLOSES_AT",string(b,"registrationClosesAt",64),"VOTING_OPENS_AT",string(b,"votingOpensAt",64),
                    "VOTING_CLOSES_AT",string(b,"votingClosesAt",64)));
            }catch(IllegalArgumentException e){throw new Failure(400,"INVALID_SCHEDULE","Enter four ISO-8601 dates in order: registration opens, registration closes, voting opens, voting closes.");}
        }else only(b,"version","action");
        return store.changeSchedule(new ScheduleState.Change(version,action,proposed),s.subject()).json(Instant.now());
    }
    private Object results(Session s,HttpExchange x)throws Exception{
        role(s,Role.ANALYST,Role.ADMIN);
        String q=x.getRequestURI().getRawQuery();
        String scope="ALL";
        if(q!=null){
            if(!q.startsWith("province=")||q.contains("&"))throw new IllegalArgumentException();
            scope=URLDecoder.decode(q.substring(9),StandardCharsets.UTF_8).toUpperCase(Locale.ROOT);
        }
        Province p=scope.equals("ALL")?null:Province.parse(scope);
        return Election.report(store.report(p),scope);
    }
}
