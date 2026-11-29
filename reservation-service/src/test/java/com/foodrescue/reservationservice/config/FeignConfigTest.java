package com.foodrescue.reservationservice.config;

import com.foodrescue.reservationservice.security.JwtService;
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
class FeignConfigTest {

    @Autowired
    @Qualifier("requestInterceptor")
    private RequestInterceptor requestInterceptor;

    @Autowired
    private JwtService jwtService;

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private RequestTemplate template(Request.HttpMethod method, String uri) {
        return new RequestTemplate().method(method).uri(uri);
    }

    private void currentRequestHasHeader(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", value);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private String authorizationOf(RequestTemplate template) {
        Collection<String> values = template.headers().get("Authorization");
        return (values == null || values.isEmpty()) ? null : values.iterator().next();
    }

    @Test
    @DisplayName("Les appels de stock utilisent un jeton système, jamais celui de l'utilisateur")
    void stockCallsShouldUseSystemToken() {
        currentRequestHasHeader("Bearer jeton-utilisateur");
        RequestTemplate decrement = template(Request.HttpMethod.PUT, "/api/offers/5/decrement");
        RequestTemplate increment = template(Request.HttpMethod.PUT, "/api/offers/5/increment");

        requestInterceptor.apply(decrement);
        requestInterceptor.apply(increment);

        for (RequestTemplate t : new RequestTemplate[]{decrement, increment}) {
            String header = authorizationOf(t);
            assertNotNull(header);
            assertTrue(header.startsWith("Bearer "));
            assertNotEquals("Bearer jeton-utilisateur", header);
            String token = header.substring(7);
            assertTrue(jwtService.extractAuthorities(token).stream().anyMatch(a -> "ROLE_SYSTEM".equals(a.getAuthority())));
        }
    }

    @Test
    @DisplayName("Les appels au user-service utilisent un jeton système")
    void userServiceCallsShouldUseSystemToken() {
        RequestTemplate t = template(Request.HttpMethod.GET, "/api/users/profiles/abc");

        requestInterceptor.apply(t);

        String header = authorizationOf(t);
        assertNotNull(header);
        assertEquals("system", jwtService.extractUserId(header.substring(7)));
    }

    @Test
    @DisplayName("Les autres appels propagent l'en-tête Authorization de la requête en cours")
    void otherCallsShouldForwardCurrentAuthorization() {
        currentRequestHasHeader("Bearer jeton-utilisateur");
        RequestTemplate t = template(Request.HttpMethod.GET, "/api/offers/5");

        requestInterceptor.apply(t);

        assertEquals("Bearer jeton-utilisateur", authorizationOf(t));
    }

    @Test
    @DisplayName("Sans requête en cours (ou sans en-tête), aucun en-tête n'est ajouté")
    void otherCallsWithoutRequestShouldHaveNoHeader() {
        RequestTemplate withoutRequest = template(Request.HttpMethod.GET, "/api/offers/5");
        requestInterceptor.apply(withoutRequest);
        assertNull(authorizationOf(withoutRequest));

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        RequestTemplate withoutHeader = template(Request.HttpMethod.GET, "/api/offers/6");
        requestInterceptor.apply(withoutHeader);
        assertNull(authorizationOf(withoutHeader));
    }
}