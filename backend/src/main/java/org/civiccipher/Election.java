package org.civiccipher;

import java.time.Instant;
import java.util.*;

/** Domain types shared by the HTTP service and storage adapters. */
final class Election {
    enum Province {
        BALLOTIA("Ballotia", "The Cradle of Choice"),
        LIBERIA("Liberia", "The Fields of Freedom"),
        VOTARA("Votara", "The Heart of the Voice"),
        FRANCHISIA("Franchisia", "The Frontiers of Representation");
        final String label, motto;
        Province(String label, String motto) { this.label = label; this.motto = motto; }
        static Province parse(String value) {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        }
        Map<String,Object> json() { return Map.of("code", name(), "name", label, "motto", motto); }
    }
    enum Party {
        RED("Red Party", "#C94E53"),
        BLUE("Blue Party", "#3675B6"),
        GOLD("Gold Party", "#D9AB3C"),
        GREEN("Green Party", "#25895C");
        final String label, color;
        Party(String label, String color) { this.label = label; this.color = color; }
        Map<String,Object> json() { return Map.of("code", name(), "name", label, "color", color); }
    }
    enum Role { VOTER, ANALYST, ADMIN }
    record Voter(String key, Province province, boolean voted, Instant registeredAt) {
        Voter(String key, Province province, boolean voted){this(key,province,voted,null);}
    }
    record Account(String key, Role role, String passwordHash) {}
    record Session(String digest, Role role, String subject, Province province, Instant expiresAt) {}
    record Row(Province province, long registered, long preRegistered, long participated, Map<Party,Long> counts) {
        long ballots() { return counts.values().stream().mapToLong(Long::longValue).sum(); }
    }
    static Map<String,Object> report(List<Row> rows, String scope) {
        long registered = rows.stream().mapToLong(Row::registered).sum();
        long preRegistered = rows.stream().mapToLong(Row::preRegistered).sum();
        long participated = rows.stream().mapToLong(Row::participated).sum();
        long ballots = rows.stream().mapToLong(Row::ballots).sum();
        var counts = new EnumMap<Party,Long>(Party.class);
        for (var p : Party.values()) counts.put(p, rows.stream().mapToLong(r -> r.counts().getOrDefault(p, 0L)).sum());
        var sorted = Arrays.stream(Party.values()).sorted(Comparator.comparingLong((Party p) -> counts.get(p)).reversed().thenComparing(Enum::name)).toList();
        List<Map<String,Object>> ranking = new ArrayList<>();
        long prior = -1;
        int rank = 0;
        for (int i = 0; i < sorted.size(); i++) {
            Party p = sorted.get(i);
            long n = counts.get(p);
            if (i == 0 || n != prior) rank = i + 1;
            prior = n;
            ranking.add(Map.of("code",p.name(),"name",p.label,"color",p.color,"votes",n,"rank",rank));
        }
        var regions = rows.stream().map(r -> Map.of("province",r.province().name(),"name",r.province().label,"registered",r.registered(),"preRegistered",r.preRegistered(),"participated",r.participated(),"ballots",r.ballots(),"reconciled",r.ballots()==r.participated())).toList();
        return Map.of("scope",scope,"registered",registered,"preRegistered",preRegistered,"participated",participated,"ballots",ballots,
            "turnout",registered == 0 ? 0.0 : Math.round(1000.0 * participated / registered) / 10.0,
            "reconciled",rows.stream().allMatch(r -> r.ballots()==r.participated()),"parties",ranking,"provinces",regions,"asOf",Instant.now().toString());
    }
}
