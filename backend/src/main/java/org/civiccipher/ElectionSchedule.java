package org.civiccipher;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/** An immutable schedule for one fictional election. Missing dates leave both actions closed. */
record ElectionSchedule(Instant registrationOpens, Instant registrationCloses,
                        Instant votingOpens, Instant votingCloses) {
    enum Phase { UNSCHEDULED, BEFORE_REGISTRATION, REGISTRATION_OPEN, REGISTRATION_CLOSED, VOTING_OPEN, ELECTION_CLOSED }
    private static final List<String> KEYS=List.of("REGISTRATION_OPENS_AT","REGISTRATION_CLOSES_AT","VOTING_OPENS_AT","VOTING_CLOSES_AT");
    ElectionSchedule {
        boolean absent=registrationOpens==null&&registrationCloses==null&&votingOpens==null&&votingCloses==null;
        if(!absent && (registrationOpens==null||registrationCloses==null||votingOpens==null||votingCloses==null||
            !registrationOpens.isBefore(registrationCloses)||registrationCloses.isAfter(votingOpens)||!votingOpens.isBefore(votingCloses)))
            throw new IllegalArgumentException("Require registration opens < registration closes <= voting opens < voting closes");
    }
    static ElectionSchedule from(Map<String,String> env) {
        var values=KEYS.stream().map(k->env.getOrDefault(k,"").trim()).toList();
        if(values.stream().allMatch(String::isEmpty)) return new ElectionSchedule(null,null,null,null);
        if(values.stream().anyMatch(String::isEmpty)) throw new IllegalArgumentException("Set all four election schedule variables");
        try {
            var times=values.stream().map(s->OffsetDateTime.parse(s).toInstant()).toList();
            return new ElectionSchedule(times.get(0),times.get(1),times.get(2),times.get(3));
        } catch(DateTimeParseException e) {throw new IllegalArgumentException("Election dates must be ISO-8601 with an explicit time-zone offset");}
    }
    boolean configured(){return registrationOpens!=null;}
    Phase phase(Instant now){
        if(!configured())return Phase.UNSCHEDULED;
        if(now.isBefore(registrationOpens))return Phase.BEFORE_REGISTRATION;
        if(now.isBefore(registrationCloses))return Phase.REGISTRATION_OPEN;
        if(now.isBefore(votingOpens))return Phase.REGISTRATION_CLOSED;
        if(now.isBefore(votingCloses))return Phase.VOTING_OPEN;
        return Phase.ELECTION_CLOSED;
    }
    boolean registered(Instant time){
        return configured()&&time!=null&&!time.isBefore(registrationOpens)&&time.isBefore(registrationCloses);
    }
    Map<String,Object> json(Instant now){
        return Map.of("phase",phase(now).name(),"serverTime",now.toString(),
            "registrationOpensAt",configured()?registrationOpens.toString():"",
            "registrationClosesAt",configured()?registrationCloses.toString():"",
            "votingOpensAt",configured()?votingOpens.toString():"",
            "votingClosesAt",configured()?votingCloses.toString():"");
    }
}
