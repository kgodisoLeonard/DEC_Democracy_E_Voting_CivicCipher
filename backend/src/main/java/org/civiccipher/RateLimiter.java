package org.civiccipher;

import java.util.HashMap;
import java.util.Map;

/** Bounded single-process limiter. The edge proxy separately limits requests by address. */
final class RateLimiter {
    private record Window(long expires, int count) {}
    private final Map<String,Window> windows = new HashMap<>();
    private final int maxKeys;
    RateLimiter(int maxKeys) { this.maxKeys=maxKeys; }
    synchronized boolean allow(String key,int limit,long durationMillis) {
        long now=System.currentTimeMillis();
        Window state=windows.get(key);
        if(state==null || state.expires()<=now) {
            if(windows.size()>=maxKeys)windows.entrySet().removeIf(e->e.getValue().expires()<=now);
            if(windows.size()>=maxKeys&&!windows.containsKey(key))return false;
            windows.put(key,new Window(now+durationMillis,1));return true;
        }
        if(state.count()>=limit)return false;
        windows.put(key,new Window(state.expires(),state.count()+1));return true;
    }
}
