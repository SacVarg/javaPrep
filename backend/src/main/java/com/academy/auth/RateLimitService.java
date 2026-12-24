package com.academy.auth;

import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small in-process fixed-window limiter. It protects single-instance deployments
 * (the free-tier target) without requiring Redis. For horizontal scaling this should
 * be replaced by a shared counter (e.g. Redis or API gateway rate limiting).
 */
@Service
public class RateLimitService {

    private record Window(long minute, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public boolean allow(String key, int limitPerMinute) {
        if (limitPerMinute <= 0) {
            return true;
        }
        long currentMinute = System.currentTimeMillis() / 60_000;
        Window updated = windows.compute(key, (k, existing) -> {
            if (existing == null || existing.minute() != currentMinute) {
                return new Window(currentMinute, 1);
            }
            return new Window(currentMinute, existing.count() + 1);
        });
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(e -> e.getValue().minute() < currentMinute - 1);
        }
        return updated.count() <= limitPerMinute;
    }
}
