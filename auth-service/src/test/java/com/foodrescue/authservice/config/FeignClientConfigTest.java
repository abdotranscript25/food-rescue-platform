package com.foodrescue.authservice.config;

import com.foodrescue.authservice.service.JwtService;
import feign.Request;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class FeignClientConfigTest {

    @Autowired
    @Qualifier("requestInterceptor")
    private RequestInterceptor requestInterceptor;

    @Autowired
    private JwtService jwtService;

    @Test
    @DisplayName("Les appels vers le user-service portent un jeton système (ROLE_SYSTEM)")
    void shouldAddSystemToken() {
        RequestTemplate template = new RequestTemplate().method(Request.HttpMethod.POST).uri("/api/users/profiles");

        requestInterceptor.apply(template);

        Collection<String> values = template.headers().get("Authorization");
        assertNotNull(values);
        String header = values.iterator().next();
        assertTrue(header.startsWith("Bearer "));

        String token = header.substring(7);
        assertEquals("system", jwtService.extractClaim(token, claims -> claims.get("userId", String.class)));
        @SuppressWarnings("unchecked")
        List<String> roles = jwtService.extractClaim(token, claims -> claims.get("roles", List.class));
        assertTrue(roles.contains("ROLE_SYSTEM"));
        assertFalse(jwtService.isPartialToken(token));
    }

    @Test
    @DisplayName("Le jeton système est court et valide")
    void systemTokenShouldBeShortLived() {
        String token = jwtService.generateSystemToken();

        assertFalse(jwtService.isTokenExpired(token));
        long ttl = jwtService.extractExpiration(token).getTime() - System.currentTimeMillis();
        assertTrue(ttl <= 60_000);
        assertEquals("system-auth-service", jwtService.extractUsername(token));
    }
}