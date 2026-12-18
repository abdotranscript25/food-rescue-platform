package com.foodrescue.reservationservice.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Vérifie que le service refuse de démarrer avec un JWT_SECRET faible en mode strict
class JwtServiceSecretTest {

    // Secret de test construit à l'exécution (64 caractères) : aucune valeur de clé écrite en dur
    private static final String SECRET_FORT = "a".repeat(64);

    private JwtService creer(String secret, boolean strict) {
        JwtService service = new JwtService();
        ReflectionTestUtils.setField(service, "secretKey", secret);
        ReflectionTestUtils.setField(service, "strictSecrets", strict);
        return service;
    }

    @Test
    @DisplayName("Mode strict : le secret par défaut du dépôt est refusé")
    void refuseLeSecretParDefaut() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> creer(JwtService.DEFAULT_SECRET, true).validateSecret());
        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }

    @Test
    @DisplayName("Mode strict : un secret absent ou trop court est refusé")
    void refuseUnSecretFaible() {
        assertThrows(IllegalStateException.class, () -> creer("court", true).validateSecret());
        assertThrows(IllegalStateException.class, () -> creer(null, true).validateSecret());
    }

    @Test
    @DisplayName("Un secret fort est accepté ; hors mode strict, le secret par défaut reste toléré (dev local)")
    void accepteUnSecretFort() {
        assertDoesNotThrow(() -> creer(SECRET_FORT, true).validateSecret());
        assertDoesNotThrow(() -> creer(JwtService.DEFAULT_SECRET, false).validateSecret());
    }

    @Test
    @DisplayName("Jeton partiel (MFA non terminée) refusé, jeton complet accepté")
    void refuseLeJetonPartiel() {
        JwtService service = creer(SECRET_FORT, true);

        assertEquals("user@test.com", service.extractUsername(jeton(false)));
        String partiel = jeton(true);
        assertThrows(JwtException.class, () -> service.extractUsername(partiel));
    }

    private String jeton(boolean partiel) {
        var builder = Jwts.builder().claim("sub", "user@test.com").claim("roles", List.of("ROLE_CONSUMER"));
        if (partiel) {
            builder.claim("mfa_pending", true);
        }
        return builder.signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET_FORT))).compact();
    }
}
