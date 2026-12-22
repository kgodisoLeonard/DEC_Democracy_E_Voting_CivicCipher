package org.civiccipher;

import java.util.*;
import static org.civiccipher.Election.*;

interface Store extends AutoCloseable {
    Voter voter(String key) throws Exception;
    boolean register(String key, Province province) throws Exception;
    Account account(String key) throws Exception;
    void putSession(Session session) throws Exception;
    Session session(String digest) throws Exception;
    void deleteSession(String digest) throws Exception;
    boolean cast(String voterKey, Province province, Party party) throws Exception;
    List<Row> report(Province province) throws Exception;
    void health() throws Exception;
    void prune() throws Exception;
    default void close() throws Exception {}
}
