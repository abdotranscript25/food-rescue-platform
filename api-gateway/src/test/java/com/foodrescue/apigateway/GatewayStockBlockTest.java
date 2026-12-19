package com.foodrescue.apigateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Les routes internes de stock sont refusées par la Gateway elle-même, sans transmettre la requête (SCRUM-63)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "eureka.client.enabled=false")
class GatewayStockBlockTest {

    @Autowired
    private WebTestClient client;

    @Autowired
    private RouteLocator routes;

    @ParameterizedTest
    @ValueSource(strings = {"decrement", "increment"})
    @DisplayName("Route interne de stock : 403")
    void shouldRefuseStockRoutes(String action) {
        client.put().uri("/api/offers/1/" + action + "?quantity=1").exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("La route bloquée n'a aucune destination : la Gateway ne peut pas s'appeler elle-même en boucle")
    void shouldNotForwardAnywhere() {
        Route route = routes.getRoutes().filter(r -> "offer-service-stock-block".equals(r.getId())).blockFirst();
        assertEquals("no", route.getUri().getScheme());
    }
}
