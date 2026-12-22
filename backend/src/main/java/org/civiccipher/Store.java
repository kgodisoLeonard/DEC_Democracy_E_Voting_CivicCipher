package org.civiccipher;

import java.util.*;
import static org.civiccipher.Election.*;

interface Store extends AutoCloseable {
    Voter voter(String key) throws Exception;
    Account account(String key) throws Exception;
    void putSession(Session session) throws Exception;
    Session session(String digest) throws Exception;
    void deleteSession(String digest) throws Exception;
    ScheduleState schedule() throws Exception;
    ScheduleState changeSchedule(ScheduleState.Change change,String actorKey) throws Exception;
    boolean enroll(String voterKey, Province province) throws Exception;
    boolean register(String voterKey, Province province) throws Exception;
    boolean cast(String voterKey, Province province, Party party) throws Exception;
    List<Row> report(Province province) throws Exception;
    void health() throws Exception;
    void prune() throws Exception;
    default void close() throws Exception {}
}
