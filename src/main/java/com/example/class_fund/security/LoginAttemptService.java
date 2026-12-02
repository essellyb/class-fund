package com.example.class_fund.security;


import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Locks a login identifier for 15 minutes after 5 wrong passwords.
 * In memory, which is fine for a single instance. Move it to the database or Redis if you ever run two.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(15);

    private record State(int failures, Instant lockedUntil) {}

    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();

    public boolean isLocked(String key) {
        State s = states.get(key);
        return s != null && s.lockedUntil() != null && s.lockedUntil().isAfter(Instant.now());
    }

    public void failed(String key) {
        if (key == null || key.isBlank()) return;
        states.merge(key, new State(1, null), (old, ignored) -> {
            boolean lockExpired = old.lockedUntil() != null && old.lockedUntil().isBefore(Instant.now());
            int failures = (lockExpired ? 0 : old.failures()) + 1;
            return failures >= MAX_FAILURES
                    ? new State(0, Instant.now().plus(LOCK_TIME))
                    : new State(failures, null);
        });
    }

    public void succeeded(String key) {
        if (key != null) states.remove(key);
    }
}