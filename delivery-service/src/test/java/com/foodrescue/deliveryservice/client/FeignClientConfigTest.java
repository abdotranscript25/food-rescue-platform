package com.foodrescue.deliveryservice.client;

import com.foodrescue.deliveryservice.security.JwtService;
import feign.Request;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class FeignClientConfigTest {

    @Autowired
    @Qualifier("requestInterceptor")
    private RequestInterceptor requestInterceptor;

    @Autowired
    private JwtService jwtService;

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private String authorizationOf(RequestTemplate template) {
        Collection<String> values = template.headers().get("Authorization");
        return (values == null || values.isEmpty()) ? null : values.iterator().next();
    }

    private void currentRequestHasHeader(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", value);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    @DisplayName("Tous les appels utilisent un jeton système, jamais celui du livreur, avec ou sans requête en cours")
    void callsShouldAlwaysUseSystemToken() {
        assertSystemToken(new RequestTemplate().method(Request.HttpMethod.PUT).uri("/api/reservations/100/complete"));

        currentRequestHasHeader("Bearer jeton-livreur");
        assertSystemToken(new RequestTemplate().method(Request.HttpMethod.GET).uri("/api/reservations/100"));
        assertSystemToken(new RequestTemplate().method(Request.HttpMethod.PUT).uri("/api/reservations/100/complete"));
    }

    private void assertSystemToken(RequestTemplate template) {
        requestInterceptor.apply(template);

        String header = authorizationOf(template);
        assertNotNull(header);
        assertNotEquals("Bearer jeton-livreur", header);
        String token = header.substring(7);
        assertEquals("system", jwtService.extractUserId(token));
        assertTrue(jwtService.extractAuthorities(token).stream().anyMatch(a -> "ROLE_SYSTEM".equals(a.getAuthority())));
    }
}
