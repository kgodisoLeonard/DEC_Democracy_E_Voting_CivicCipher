package org.civiccipher;

import java.net.URI;
import java.nio.file.Path;
import java.util.*;

record Config(String storage, String bind, int port, String jdbcUrl, String dbUser, String dbPassword,
              String pepper, String dataMode, Path dataDir, String demoPassword, String adminId,
              String adminPassword, boolean secureCookie, String publicOrigin, ElectionSchedule schedule, String reviewPassword) {
    static Config from(Map<String,String> env) {
        String storage = env.getOrDefault("STORAGE", "postgresql");
        String mode = env.getOrDefault("DATA_MODE", "generated");
        if (!Set.of("memory","postgresql").contains(storage) || !Set.of("generated","import").contains(mode))
            throw new IllegalArgumentException("Invalid STORAGE or DATA_MODE");
        String bind = env.getOrDefault("BIND","127.0.0.1");
        if (storage.equals("memory") && !bind.equals("127.0.0.1"))
            throw new IllegalArgumentException("Memory storage is loopback-only");
        String pepper = env.getOrDefault("ID_PEPPER",storage.equals("memory") ? Security.token() : "");
        if (pepper.length()<32) throw new IllegalArgumentException("ID_PEPPER must contain at least 32 characters");
        String password = env.getOrDefault("DEMO_ANALYST_PASSWORD","");
        if (mode.equals("generated") && password.length()<12)
            throw new IllegalArgumentException("Set DEMO_ANALYST_PASSWORD (12 or more characters)");
        String adminId = env.getOrDefault("ADMIN_ID","");
        String adminPassword = env.getOrDefault("ADMIN_PASSWORD","");
        if (!adminId.isEmpty() || !adminPassword.isEmpty()) {
            if (!adminId.matches("[0-9]{8}") || adminPassword.length()<12)
                throw new IllegalArgumentException("ADMIN_ID and ADMIN_PASSWORD must both be configured");
        }
        boolean secure = Boolean.parseBoolean(env.getOrDefault("COOKIE_SECURE","false"));
        String origin = env.getOrDefault("PUBLIC_ORIGIN","");
        if (!origin.isEmpty()) {
            URI uri = URI.create(origin);
            if (uri.getHost()==null || uri.getRawUserInfo()!=null || uri.getRawQuery()!=null || uri.getRawFragment()!=null
                || !uri.getRawPath().isEmpty() || !Set.of("http","https").contains(uri.getScheme()))
                throw new IllegalArgumentException("PUBLIC_ORIGIN must be a bare http(s) origin");
        }
        if (secure && !origin.startsWith("https://")) throw new IllegalArgumentException("Secure cookies require HTTPS PUBLIC_ORIGIN");
        String reviewPassword=env.getOrDefault("APP_REVIEW_PASSWORD","");
        if(!reviewPassword.isEmpty()&&(reviewPassword.length()<16||reviewPassword.length()>128))throw new IllegalArgumentException("APP_REVIEW_PASSWORD must have 16–128 characters");
        int port=Integer.parseInt(env.getOrDefault("PORT","8080"));
        if (port<1 || port>65535) throw new IllegalArgumentException("Invalid PORT");
        return new Config(storage,bind,port,env.getOrDefault("JDBC_URL","jdbc:postgresql://localhost:5432/civiccipher"),
            env.getOrDefault("DB_USER","civiccipher"),env.getOrDefault("DB_PASSWORD",""),pepper,mode,
            Path.of(env.getOrDefault("DATA_DIR","private-data")),password,adminId,adminPassword,secure,origin,ElectionSchedule.from(env),reviewPassword);
    }
    boolean enforceLuhn() { return dataMode.equals("generated"); }
}
