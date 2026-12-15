package util;

import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small in-memory rate limiter for the account endpoints (resets when Tomcat restarts).
 * Behind a reverse proxy request.getRemoteAddr() is the proxy's address: then all visitors share the
 * "per IP" limits, so read the real address from the proxy's header (e.g. X-Forwarded-For) in AuthServlet.
 */
public final class RateLimiter {
    private RateLimiter() {}

    private static final long MIN = 60_000L, HOUR = 60 * MIN;
    private static final ConcurrentHashMap<String, ArrayDeque<Long>> HITS = new ConcurrentHashMap<>();
    private static long lastSweep = 0;

    /** true = allowed (and counted); false = more than 'max' hits in the last 'windowMs'. */
    public static boolean allow(String key, int max, long windowMs) {
        long now = System.currentTimeMillis();
        sweep(now);
        ArrayDeque<Long> q = HITS.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            if (q.size() >= max) return false;
            q.addLast(now);
            return true;
        }
    }

    /**
     * The limits of /api/auth/*:
     *  - actions that send an email (register, resend, forgot): 10 per hour per IP and 5 per hour per email address,
     *    so the site cannot be used to flood somebody's inbox;
     *  - actions that check a secret (login, verify, reset, change-password): 40 per 10 minutes per IP.
     */
    public static boolean allowAuth(String action, String ip, String email) {
        String e = email == null ? "" : email.trim().toLowerCase();
        if (e.length() > 254) e = e.substring(0, 254);
        switch (action) {
            case "/register":
            case "/resend":
            case "/forgot":
                return allow("mail-ip:" + ip, 10, HOUR) && allow("mail-to:" + e, 5, HOUR);
            case "/login":
            case "/verify":
            case "/reset":
            case "/change-password":
                return allow("try-ip:" + ip, 40, 10 * MIN);
            default:
                return true;
        }
    }

    /** Forgets keys that have been quiet for an hour (so the map cannot grow forever). */
    private static synchronized void sweep(long now) {
        if (now - lastSweep < MIN) return;
        lastSweep = now;
        HITS.entrySet().removeIf(en -> {
            synchronized (en.getValue()) {
                Long last = en.getValue().peekLast();
                return last == null || now - last > HOUR;
            }
        });
    }
}
