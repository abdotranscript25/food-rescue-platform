package com.foodrescue.authservice.service;

import com.foodrescue.authservice.entity.Role;
import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.entity.UserStatus;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    // ⬇️ AJOUT : gitleaks:allow pour ignorer cette fausse clé de test
    private static final String STRONG_SECRET = "dGVzdHNlY3JldGtleWZvcnRlc3Rpbmdvbmx5d2l0aDMyK2NoYXJzMTIzNDU2"; // gitleaks:allow

    private JwtService jwtService;
    private User user;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", STRONG_SECRET);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 1_800_000L);
        ReflectionTestUtils.setField(jwtService, "partialJwtExpiration", 300_000L);
        user = User.builder()
                .id("user-1").firstName("Alice").lastName("Test")
                .email("alice@test.com").password("x")
                .role(Role.CONSUMER).status(UserStatus.ACTIVE).build();
    }

    @Test
    @DisplayName("La durée du cookie suit la durée du jeton (30 min = 1800 s)")
    void expirationSecondsShouldFollowConfiguration() {
        assertEquals(1800L, jwtService.getExpirationSeconds());
    }

    @Test
    @DisplayName("auth_time : l'instant de connexion est stocké dans le jeton")
    void authTimeShouldBeStored() {
        long before = System.currentTimeMillis();
        String token = jwtService.generateToken(user);
        Long authTime = jwtService.extractAuthTime(token);

        assertNotNull(authTime);
        assertTrue(authTime >= before && authTime <= System.currentTimeMillis());
    }

    @Test
    @DisplayName("auth_time : un instant imposé est conservé (renouvellement de session)")
    void explicitAuthTimeShouldBeKept() {
        long threeHoursAgo = System.currentTimeMillis() - 3 * 3_600_000L;

        String token = jwtService.generateToken(user, threeHoursAgo);

        assertEquals(threeHoursAgo, jwtService.extractAuthTime(token));
    }

    @Test
    @DisplayName("auth_time : à défaut, la date d'émission du jeton est utilisée (jetons antérieurs à ce changement)")
    void authTimeShouldFallbackToIssuedAt() {
        String partial = jwtService.generatePartialToken("alice@test.com"); // ce jeton n'a pas de claim auth_time

        assertNotNull(jwtService.extractAuthTime(partial));
    }

    @Test
    @DisplayName("auth_time : null pour un jeton illisible")
    void authTimeShouldBeNullForInvalidToken() {
        assertNull(jwtService.extractAuthTime("pas.un.jeton"));
    }

    @Test
    @DisplayName("Secret : en mode strict, le secret par défaut du dépôt est refusé au démarrage")
    void strictModeShouldRejectDefaultSecret() {
        ReflectionTestUtils.setField(jwtService, "strictSecrets", true);
        ReflectionTestUtils.setField(jwtService, "secretKey", JwtService.DEFAULT_SECRET);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> jwtService.validateSecret());

        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }

    @Test
    @DisplayName("Secret : en mode strict, un secret trop court ou absent est refusé")
    void strictModeShouldRejectWeakSecret() {
        ReflectionTestUtils.setField(jwtService, "strictSecrets", true);

        ReflectionTestUtils.setField(jwtService, "secretKey", "court");
        assertThrows(IllegalStateException.class, () -> jwtService.validateSecret());

        ReflectionTestUtils.setField(jwtService, "secretKey", null);
        assertThrows(IllegalStateException.class, () -> jwtService.validateSecret());
    }

    @Test
    @DisplayName("Secret : un secret fort est accepté en mode strict ; le mode non strict tolère le secret par défaut")
    void strictModeShouldAcceptStrongSecret() {
        ReflectionTestUtils.setField(jwtService, "strictSecrets", true);
        assertDoesNotThrow(() -> jwtService.validateSecret());

        ReflectionTestUtils.setField(jwtService, "strictSecrets", false);
        ReflectionTestUtils.setField(jwtService, "secretKey", JwtService.DEFAULT_SECRET);
        assertDoesNotThrow(() -> jwtService.validateSecret());
    }

    @Test
    @DisplayName("name : nom complet dans le jeton, sans « null » quand le prénom ou le nom manque")
    void nameClaimShouldHandleMissingParts() {
        assertEquals("Alice Test", nameIn(jwtService.generateToken(user)));
        user.setFirstName(null);
        assertEquals("Test", nameIn(jwtService.generateToken(user)));
        user.setLastName(null);
        assertEquals("", nameIn(jwtService.generateToken(user)));
    }

    private String nameIn(String token) {
        return Jwts.parser().verifyWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(STRONG_SECRET))).build()
                .parseSignedClaims(token).getPayload().get("name", String.class);
    }
}
