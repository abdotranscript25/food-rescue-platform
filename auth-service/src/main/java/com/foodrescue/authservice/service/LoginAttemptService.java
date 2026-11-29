package com.foodrescue.authservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// ⬇️ AJOUT : limite les tentatives de connexion et de validation MFA (protection contre la force brute).
// Après N échecs consécutifs, la clé (e-mail) est bloquée pendant une durée donnée.
// Stockage en mémoire : suffisant pour une instance unique ; à remplacer par Redis si le service est répliqué.
@Service
public class LoginAttemptService {

    private static final class Attempt {
        volatile int failures;
        volatile long lastFailure;
        volatile long lockedUntil;
    }

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    @Value("${app.security.max-failed-attempts:5}")
    private int maxFailedAttempts;

    @Value("${app.security.lock-minutes:15}")
    private long lockMinutes;

    public void assertNotBlocked(String key) {
        Attempt attempt = attempts.get(normalize(key));
        if (attempt == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (attempt.lockedUntil > now) {
            long minutes = Math.max(1, (attempt.lockedUntil - now + 59_999) / 60_000);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Trop de tentatives échouées. Réessayez dans " + minutes + " minute(s).");
        }
    }

    public void recordFailure(String key) {
        long now = System.currentTimeMillis();
        long windowMs = lockMinutes * 60_000;

        attempts.compute(normalize(key), (k, attempt) -> {
            // Pas d'échec récent (ou blocage terminé) : on repart de zéro
            if (attempt == null || now - attempt.lastFailure > windowMs) {
                attempt = new Attempt();
            }
            attempt.failures++;
            attempt.lastFailure = now;
            if (attempt.failures >= maxFailedAttempts) {
                attempt.lockedUntil = now + windowMs;
            }
            return attempt;
        });

        // Nettoyage pour que la mémoire ne grossisse pas indéfiniment
        if (attempts.size() > 10_000) {
            attempts.values().removeIf(a -> now - a.lastFailure > windowMs);
        }
    }

    public void reset(String key) {
        attempts.remove(normalize(key));
    }

    private String normalize(String key) {
        return key == null ? "" : key.trim().toLowerCase();
    }
}