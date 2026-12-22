package org.civiccipher;

import java.time.Instant;
import java.util.*;
import static org.civiccipher.Election.*;

/** Synchronized volatile adapter; intentionally limited to the local mock preview. */
final class MemoryStore implements Store {
    private final java.util.function.Supplier<Instant> now;
    private ScheduleState settings;
    private final Map<String,Voter> voters=new HashMap<>();
    private final Map<String,Account> accounts=new HashMap<>();
    private final Map<String,Session> sessions=new HashMap<>();
    private final Map<Province,EnumMap<Party,Long>> counts=new EnumMap<>(Province.class);
    MemoryStore(Dataset dataset,ElectionSchedule schedule) {this(dataset,schedule,Instant::now);}
    MemoryStore(Dataset dataset,ElectionSchedule schedule,java.util.function.Supplier<Instant> now) {
        this.now=now;this.settings=new ScheduleState(schedule,0,null);
        for (var v:dataset.voters()) voters.put(v.key(),v);
        for (var a:dataset.accounts()) accounts.put(a.key(),a);
        for (var p:Province.values()) counts.put(p,new EnumMap<>(Party.class));
    }
    public synchronized Voter voter(String key) { return voters.get(key); }
    public synchronized Account account(String key) { return accounts.get(key); }
    public synchronized void putSession(Session s) { sessions.put(s.digest(),s); }
    public synchronized Session session(String digest) {
        var s=sessions.get(digest); return s!=null&&s.expiresAt().isAfter(Instant.now())?s:null;
    }
    public synchronized void deleteSession(String key) { sessions.remove(key); }
    public synchronized ScheduleState schedule(){return settings;}
    public synchronized ScheduleState changeSchedule(ScheduleState.Change change,String actorKey){
        settings=settings.apply(change,now.get());return settings;
    }
    public synchronized boolean enroll(String key,Province province) {
        var schedule=settings.schedule();var time=now.get();
        return schedule.phase(time)==ElectionSchedule.Phase.REGISTRATION_OPEN
            && voters.putIfAbsent(key,new Voter(key,province,false,time))==null;
    }
    public synchronized boolean register(String key,Province province) {
        var schedule=settings.schedule();var v=voters.get(key); var time=now.get();
        if(schedule.phase(time)!=ElectionSchedule.Phase.REGISTRATION_OPEN||v==null||v.voted()||v.province()!=province||v.registeredAt()!=null)return false;
        voters.put(key,new Voter(v.key(),province,false,time));return true;
    }
    public synchronized boolean cast(String key,Province province,Party party) {
        var schedule=settings.schedule();var v=voters.get(key); var time=now.get();
        if(schedule.phase(time)!=ElectionSchedule.Phase.VOTING_OPEN||v==null||v.voted()||v.province()!=province||!schedule.registered(v.registeredAt()))return false;
        voters.put(key,new Voter(v.key(),province,true,v.registeredAt()));counts.get(province).merge(party,1L,Long::sum);return true;
    }
    public synchronized List<Row> report(Province province) {
        List<Row> rows=new ArrayList<>();
        for (var p:Province.values()) if(province==null||province==p) {
            rows.add(new Row(p,voters.values().stream().filter(v->v.province()==p).count(),
                voters.values().stream().filter(v->v.province()==p&&v.registeredAt()!=null).count(),
                voters.values().stream().filter(v->v.province()==p&&v.voted()).count(),Map.copyOf(counts.get(p))));
        }
        return rows;
    }
    public void health() {}
    public synchronized void prune() { sessions.values().removeIf(s->!s.expiresAt().isAfter(Instant.now())); }
}
