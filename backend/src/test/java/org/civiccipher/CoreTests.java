package org.civiccipher;

import java.util.*;
import java.util.concurrent.*;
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
        Store store=new MemoryStore(Dataset.load(cfg));
        String key=Security.key(pepper,"voter",Security.generatedId(1));
        assert store.voter(key).province()==Province.BALLOTIA;assertions++;
        assert !store.cast(key,Province.VOTARA,Party.RED);assertions++;
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
            List<Callable<Boolean>> attempts=new ArrayList<>();
            for(int i=0;i<32;i++)attempts.add(()->store.cast(key,Province.BALLOTIA,Party.GOLD));
            long accepted=0;
            for(var result:executor.invokeAll(attempts))if(result.get())accepted++;
            assert accepted==1;assertions++;
        }
        var report=Election.report(store.report(null),"ALL");
        assert report.get("registered").equals(100L);assert report.get("ballots").equals(1L);
        assert report.get("participated").equals(1L);assert report.get("reconciled").equals(true);assertions+=4;
        assert Json.object("{\"x\":1}").get("x").equals(1L);assertions++;
        try{Json.object("{\"x\":1,\"x\":2}");throw new AssertionError("Duplicate JSON key accepted");}catch(IllegalArgumentException expected){assertions++;}
        System.out.println("Core assertions passed: "+assertions);
    }
}
