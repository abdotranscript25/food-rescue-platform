package com.foodrescue.apigateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    private String runAndGetForwardedId(MockServerWebExchange exchange) {
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            forwarded.set(ex);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        String forwardedId = forwarded.get().getRequest().getHeaders().getFirst(RequestIdFilter.HEADER);
        assertEquals(forwardedId, exchange.getResponse().getHeaders().getFirst(RequestIdFilter.HEADER));
        return forwardedId;
    }

    @Test
    @DisplayName("Sans identifiant fourni, un UUID est généré, transmis au service et renvoyé au client")
    void shouldGenerateIdWhenMissing() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/offers").build());

        String id = runAndGetForwardedId(exchange);

        assertNotNull(id);
        assertTrue(id.matches("^[0-9a-f-]{36}$"));
    }

    @Test
    @DisplayName("Un identifiant « sûr » fourni par le client est conservé")
    void shouldKeepSafeIncomingId() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/offers").header(RequestIdFilter.HEADER, "abc-12345-DEF").build());

        assertEquals("abc-12345-DEF", runAndGetForwardedId(exchange));
    }

    @Test
    @DisplayName("Un identifiant dangereux ou mal formé (retours à la ligne, caractères spéciaux, trop court/long) est remplacé")
    void shouldReplaceUnsafeIncomingId() {
        for (String unsafe : new String[]{"court", "abc def 12345", "id\r\nInjected: oui", "<script>alert(1)</script>", "a".repeat(65)}) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/offers").header(RequestIdFilter.HEADER, unsafe).build());

            String id = runAndGetForwardedId(exchange);

            assertNotEquals(unsafe, id);
            assertTrue(id.matches("^[0-9a-f-]{36}$"));
        }
    }

    @Test
    @DisplayName("Le filtre s'exécute avant les autres (ordre le plus bas)")
    void shouldRunFirst() {
        assertEquals(-200, filter.getOrder());
    }
}