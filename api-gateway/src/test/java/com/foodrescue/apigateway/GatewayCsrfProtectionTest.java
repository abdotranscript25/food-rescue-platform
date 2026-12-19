package com.foodrescue.apigateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Un autre site ne doit pas pouvoir agir avec le cookie de session d'un utilisateur connecté (CSRF, SCRUM-63).
// Vraie Gateway devant un faux service : on vérifie aussi que la requête refusée n'atteint jamais le service.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "app.cors.allowed-origins=https://app.example"
})
class GatewayCsrfProtectionTest {

    private static final AtomicInteger RECEIVED = new AtomicInteger();
    private static final DisposableServer SERVICE = HttpServer.create().host("127.0.0.1").port(0)
            .handle((request, response) -> {
                RECEIVED.incrementAndGet();
                return response.status(200).sendString(Mono.just("ok"));
            })
            .bindNow();

    @DynamicPropertySource
    static void fakeDiscovery(DynamicPropertyRegistry registry) {
        for (String service : new String[]{"reservation-service", "payment-service"}) {
            registry.add("spring.cloud.discovery.client.simple.instances." + service + "[0].uri",
                    () -> "http://127.0.0.1:" + SERVICE.port());
        }
    }

    @AfterAll
    static void stop() {
        SERVICE.disposeNow();
    }

    @Autowired
    private WebTestClient client;

    @BeforeEach
    void reset() {
        RECEIVED.set(0);
    }

    private int send(HttpMethod method, String path, String cookie, String... headers) {
        WebTestClient.RequestBodySpec request = client.method(method).uri(path);
        if (cookie != null) {
            request.cookie("jwt", cookie);
        }
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return request.exchange().returnResult(Void.class).getStatus().value();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example", "https://app.example.evil.example", "http://app.example", "null"})
    @DisplayName("Requête avec le cookie depuis une autre origine : 403, le service n'est pas appelé")
    void shouldRefuseOtherOrigin(String origin) {
        assertEquals(403, send(HttpMethod.POST, "/api/reservations", "jeton", "Origin", origin));
        assertEquals(0, RECEIVED.get());
    }

    @ParameterizedTest
    @CsvSource({"POST,cross-site", "PUT,cross-site", "DELETE,cross-site", "PATCH,cross-site", "POST,same-site"})
    @DisplayName("Sans Origin, mais signalée par le navigateur comme venant d'un autre site : 403")
    void shouldRefuseOtherSiteWithoutOrigin(String method, String site) {
        assertEquals(403, send(HttpMethod.valueOf(method), "/api/reservations/1", "jeton", "Sec-Fetch-Site", site));
        assertEquals(0, RECEIVED.get());
    }

    @Test
    @DisplayName("Sans Origin, le Referer d'un autre site est refusé")
    void shouldRefuseOtherReferer() {
        assertEquals(403, send(HttpMethod.POST, "/api/reservations", "jeton", "Referer", "https://evil.example/page"));
        assertEquals(403, send(HttpMethod.POST, "/api/reservations", "jeton", "Referer", "https://app.example.evil.example/"));
        assertEquals(403, send(HttpMethod.POST, "/api/reservations", "jeton", "Referer", "pas une adresse"));
        assertEquals(0, RECEIVED.get());
    }

    @Test
    @DisplayName("Avec le cookie mais sans aucune indication de provenance : 403")
    void shouldRefuseUnknownSource() {
        assertEquals(403, send(HttpMethod.POST, "/api/reservations", "jeton"));
        assertEquals(0, RECEIVED.get());
    }

    @Test
    @DisplayName("Le site de l'application fonctionne normalement")
    void shouldAllowTheApplication() {
        assertEquals(200, send(HttpMethod.POST, "/api/reservations", "jeton", "Origin", "https://app.example", "Sec-Fetch-Site", "same-origin"));
        assertEquals(200, send(HttpMethod.POST, "/api/reservations", "jeton", "Origin", "https://app.example", "Sec-Fetch-Site", "same-site"));
        assertEquals(200, send(HttpMethod.POST, "/api/reservations", "jeton", "Referer", "https://app.example/offres"));
        assertEquals(200, send(HttpMethod.POST, "/api/reservations", "jeton", "Sec-Fetch-Site", "same-origin"));
        assertEquals(200, send(HttpMethod.GET, "/api/reservations/1", "jeton"));
        assertEquals(5, RECEIVED.get());
    }

    @Test
    @DisplayName("Sans cookie de session, pas de risque CSRF : webhook Stripe et clients avec jeton Bearer passent")
    void shouldAllowCallsWithoutCookie() {
        assertEquals(200, send(HttpMethod.POST, "/api/payments/webhook", null, "Stripe-Signature", "t=1,v1=abc"));
        assertEquals(200, send(HttpMethod.POST, "/api/reservations", null, "Authorization", "Bearer jeton"));
        assertEquals(2, RECEIVED.get());
    }
}
