package com.foodrescue.apigateway.filter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

// Protection CSRF (SCRUM-63) : le navigateur joint le cookie de session tout seul, même si la requête vient d'un autre site.
// Une requête qui modifie des données avec ce cookie doit donc prouver qu'elle vient de l'application. CORS refuse déjà un
// en-tête Origin inconnu ; ce filtre refuse aussi les requêtes sans Origin dont la provenance est inconnue ou étrangère.
// Sans cookie (webhook Stripe, jeton Bearer), il n'y a pas de risque CSRF : la requête passe.
@Component
public class CsrfOriginFilter implements GlobalFilter, Ordered {

    private static final Set<HttpMethod> SAFE_METHODS =
            Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS, HttpMethod.TRACE);

    private final List<String> allowedOrigins;

    public CsrfOriginFilter(@Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins.stream().map(String::trim).toList();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (SAFE_METHODS.contains(request.getMethod()) || !request.getCookies().containsKey("jwt")
                || comesFromApplication(request.getHeaders())) {
            return chain.filter(exchange);
        }

        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body = "{\"status\":403,\"message\":\"Requête refusée : elle ne vient pas de l'application.\"}"
                .getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
    }

    // Du plus fiable au moins fiable : Origin, puis Sec-Fetch-Site, puis Referer. Une page web ne peut pas les falsifier.
    private boolean comesFromApplication(HttpHeaders headers) {
        String origin = headers.getOrigin();
        if (origin != null) {
            return allowedOrigins.contains(origin);
        }
        String fetchSite = headers.getFirst("Sec-Fetch-Site");
        if (fetchSite != null) {
            return "same-origin".equals(fetchSite);
        }
        String referer = headers.getFirst(HttpHeaders.REFERER);
        return referer != null && allowedOrigins.contains(originOf(referer));
    }

    private static String originOf(String url) {
        try {
            URI uri = URI.create(url);
            return uri.getScheme() + "://" + uri.getRawAuthority();
        } catch (IllegalArgumentException e) {
            return ""; // adresse illisible : jamais autorisée
        }
    }

    @Override
    public int getOrder() {
        return -180; // après l'identifiant de requête, avant la limite de connexion et l'ajout du jeton
    }
}
