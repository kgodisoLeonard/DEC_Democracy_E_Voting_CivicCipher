package org.civiccipher;

import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import static org.civiccipher.Election.*;

public final class CoreTests {
    public static void main(String[] args)throws Exception{
        int assertions=0;
        Set<String> ids=new HashSet<>();
        for(int n=1;n<=100;n++){
            String id=Security.generatedId(n);
            assert Security.luhn(id);assert ids.add(id);
            assert id.matches("9900[0-9]{9}");assertions+=3;
        }
        assert !Security.luhn("not-an-id");assertions++;
        String pepper=Security.token();
        assert !Security.key(pepper,"voter","x").equals(Security.key(pepper,"account","x"));assertions++;
        String hash=Security.password("test-password-only");
        assert Security.verify("test-password-only",hash);assert !Security.verify("wrong",hash);assertions+=2;
        var cfg=Config.from(Map.of("STORAGE","memory","DEMO_ANALYST_PASSWORD","local-test-only-123","ID_PEPPER",pepper));
        assert cfg.schedule().phase(Instant.now())==ElectionSchedule.Phase.UNSCHEDULED;
        var t=Instant.parse("2030-01-01T08:00:00Z");
        var clock=new AtomicReference<>(t.minusSeconds(2));
        var schedule=new ElectionSchedule(t.minusSeconds(1),t.plusSeconds(10),t.plusSeconds(20),t.plusSeconds(30));
        Store store=new MemoryStore(Dataset.load(cfg),clock::get);
        String key=Security.key(pepper,"voter",Security.generatedId(1));
        assert store.voter(key).province()==Province.BALLOTIA;assertions++;
        assert !store.register(key,Province.BALLOTIA,schedule);
        clock.set(t);
        assert !store.register(key,Province.VOTARA,schedule);
        assert !store.cast(key,Province.BALLOTIA,Party.RED,schedule);
        assert store.register(key,Province.BALLOTIA,schedule);
        assert !store.register(key,Province.BALLOTIA,schedule);
        clock.set(t.plusSeconds(10));
        assert schedule.phase(clock.get())==ElectionSchedule.Phase.REGISTRATION_CLOSED;
        assert !store.cast(key,Province.BALLOTIA,Party.RED,schedule);
        clock.set(t.plusSeconds(20));
        String unregistered=Security.key(pepper,"voter",Security.generatedId(2));
        assert !store.register(unregistered,Province.BALLOTIA,schedule);
        assert !store.cast(unregistered,Province.BALLOTIA,Party.RED,schedule);
        assert !store.cast(key,Province.VOTARA,Party.RED,schedule);assertions+=10;
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
            List<Callable<Boolean>> attempts=new ArrayList<>();
            for(int i=0;i<32;i++)attempts.add(()->store.cast(key,Province.BALLOTIA,Party.GOLD,schedule));
            long accepted=0;
            for(var result:executor.invokeAll(attempts))if(result.get())accepted++;
            assert accepted==1;assertions++;
        }
        var report=Election.report(store.report(null),"ALL");
        assert report.get("preRegistered").equals(1L);assert report.get("registered").equals(100L);assert report.get("ballots").equals(1L);
        assert report.get("participated").equals(1L);assert report.get("reconciled").equals(true);assertions+=5;
        clock.set(t.plusSeconds(30));
        assert schedule.phase(clock.get())==ElectionSchedule.Phase.ELECTION_CLOSED;
        assert !store.cast(unregistered,Province.BALLOTIA,Party.RED,schedule);
        assert Json.object("{\"x\":1}").get("x").equals(1L);assertions++;
        try{Json.object("{\"x\":1,\"x\":2}");throw new AssertionError("Duplicate JSON key accepted");}catch(IllegalArgumentException expected){assertions++;}
        // Import actual registry shape using fictional non-Luhn-compatible fixtures.
        Path dir=Files.createTempDirectory("dec-import-test");
        try {
            StringBuilder voterCsv=new StringBuilder("Id,Province\n");
            StringBuilder analystCsv=new StringBuilder("Name,Surname,AnalystId,Password\n");
            int index=0;
            String first="";
            for(Province p:Province.values())for(int n=0;n<25;n++){
                String id=String.format(Locale.ROOT,"0000000%06d",++index);
                if(index==1)first=id;
                voterCsv.append(id).append(',').append(p.label).append('\n');
            }
            for(int n=1;n<=10;n++)analystCsv.append("Test,Account,").append(String.format(Locale.ROOT,"%08d",n)).append(",local-fixture-test\n");
            Files.writeString(dir.resolve("voters.csv"),voterCsv);
            Files.writeString(dir.resolve("analysts.csv"),analystCsv);
            var importCfg=Config.from(Map.of("STORAGE","memory","DATA_MODE","import","DATA_DIR",dir.toString(),"ID_PEPPER",pepper));
            assert !importCfg.enforceLuhn();assert !Security.luhn(first);assertions+=2;
            Dataset imported=Dataset.load(importCfg);
            assert imported.voters().size()==100;assert imported.accounts().size()==10;assertions+=2;
            assert imported.voters().getFirst().key().equals(Security.key(pepper,"voter",first));assertions++;
        }finally{
            Files.deleteIfExists(dir.resolve("voters.csv"));Files.deleteIfExists(dir.resolve("analysts.csv"));Files.deleteIfExists(dir);
        }
        var reviewCfg=Config.from(Map.of("STORAGE","memory","DEMO_ANALYST_PASSWORD","local-test-only-123","ID_PEPPER",pepper,"APP_REVIEW_PASSWORD","local-reviewer-fixture-password"));
        var gate=new ReviewerGate(reviewCfg);
        assert gate.enabled() && gate.authenticate("reviewer","local-reviewer-fixture-password");
        assert !gate.authenticate("wrong","local-reviewer-fixture-password");
        String reviewToken=gate.create(t);
        assert gate.valid(reviewToken,t);
        assert !gate.valid(reviewToken,t.plusSeconds(1800));
        assert !gate.valid(reviewToken.substring(0,reviewToken.length()-1)+(reviewToken.endsWith("a")?"b":"a"),t);
        assertions+=5;
        System.out.println("Core assertions passed: "+assertions);
    }
}
