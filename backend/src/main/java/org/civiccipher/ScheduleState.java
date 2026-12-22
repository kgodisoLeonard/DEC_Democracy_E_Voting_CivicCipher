package org.civiccipher;

import java.time.Instant;
import java.util.*;

/** Versioned, server-controlled schedule of the one fictional election. */
record ScheduleState(ElectionSchedule schedule,long version,Instant updatedAt) {
    enum Action { SAVE, OPEN_REGISTRATION, CLOSE_REGISTRATION, OPEN_VOTING, CLOSE_VOTING }
    static final class Conflict extends RuntimeException {
        Conflict(String message){super(message);}
    }
    record Change(long version,Action action,ElectionSchedule proposed) {}
    Map<String,Object> json(Instant now){
        Map<String,Object> result=new LinkedHashMap<>(schedule.json(now));
        result.put("version",version);
        result.put("updatedAt",updatedAt==null?"":updatedAt.toString());
        return result;
    }

    ScheduleState apply(Change change,Instant now) {
        if(change.version()!=version)throw new Conflict("The schedule was changed by another administrator. Reload it before saving.");
        var phase=schedule.phase(now);
        if(phase==ElectionSchedule.Phase.ELECTION_CLOSED)throw new Conflict("This election has ended. Its schedule cannot be reopened.");
        ElectionSchedule next;
        try{
            next=switch(change.action()){
                case SAVE -> validateSave(change.proposed(),now,phase);
                case OPEN_REGISTRATION -> {
                    require(phase==ElectionSchedule.Phase.BEFORE_REGISTRATION,"Registration can only be opened before its scheduled start.");
                    yield new ElectionSchedule(now,schedule.registrationCloses(),schedule.votingOpens(),schedule.votingCloses());
                }
                case CLOSE_REGISTRATION -> {
                    require(phase==ElectionSchedule.Phase.REGISTRATION_OPEN,"Registration is not open.");
                    yield new ElectionSchedule(schedule.registrationOpens(),now,schedule.votingOpens(),schedule.votingCloses());
                }
                case OPEN_VOTING -> {
                    require(phase==ElectionSchedule.Phase.REGISTRATION_CLOSED,"Voting can only be opened after registration closes.");
                    yield new ElectionSchedule(schedule.registrationOpens(),schedule.registrationCloses(),now,schedule.votingCloses());
                }
                case CLOSE_VOTING -> {
                    require(phase==ElectionSchedule.Phase.VOTING_OPEN,"Voting is not open.");
                    yield new ElectionSchedule(schedule.registrationOpens(),schedule.registrationCloses(),schedule.votingOpens(),now);
                }
            };
        }catch(IllegalArgumentException e){throw new Conflict("Dates must follow registration opens < registration closes <= voting opens < voting closes.");}
        if(next.equals(schedule))return this;
        return new ScheduleState(next,version+1,now);
    }
    private ElectionSchedule validateSave(ElectionSchedule next,Instant now,ElectionSchedule.Phase phase){
        require(next!=null&&next.configured(),"All four dates are required.");
        switch(phase){
            case UNSCHEDULED, BEFORE_REGISTRATION -> require(!next.registrationOpens().isBefore(now),"Registration must start in the future. Save the schedule, then use Open registration now if needed.");
            case REGISTRATION_OPEN -> {
                require(next.registrationOpens().equals(schedule.registrationOpens()),"Registration start cannot change after registration opens.");
                require(next.registrationCloses().isAfter(now),"Registration close must be in the future, or use Close registration now.");
            }
            case REGISTRATION_CLOSED -> {
                require(sameRegistration(next),"A completed registration window cannot be changed or reopened.");
                require(!next.votingOpens().isBefore(now),"Voting start must be in the future, or use Open voting now.");
            }
            case VOTING_OPEN -> {
                require(sameRegistration(next)&&next.votingOpens().equals(schedule.votingOpens()),"Past registration and voting dates cannot change.");
                require(next.votingCloses().isAfter(now),"Voting close must be in the future, or use Close voting now.");
            }
            case ELECTION_CLOSED -> throw new Conflict("This election has ended.");
        }
        return next;
    }
    private boolean sameRegistration(ElectionSchedule next){
        return Objects.equals(next.registrationOpens(),schedule.registrationOpens())&&Objects.equals(next.registrationCloses(),schedule.registrationCloses());
    }
    private static void require(boolean allowed,String message){if(!allowed)throw new Conflict(message);}
}
