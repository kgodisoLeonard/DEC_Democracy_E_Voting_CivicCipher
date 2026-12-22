package org.civiccipher;

import com.sun.net.httpserver.HttpExchange;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;

/** Private demo gate, separate from voter and analyst sessions. Tokens are short-lived,
 * authenticated with a purpose-specific HMAC key and safe across container restarts. */
final class ReviewerGate {
    private static final String COOKIE="cc_review";
    private static final int TTL=1800;
    private final boolean secure,enabled;
    private final String signingKey,passwordHash;
    ReviewerGate(Config cfg){
        enabled=!cfg.reviewPassword().isEmpty();secure=cfg.secureCookie();
        signingKey=enabled?Security.key(cfg.pepper(),"review-signing",cfg.reviewPassword()):"";
        passwordHash=enabled?Security.password(cfg.reviewPassword()):"";
    }
    boolean enabled(){return enabled;}
    boolean authenticate(String user,String password){
        boolean valid=enabled&&Security.verify(password,passwordHash);
        return valid&&"reviewer".equals(user);
    }
    private String cookie(HttpExchange x){
        for(String header:x.getRequestHeaders().getOrDefault("Cookie",List.of()))for(String part:header.split(";")){
            String s=part.trim();if(s.startsWith(COOKIE+"="))return s.substring(COOKIE.length()+1);
        }
        return "";
    }
    boolean allowed(HttpExchange x){return !enabled||valid(cookie(x),Instant.now());}
    boolean valid(String token,Instant now){
        if(!token.matches("[0-9]{1,12}\\.[A-Za-z0-9_-]{43}\\.[a-f0-9]{64}"))return false;
        String[] pieces=token.split("\\.");
        long expiry=Long.parseLong(pieces[0]),current=now.getEpochSecond();
        if(expiry<=current||expiry>current+TTL)return false;
        String expected=Security.key(signingKey,"review-token",pieces[0]+"."+pieces[1]);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),pieces[2].getBytes(StandardCharsets.US_ASCII));
    }
    String create(Instant now){
        String payload=(now.getEpochSecond()+TTL)+"."+Security.token();
        return payload+"."+Security.key(signingKey,"review-token",payload);
    }
    private void set(HttpExchange x,String value,int age){
        x.getResponseHeaders().add("Set-Cookie",COOKIE+"="+value+"; Path=/; HttpOnly; SameSite=Strict; Max-Age="+age+(secure?"; Secure":""));
    }
    void issue(HttpExchange x){set(x,create(Instant.now()),TTL);}
    void clear(HttpExchange x){set(x,"",0);}
}
