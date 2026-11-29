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
    @DisplayName("Les lectures (GET) utilisent un jeton système, même si une requête utilisateur est en cours")
    void getCallsShouldUseSystemToken() {
        currentRequestHasHeader("Bearer jeton-livreur");
        RequestTemplate template = new RequestTemplate().method(Request.HttpMethod.GET).uri("/api/reservations/100");

        requestInterceptor.apply(template);

        String header = authorizationOf(template);
        assertNotNull(header);
        assertNotEquals("Bearer jeton-livreur", header);
        String token = header.substring(7);
        assertEquals("system", jwtService.extractUserId(token));
        assertTrue(jwtService.extractAuthorities(token).stream().anyMatch(a -> "ROLE_SYSTEM".equals(a.getAuthority())));
    }

    @Test
    @DisplayName("Les écritures propagent l'en-tête Authorization de la requête en cours")
    void writeCallsShouldForwardCurrentAuthorization() {
        currentRequestHasHeader("Bearer jeton-livreur");
        RequestTemplate template = new RequestTemplate().method(Request.HttpMethod.PUT).uri("/api/reservations/100/complete");

        requestInterceptor.apply(template);

        assertEquals("Bearer jeton-livreur", authorizationOf(template));
    }

    @Test
    @DisplayName("Sans requête en cours (ou sans en-tête), aucun en-tête n'est ajouté pour une écriture")
    void writeCallsWithoutRequestShouldHaveNoHeader() {
        RequestTemplate withoutRequest = new RequestTemplate().method(Request.HttpMethod.PUT).uri("/api/reservations/100/complete");
        requestInterceptor.apply(withoutRequest);
        assertNull(authorizationOf(withoutRequest));

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        RequestTemplate withoutHeader = new RequestTemplate().method(Request.HttpMethod.PUT).uri("/api/reservations/101/complete");
        requestInterceptor.apply(withoutHeader);
        assertNull(authorizationOf(withoutHeader));
    }
}