package com.foodrescue.apigateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.regex.Pattern;

// Identifiant de corrélation : chaque requête reçoit un X-Request-Id (transmis aux services et renvoyé au client).
// Il permet de suivre une même requête dans les journaux de tous les microservices. Une valeur fournie par le client
// n'est conservée que si elle est « sûre » (lettres, chiffres, tirets) : sinon on en génère une (pas d'injection dans les journaux).
@Component
public class RequestIdFilter implements GlobalFilter, Ordered {

    public static final String HEADER = "X-Request-Id";
    private static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String incoming = request.getHeaders().getFirst(HEADER);
        String requestId = (incoming != null && SAFE.matcher(incoming).matches()) ? incoming : UUID.randomUUID().toString();

        ServerHttpRequest mutated = request.mutate().header(HEADER, requestId).build();
        exchange.getResponse().getHeaders().set(HEADER, requestId);
        return chain.filter(exchange.mutate().request(mutated).build());
    }

    @Override
    public int getOrder() {
        return -200; // avant tous les autres filtres
    }
}
