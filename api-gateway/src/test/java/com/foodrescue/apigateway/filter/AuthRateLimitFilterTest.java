package com.foodrescue.apigateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class AuthRateLimitFilterTest {

    private static final List<String> PROXIES = List.of("10.0.0.0/8", " fd00:42::/56 ", "");

    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final AtomicInteger forwardedCount = new AtomicInteger();
    private final GatewayFilterChain chain = ex -> {
        forwardedCount.incrementAndGet();
        return Mono.empty();
    };

    private MockServerWebExchange post(String path, String ip) {
        return MockServerWebExchange.from(MockServerHttpRequest.post(path)
                .remoteAddress(new InetSocketAddress(ip, 5000)).build());
    }

    private MockServerWebExchange postForwarded(String path, String forwardedFor) {
        return MockServerWebExchange.from(MockServerHttpRequest.post(path)
                .header("X-Forwarded-For", forwardedFor)
                .remoteAddress(new InetSocketAddress("10.0.0.1", 5000)).build());
    }

    @Test
    @DisplayName("Les requêtes sous la limite passent")
    void shouldAllowUnderLimit() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(3, List.of(), now::get);

        for (int i = 0; i < 3; i++) {
            MockServerWebExchange exchange = post("/api/auth/login", "1.2.3.4");
            filter.filter(exchange, chain).block();
            assertNull(exchange.getResponse().getStatusCode());
        }
        assertEquals(3, forwardedCount.get());
    }

    @Test
    @DisplayName("Au-delà de la limite : 429 avec message JSON et en-tête Retry-After, sans appeler le service")
    void shouldBlockOverLimit() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(2, List.of(), now::get);
        filter.filter(post("/api/auth/login", "1.2.3.4"), chain).block();
        filter.filter(post("/api/auth/login", "1.2.3.4"), chain).block();

        MockServerWebExchange blocked = post("/api/auth/login", "1.2.3.4");
        filter.filter(blocked, chain).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, blocked.getResponse().getStatusCode());
        assertNotNull(blocked.getResponse().getHeaders().getFirst("Retry-After"));
        assertTrue(blocked.getResponse().getBodyAsString().block().contains("\"status\":429"));
        assertEquals(2, forwardedCount.get());
    }

    @Test
    @DisplayName("La limite est par adresse IP : une autre adresse n'est pas affectée")
    void shouldLimitPerIp() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(1, List.of(), now::get);
        filter.filter(post("/api/auth/login", "1.2.3.4"), chain).block();
        filter.filter(post("/api/auth/login", "1.2.3.4"), chain).block(); // bloquée

        MockServerWebExchange other = post("/api/auth/login", "5.6.7.8");
        filter.filter(other, chain).block();

        assertNull(other.getResponse().getStatusCode());
        assertEquals(2, forwardedCount.get());
    }

    @Test
    @DisplayName("La fenêtre se renouvelle après une minute")
    void shouldResetAfterWindow() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(1, List.of(), now::get);
        filter.filter(post("/api/auth/login", "1.2.3.4"), chain).block();
        MockServerWebExchange blocked = post("/api/auth/login", "1.2.3.4");
        filter.filter(blocked, chain).block();
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, blocked.getResponse().getStatusCode());

        now.addAndGet(61_000L);
        MockServerWebExchange afterWindow = post("/api/auth/login", "1.2.3.4");
        filter.filter(afterWindow, chain).block();

        assertNull(afterWindow.getResponse().getStatusCode());
    }

    @Test
    @DisplayName("Seules les routes sensibles en POST sont limitées (login, register, mfa/validate)")
    void shouldOnlyLimitSensitiveRoutes() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(1, List.of(), now::get);

        for (String path : new String[]{"/api/auth/register", "/api/auth/mfa/validate"}) {
            filter.filter(post(path, "9.9.9.9"), chain).block();
            MockServerWebExchange blocked = post(path, "9.9.9.9");
            filter.filter(blocked, chain).block();
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, blocked.getResponse().getStatusCode(), path);
        }

        for (int i = 0; i < 5; i++) {
            MockServerWebExchange other = post("/api/offers", "9.9.9.9");
            filter.filter(other, chain).block();
            assertNull(other.getResponse().getStatusCode());
            MockServerWebExchange get = MockServerWebExchange.from(MockServerHttpRequest.get("/api/auth/login")
                    .remoteAddress(new InetSocketAddress("9.9.9.9", 5000)).build());
            filter.filter(get, chain).block();
            assertNull(get.getResponse().getStatusCode());
        }
    }

    @Test
    @DisplayName("Derrière des proxys de confiance, la dernière adresse qui n'est pas un proxy est utilisée (IPv4 et IPv6)")
    void shouldUseForwardedForWhenTrusted() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(1, PROXIES, now::get);
        filter.filter(postForwarded("/api/auth/login", "203.0.113.7, 10.0.0.1"), chain).block();

        MockServerWebExchange sameClient = postForwarded("/api/auth/login", "203.0.113.7, 10.0.0.9");
        filter.filter(sameClient, chain).block();
        MockServerWebExchange otherClient = postForwarded("/api/auth/login", "203.0.113.8");
        filter.filter(otherClient, chain).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, sameClient.getResponse().getStatusCode());
        assertNull(otherClient.getResponse().getStatusCode());

        filter.filter(postForwarded("/api/auth/login", "fd7a:115c:a1e0::1, fd00:42::9"), chain).block();
        MockServerWebExchange sameIpv6 = postForwarded("/api/auth/login", "203.0.113.50, fd7a:115c:a1e0::1, 10.0.0.1");
        filter.filter(sameIpv6, chain).block();
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, sameIpv6.getResponse().getStatusCode());
    }

    @Test
    @DisplayName("Un réseau de confiance mal écrit empêche le démarrage")
    void shouldRejectInvalidTrustedProxy() {
        assertThrows(IllegalArgumentException.class, () -> new AuthRateLimitFilter(1, List.of("10.42.0.0")));
    }

    @Test
    @DisplayName("X-Forwarded-For est ignoré quand le proxy n'est pas de confiance (anti-contournement)")
    void shouldIgnoreForwardedForWhenNotTrusted() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(1, List.of(), now::get);
        filter.filter(postForwarded("/api/auth/login", "203.0.113.7"), chain).block();

        MockServerWebExchange spoofed = postForwarded("/api/auth/login", "203.0.113.99"); // même adresse réelle, en-tête différent
        filter.filter(spoofed, chain).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, spoofed.getResponse().getStatusCode());
    }

    @Test
    @DisplayName("Adresse inconnue ou X-Forwarded-For invalide : traité sans erreur")
    void shouldHandleUnknownOrInvalidAddress() {
        AuthRateLimitFilter trusting = new AuthRateLimitFilter(5, PROXIES, now::get);

        MockServerWebExchange noAddress = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login").build());
        trusting.filter(noAddress, chain).block();
        MockServerWebExchange emptyForwarded = postForwarded("/api/auth/login", " , ");
        trusting.filter(emptyForwarded, chain).block();
        MockServerWebExchange longForwarded = postForwarded("/api/auth/login", "x".repeat(60));
        trusting.filter(longForwarded, chain).block();

        assertNull(noAddress.getResponse().getStatusCode());
        assertNull(emptyForwarded.getResponse().getStatusCode());
        assertNull(longForwarded.getResponse().getStatusCode());
    }

    @Test
    @DisplayName("La table de suivi est nettoyée quand elle devient très grande")
    void shouldCleanUpWhenTableIsLarge() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(100, PROXIES, now::get);
        for (int i = 0; i < 10_005; i++) {
            filter.filter(postForwarded("/api/auth/login", "198.18." + (i / 256) + "." + (i % 256)), chain).block();
        }
        now.addAndGet(120_000L);

        MockServerWebExchange exchange = postForwarded("/api/auth/login", "203.0.113.1");
        filter.filter(exchange, chain).block();

        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    @DisplayName("Ordre d'exécution : après l'identifiant de requête")
    void shouldRunAfterRequestId() {
        assertEquals(-150, new AuthRateLimitFilter(1, List.of()).getOrder());
    }
}