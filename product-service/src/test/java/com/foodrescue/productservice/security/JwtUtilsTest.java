package com.foodrescue.productservice.security;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.Key;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilsTest {

    // ⬇️ AJOUT : Demande à Gitleaks d'ignorer cette ligne (faux positif pour les tests)
    // gitleaks:allow
    private static final String SECRET = "dGVzdHNlY3JldGtleWZvcnRlc3Rpbmdvbmx5d2l0aDMyK2NoYXJzMTIzNDU2";

    private JwtUtils jwtUtils;

    @BeforeEach
    void setUp() {
        jwtUtils = new JwtUtils();
        ReflectionTestUtils.setField(jwtUtils, "jwtSecret", SECRET);
    }

    private String token(long ttlMillis, String userId, List<String> roles) {
        Key key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET));
        JwtBuilder builder = Jwts.builder()
                .setSubject("martin@test.com")
                .setExpiration(new Date(System.currentTimeMillis() + ttlMillis));
        if (userId != null) {
            builder.claim("userId", userId);
        }
        if (roles != null) {
            builder.claim("roles", roles);
        }
        return builder.signWith(key).compact();
    }

    @Test
    @DisplayName("validateJwtToken : accepte un token valide")
    void validate_shouldAcceptValidToken() {
        assertTrue(jwtUtils.validateJwtToken(token(60_000, "u1", null)));
    }

    @Test
    @DisplayName("validateJwtToken : refuse un token expiré, falsifié ou vide")
    void validate_shouldRejectInvalidTokens() {
        assertFalse(jwtUtils.validateJwtToken(token(-60_000, "u1", null)));
        assertFalse(jwtUtils.validateJwtToken(token(60_000, "u1", null) + "x"));
        assertFalse(jwtUtils.validateJwtToken("n'importe quoi"));
    }

    @Test
    @DisplayName("getUsernameFromJwtToken : retourne le subject")
    void username_shouldBeSubject() {
        assertEquals("martin@test.com", jwtUtils.getUsernameFromJwtToken(token(60_000, "u1", null)));
    }

    @Test
    @DisplayName("getUserIdFromJwtToken : lit le claim userId, null si absent ou token invalide")
    void userId_shouldBeReadFromClaim() {
        assertEquals("merchant-uuid-1", jwtUtils.getUserIdFromJwtToken(token(60_000, "merchant-uuid-1", null)));
        assertNull(jwtUtils.getUserIdFromJwtToken(token(60_000, null, null)));
        assertNull(jwtUtils.getUserIdFromJwtToken("token invalide"));
    }

    @Test
    @DisplayName("getRolesFromJwtToken : lit les rôles, liste vide si absents ou token invalide")
    void roles_shouldBeReadFromClaim() {
        assertEquals(List.of("ROLE_MERCHANT"), jwtUtils.getRolesFromJwtToken(token(60_000, "u1", List.of("ROLE_MERCHANT"))));
        assertTrue(jwtUtils.getRolesFromJwtToken(token(60_000, "u1", null)).isEmpty());
        assertTrue(jwtUtils.getRolesFromJwtToken("token invalide").isEmpty());
    }
}