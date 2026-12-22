package org.civiccipher;

import java.time.Instant;
import java.util.*;
import static org.civiccipher.Election.*;

/** Synchronized volatile adapter; intentionally limited to the local mock preview. */
final class MemoryStore implements Store {
    private final Map<String,Voter> voters=new HashMap<>();
    private final Map<String,Account> accounts=new HashMap<>();
    private final Map<String,Session> sessions=new HashMap<>();
    private final Map<Province,EnumMap<Party,Long>> counts=new EnumMap<>(Province.class);
    MemoryStore(Dataset dataset) {
        for (var v:dataset.voters()) voters.put(v.key(),v);
        for (var a:dataset.accounts()) accounts.put(a.key(),a);
        for (var p:Province.values()) counts.put(p,new EnumMap<>(Party.class));
    }
    public synchronized Voter voter(String key) { return voters.get(key); }
    public synchronized boolean register(String key, Province province) {
        return voters.putIfAbsent(key,new Voter(key,province,false))==null;
    }
    public synchronized Account account(String key) { return accounts.get(key); }
    public synchronized void putSession(Session s) { sessions.put(s.digest(),s); }
    public synchronized Session session(String digest) {
        var s=sessions.get(digest); return s!=null&&s.expiresAt().isAfter(Instant.now())?s:null;
    }
    public synchronized void deleteSession(String key) { sessions.remove(key); }
    public synchronized boolean cast(String key,Province province,Party party) {
        var v=voters.get(key); if(v==null||v.voted()||v.province()!=province) return false;
        voters.put(key,new Voter(v.key(),province,true)); counts.get(province).merge(party,1L,Long::sum); return true;
    }
    public synchronized List<Row> report(Province province) {
        List<Row> rows=new ArrayList<>();
        for (var p:Province.values()) if(province==null||province==p) {
            rows.add(new Row(p,voters.values().stream().filter(v->v.province()==p).count(),
                voters.values().stream().filter(v->v.province()==p&&v.voted()).count(),Map.copyOf(counts.get(p))));
        }
        return rows;
    }
    public void health() {}
    public synchronized void prune() { sessions.values().removeIf(s->!s.expiresAt().isAfter(Instant.now())); }
}
