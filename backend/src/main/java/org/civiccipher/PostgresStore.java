package org.civiccipher;

import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Semaphore;
import static org.civiccipher.Election.*;

/** JDBC repository. Connections are bounded; deploy behind a managed pool for larger test loads. */
final class PostgresStore implements Store {
    private final Config cfg;
    private final Semaphore slots = new Semaphore(24);
    private static final String[] PROVINCES=Arrays.stream(Province.values()).map(Enum::name).toArray(String[]::new);
    PostgresStore(Config cfg) throws Exception {
        this.cfg=cfg;
        if(cfg.dbPassword().isBlank()) throw new IllegalArgumentException("DB_PASSWORD is required");
        if(!cfg.jdbcUrl().startsWith("jdbc:postgresql:")) throw new IllegalArgumentException("PostgreSQL JDBC URL required");
        Class.forName("org.postgresql.Driver");
        DriverManager.setLoginTimeout(5);
        initialise();
    }
    @FunctionalInterface private interface Work<T>{T run(Connection c)throws Exception;}
    private <T>T withConnection(Work<T> work)throws Exception{
        if(!slots.tryAcquire())throw new SQLTransientConnectionException("Connection capacity reached");
        try(Connection c=DriverManager.getConnection(cfg.jdbcUrl(),cfg.dbUser(),cfg.dbPassword())){
            return work.run(c);
        }finally{slots.release();}
    }
    private static PreparedStatement statement(Connection c,String sql,Object... values)throws SQLException{
        var ps=c.prepareStatement(sql);ps.setQueryTimeout(10);
        try {
            for(int i=0;i<values.length;i++)ps.setObject(i+1,values[i]);
            return ps;
        } catch(SQLException e){ps.close();throw e;}
    }
    private static int update(Connection c,String sql,Object... args)throws SQLException {
        try(var s=statement(c,sql,args)){return s.executeUpdate();}
    }
    private void initialise()throws Exception{
        withConnection(c->{
            c.setAutoCommit(false);
            try{
                try(var st=c.createStatement()){st.setQueryTimeout(30);st.execute("SELECT pg_advisory_xact_lock(24072601)");}
                String sql;
                try(var in=PostgresStore.class.getResourceAsStream("/db/schema.sql")){
                    if(in==null)throw new IllegalStateException("Schema missing");
                    sql=new String(in.readAllBytes(),StandardCharsets.UTF_8);
                }
                try(var st=c.createStatement()){st.setQueryTimeout(30);st.execute(sql);}
                String fingerprint=Security.key(cfg.pepper(),"config","dec-v1");
                boolean initialized;
                try(var ps=statement(c,"SELECT mode,key_fingerprint FROM dataset_metadata WHERE singleton=true");var rs=ps.executeQuery()){
                    initialized=rs.next();
                    if(initialized && (!rs.getString(1).equals(cfg.dataMode())||!rs.getString(2).equals(fingerprint)))
                        throw new IllegalStateException("Existing database belongs to a different dataset or ID_PEPPER");
                }
                if(!initialized){
                    Dataset data=Dataset.load(cfg);
                    for(var v:data.voters())update(c,"INSERT INTO voters(voter_key,province) VALUES (?,?)",v.key(),v.province().name());
                    for(var a:data.accounts())update(c,"INSERT INTO accounts(account_key,role,password_hash) VALUES (?,?,?)",a.key(),a.role().name(),a.passwordHash());
                    update(c,"INSERT INTO dataset_metadata(singleton,mode,key_fingerprint) VALUES(true,?,?)",cfg.dataMode(),fingerprint);
                }
                c.commit();return null;
            }catch(Exception e){c.rollback();throw e;}
        });
    }
    public Voter voter(String key)throws Exception{
        return withConnection(c->{try(var ps=statement(c,"SELECT province,voted,registered_at FROM voters WHERE voter_key=?",key);var rs=ps.executeQuery()){
            if(!rs.next())return null;
            Timestamp registered=rs.getTimestamp(3);
            return new Voter(key,Province.valueOf(rs.getString(1)),rs.getBoolean(2),registered==null?null:registered.toInstant());
        }});
    }
    public Account account(String key)throws Exception{
        return withConnection(c->{try(var ps=statement(c,"SELECT role,password_hash FROM accounts WHERE account_key=?",key);var rs=ps.executeQuery()){
            return rs.next()?new Account(key,Role.valueOf(rs.getString(1)),rs.getString(2)):null;
        }});
    }
    public void putSession(Session s)throws Exception{
        withConnection(c->{update(c,"INSERT INTO sessions(digest,role,subject_key,province,expires_at) VALUES (?,?,?,?,?)",
            s.digest(),s.role().name(),s.subject(),s.province()==null?null:s.province().name(),Timestamp.from(s.expiresAt()));return null;});
    }
    public Session session(String digest)throws Exception{
        return withConnection(c->{try(var ps=statement(c,"SELECT role,subject_key,province,expires_at FROM sessions WHERE digest=? AND expires_at>now()",digest);var rs=ps.executeQuery()){
            if(!rs.next())return null;
            String p=rs.getString(3);
            return new Session(digest,Role.valueOf(rs.getString(1)),rs.getString(2),p==null?null:Province.valueOf(p),rs.getTimestamp(4).toInstant());
        }});
    }
    public void deleteSession(String digest)throws Exception{
        withConnection(c->{update(c,"DELETE FROM sessions WHERE digest=?",digest);return null;});
    }
    public boolean enroll(String key,Province province,ElectionSchedule schedule)throws Exception{
        if(!schedule.configured())return false;
        return withConnection(c->update(c,
            "WITH t AS (SELECT clock_timestamp() AS n) INSERT INTO voters(voter_key,province,registered_at) "+
            "SELECT ?,?,t.n FROM t WHERE t.n>=? AND t.n<? ON CONFLICT(voter_key) DO NOTHING",
            key,province.name(),Timestamp.from(schedule.registrationOpens()),Timestamp.from(schedule.registrationCloses()))==1);
    }
    public boolean register(String key,Province province,ElectionSchedule schedule)throws Exception{
        if(!schedule.configured())return false;
        return withConnection(c->{
            c.setAutoCommit(false);
            try{
                // Lock the same voter row before consulting the database clock; a concurrent
                // registration/cast cannot race the deadline or activate the key twice.
                try(var ps=statement(c,"SELECT voter_key FROM voters WHERE voter_key=? FOR UPDATE",key);var rs=ps.executeQuery()){
                    if(!rs.next()){c.rollback();return false;}
                }
                int changed=update(c,"WITH t AS (SELECT clock_timestamp() AS n) UPDATE voters SET registered_at=t.n FROM t WHERE voter_key=? AND province=? AND NOT voted AND registered_at IS NULL AND t.n>=? AND t.n<?",
                    key,province.name(),Timestamp.from(schedule.registrationOpens()),Timestamp.from(schedule.registrationCloses()));
                c.commit();return changed==1;
            }catch(Exception e){c.rollback();throw e;}
        });
    }
    public boolean cast(String key,Province province,Party party,ElectionSchedule schedule)throws Exception{
        if(!schedule.configured())return false;
        return withConnection(c->{
            c.setAutoCommit(false);
            try{
                // Lock and recheck the registration and voting deadlines within the ballot transaction.
                try(var ps=statement(c,"SELECT voter_key FROM voters WHERE voter_key=? FOR UPDATE",key);var rs=ps.executeQuery()){
                    if(!rs.next()){c.rollback();return false;}
                }
                int changed=update(c,"WITH t AS (SELECT clock_timestamp() AS n) UPDATE voters SET voted=true FROM t WHERE voter_key=? AND province=? AND NOT voted AND registered_at>=? AND registered_at<? AND t.n>=? AND t.n<?",
                    key,province.name(),Timestamp.from(schedule.registrationOpens()),Timestamp.from(schedule.registrationCloses()),Timestamp.from(schedule.votingOpens()),Timestamp.from(schedule.votingCloses()));
                if(changed!=1){c.rollback();return false;}
                update(c,"INSERT INTO ballots(id,province,party) VALUES (?,?,?)",UUID.randomUUID(),province.name(),party.name());
                c.commit();return true;
            }catch(Exception e){c.rollback();throw e;}
        });
    }
    public List<Row> report(Province scope)throws Exception{
        return withConnection(c->{
            var totals=new EnumMap<Province,long[]>(Province.class);
            var parties=new EnumMap<Province,EnumMap<Party,Long>>(Province.class);
            for(var p:Province.values())if(scope==null||p==scope){totals.put(p,new long[3]);parties.put(p,new EnumMap<>(Party.class));}
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            c.setReadOnly(true);c.setAutoCommit(false);
            try{
                String condition=scope==null?"":" WHERE province=?";
                Object[] args=scope==null?new Object[]{}:new Object[]{scope.name()};
                try(var ps=statement(c,"SELECT province,count(*),count(*) FILTER (WHERE registered_at IS NOT NULL),count(*) FILTER (WHERE voted) FROM voters"+condition+" GROUP BY province",args);var rs=ps.executeQuery()){
                    while(rs.next())totals.put(Province.valueOf(rs.getString(1)),new long[]{rs.getLong(2),rs.getLong(3),rs.getLong(4)});
                }
                try(var ps=statement(c,"SELECT province,party,count(*) FROM ballots"+condition+" GROUP BY province,party",args);var rs=ps.executeQuery()){
                    while(rs.next())parties.get(Province.valueOf(rs.getString(1))).put(Party.valueOf(rs.getString(2)),rs.getLong(3));
                }
                List<Row> rows=new ArrayList<>();
                for(var p:Province.values())if(totals.containsKey(p)){
                    long[] n=totals.get(p);rows.add(new Row(p,n[0],n[1],n[2],Map.copyOf(parties.get(p))));
                }
                c.commit();return rows;
            }catch(Exception e){c.rollback();throw e;}
        });
    }
    public void health()throws Exception{
        withConnection(c->{try(var ps=statement(c,"SELECT 1 FROM dataset_metadata WHERE singleton=true");var rs=ps.executeQuery()){
            if(!rs.next())throw new SQLException("Dataset unavailable");
            return null;
        }});
    }
    public void prune()throws Exception{
        withConnection(c->{update(c,"DELETE FROM sessions WHERE expires_at<=now()");return null;});
    }
}
