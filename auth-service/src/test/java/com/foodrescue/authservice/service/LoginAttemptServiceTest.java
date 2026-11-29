package com.foodrescue.authservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LoginAttemptServiceTest {

    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        service = new LoginAttemptService();
        ReflectionTestUtils.setField(service, "maxFailedAttempts", 3);
        ReflectionTestUtils.setField(service, "lockMinutes", 15L);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> attempts() {
        return (Map<String, Object>) ReflectionTestUtils.getField(service, "attempts");
    }

    @Test
    @DisplayName("Un compte sans échec n'est pas bloqué")
    void shouldNotBlockUnknownKey() {
        assertDoesNotThrow(() -> service.assertNotBlocked("alice@test.com"));
    }

    @Test
    @DisplayName("Le compte est bloqué (429) après le nombre maximal d'échecs, avec la durée dans le message")
    void shouldBlockAfterMaxFailures() {
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        assertDoesNotThrow(() -> service.assertNotBlocked("alice@test.com"));

        service.recordFailure("alice@test.com");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.assertNotBlocked("alice@test.com"));
        assertEquals(429, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("minute"));
    }

    @Test
    @DisplayName("La clé est insensible à la casse et aux espaces")
    void shouldNormalizeKeys() {
        service.recordFailure("Alice@Test.com ");
        service.recordFailure(" alice@test.com");
        service.recordFailure("ALICE@TEST.COM");

        assertThrows(ResponseStatusException.class, () -> service.assertNotBlocked("alice@test.com"));
    }

    @Test
    @DisplayName("Une clé nulle est tolérée")
    void shouldTolerateNullKey() {
        service.recordFailure(null);
        assertDoesNotThrow(() -> service.assertNotBlocked(null));
        service.reset(null);
    }

    @Test
    @DisplayName("reset() débloque le compte (connexion réussie)")
    void resetShouldUnblock() {
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        assertThrows(ResponseStatusException.class, () -> service.assertNotBlocked("alice@test.com"));

        service.reset("alice@test.com");

        assertDoesNotThrow(() -> service.assertNotBlocked("alice@test.com"));
    }

    @Test
    @DisplayName("Les comptes sont indépendants les uns des autres")
    void accountsShouldBeIndependent() {
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");

        assertDoesNotThrow(() -> service.assertNotBlocked("bob@test.com"));
    }

    @Test
    @DisplayName("Le blocage expire une fois la durée écoulée")
    void lockShouldExpire() {
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        Object attempt = attempts().get("alice@test.com");
        ReflectionTestUtils.setField(attempt, "lockedUntil", System.currentTimeMillis() - 1000);

        assertDoesNotThrow(() -> service.assertNotBlocked("alice@test.com"));
    }

    @Test
    @DisplayName("Des échecs anciens ne comptent plus : le compteur repart de zéro")
    void oldFailuresShouldBeForgotten() {
        service.recordFailure("alice@test.com");
        service.recordFailure("alice@test.com");
        Object attempt = attempts().get("alice@test.com");
        ReflectionTestUtils.setField(attempt, "lastFailure", System.currentTimeMillis() - 16 * 60_000L);

        service.recordFailure("alice@test.com"); // devrait être le 1er échec d'une nouvelle série

        assertDoesNotThrow(() -> service.assertNotBlocked("alice@test.com"));
    }

    @Test
    @DisplayName("Le nettoyage s'exécute quand la table devient très grande")
    void shouldCleanUpWhenTableIsLarge() {
        for (int i = 0; i < 10_005; i++) {
            service.recordFailure("user" + i + "@test.com");
        }

        assertDoesNotThrow(() -> service.assertNotBlocked("user1@test.com"));
    }
}