package com.foodrescue.apigateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Vraie Gateway devant un faux auth-service, configurée comme sur le cluster (derrière le WAF et Traefik) (SCRUM-63)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "spring.main.cloud-platform=kubernetes",
        "app.rate-limit.auth-per-minute=2",
        "app.rate-limit.trusted-proxies=10.42.0.0/16"
})
class GatewayLoginProtectionTest {

    private static final DisposableServer AUTH_SERVICE = HttpServer.create().host("127.0.0.1").port(0)
            .handle((request, response) -> response.status(200).sendString(Mono.just("auth-service")))
            .bindNow();

    @DynamicPropertySource
    static void fakeDiscovery(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.auth-service[0].uri",
                () -> "http://127.0.0.1:" + AUTH_SERVICE.port());
    }

    @AfterAll
    static void stop() {
        AUTH_SERVICE.disposeNow();
    }

    @LocalServerPort
    private int port;

    @Autowired
    private WebTestClient client;

    private int login(String path, String forwardedFor) {
        return client.post().uri(URI.create("http://localhost:" + port + path))
                .header("X-Forwarded-For", forwardedFor)
                .exchange().returnResult(Void.class).getStatus().value();
    }

    // En-tête reçu par la Gateway : adresse du client ajoutée par tailscale serve et le WAF, puis adresse du pod WAF
    private static String through(String clientIp) {
        return clientIp + ", " + clientIp + ", 10.42.3.222";
    }

    @Test
    @DisplayName("Pas de route automatique /auth-service/** : elle contournerait la limite et les blocages de chemins")
    void shouldNotExposeAutomaticRoutes() {
        assertEquals(200, login("/api/auth/login", through("100.64.0.1")));
        assertEquals(404, login("/auth-service/api/auth/login", through("100.64.0.1")));
    }

    @Test
    @DisplayName("Une autre écriture du même chemin ne contourne pas la limite")
    void shouldLimitEncodedPath() {
        assertEquals(200, login("/api/auth/login", through("100.64.0.2")));
        assertEquals(200, login("/api/auth/login", through("100.64.0.2")));
        assertEquals(429, login("/api/auth/%6Cogin", through("100.64.0.2")));
        assertEquals(400, login("/api/auth/login;a=b", through("100.64.0.2"))); // refusé avant les routes
    }

    @Test
    @DisplayName("Derrière Traefik : chaque client a sa propre limite")
    void shouldLimitEachClientSeparately() {
        for (int i = 0; i < 2; i++) {
            assertEquals(200, login("/api/auth/login", through("100.64.0.3")));
        }
        assertEquals(429, login("/api/auth/login", through("100.64.0.3")));
        assertEquals(200, login("/api/auth/login", through("100.64.0.4")));
    }

    @Test
    @DisplayName("Une fausse adresse ajoutée par le client dans X-Forwarded-For ne donne pas de nouveaux essais")
    void shouldIgnoreForgedAddress() {
        assertEquals(200, login("/api/auth/login", "198.51.100.1, " + through("100.64.0.5")));
        assertEquals(200, login("/api/auth/login", "198.51.100.2, " + through("100.64.0.5")));
        assertEquals(429, login("/api/auth/login", "198.51.100.3, " + through("100.64.0.5")));
    }
}
