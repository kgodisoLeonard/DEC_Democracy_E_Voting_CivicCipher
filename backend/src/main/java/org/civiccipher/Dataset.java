package org.civiccipher;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.civiccipher.Election.*;

record Dataset(List<Voter> voters, List<Account> accounts) {
    static Dataset load(Config cfg) throws IOException {
        List<Voter> voters = new ArrayList<>();
        List<Account> accounts = new ArrayList<>();
        if (cfg.dataMode().equals("generated")) {
            int i=0;
            for (Province p : Province.values()) for (int n=0; n<25; n++)
                voters.add(new Voter(Security.key(cfg.pepper(),"voter",Security.generatedId(++i)),p,false));
            for (int n=1; n<=10; n++)
                accounts.add(new Account(Security.key(cfg.pepper(),"account",String.format(Locale.ROOT,"900000%02d",n)),Role.ANALYST,Security.password(cfg.demoPassword())));
        } else {
            var v=csv(cfg.dataDir().resolve("voters.csv"),List.of("Id","Province"));
            for (var row:v) {
                String id=row.get(0).trim();
                if (!id.matches("[0-9]{13}")) throw new IllegalArgumentException("Invalid mock voter ID format");
                voters.add(new Voter(Security.key(cfg.pepper(),"voter",id),Province.parse(row.get(1)),false));
            }
            var a=csv(cfg.dataDir().resolve("analysts.csv"),List.of("Name","Surname","AnalystId","Password"));
            for (var row:a) {
                String id=row.get(2).trim(),password=row.get(3);
                if (!id.matches("[0-9]{8}") || password.isBlank() || password.length()>256) throw new IllegalArgumentException("Invalid supplied analyst credentials");
                accounts.add(new Account(Security.key(cfg.pepper(),"account",id),Role.ANALYST,Security.password(password)));
            }
        }
        if (voters.size()!=100 || accounts.size()!=10) throw new IllegalArgumentException("The DEC dataset requires 100 mock voters and 10 mock analysts");
        for (Province p:Province.values()) if (voters.stream().filter(v->v.province()==p).count()!=25)
            throw new IllegalArgumentException("Expected 25 mock voters per province");
        if (!cfg.adminId().isEmpty()) accounts.add(new Account(Security.key(cfg.pepper(),"account",cfg.adminId()),Role.ADMIN,Security.password(cfg.adminPassword())));
        if (voters.stream().map(Voter::key).distinct().count()!=voters.size() || accounts.stream().map(Account::key).distinct().count()!=accounts.size())
            throw new IllegalArgumentException("Duplicate mock identities");
        return new Dataset(List.copyOf(voters),List.copyOf(accounts));
    }
    private static List<List<String>> csv(Path file,List<String> headers) throws IOException {
        if (Files.size(file)>1_000_000) throw new IllegalArgumentException("DEC fixture CSV too large");
        var lines=Files.readAllLines(file);
        if (lines.isEmpty() || !parseLine(lines.getFirst().replaceFirst("^\\uFEFF","")).equals(headers))
            throw new IllegalArgumentException("Incorrect headers in "+file.getFileName());
        var records=new ArrayList<List<String>>();
        for (int i=1;i<lines.size();i++) {
            if (lines.get(i).isBlank()) continue;
            var row=parseLine(lines.get(i));
            if (row.size()!=headers.size()) throw new IllegalArgumentException("Incorrect column count at row "+(i+1));
            records.add(row);
        }
        return records;
    }
    // RFC 4180-style escaped quotes, single-line records only.
    private static List<String> parseLine(String line) {
        List<String> row=new ArrayList<>(); StringBuilder b=new StringBuilder(); boolean quoted=false, closed=false;
        for (int i=0;i<line.length();i++) {
            char c=line.charAt(i);
            if (quoted) {
                if (c=='"') { if (i+1<line.length() && line.charAt(i+1)=='"') { b.append('"'); i++; } else { quoted=false; closed=true; } }
                else b.append(c);
            } else if (c==',') { row.add(b.toString()); b.setLength(0); closed=false; }
            else if (c=='"' && b.isEmpty() && !closed) quoted=true;
            else { if(closed || c=='"') throw new IllegalArgumentException("Malformed CSV"); b.append(c); }
        }
        if (quoted) throw new IllegalArgumentException("Multiline or unclosed CSV field");
        row.add(b.toString()); return row;
    }
}
