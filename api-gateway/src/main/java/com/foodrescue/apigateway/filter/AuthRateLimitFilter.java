package com.foodrescue.apigateway.filter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

// Limite de débit par adresse IP sur les routes sensibles d'authentification (connexion, inscription, code MFA).
// Complète le blocage par compte de l'auth-service : celui-ci protège UN compte, ce filtre protège contre une même machine qui
// essaie beaucoup de comptes ou crée des comptes en masse. Fenêtre fixe d'une minute, en mémoire (suffisant pour une instance).
@Component
public class AuthRateLimitFilter implements GlobalFilter, Ordered {

    private static final Set<String> LIMITED_PATHS = Set.of("/api/auth/login", "/api/auth/register", "/api/auth/mfa/validate");
    private static final long WINDOW_MS = 60_000L;
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private static final class Window {
        long start;
        int count;
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final int maxRequestsPerMinute;
    private final boolean trustForwardedFor;
    private final LongSupplier clock;

    @Autowired
    public AuthRateLimitFilter(@Value("${app.rate-limit.auth-per-minute:30}") int maxRequestsPerMinute,
                               @Value("${app.rate-limit.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this(maxRequestsPerMinute, trustForwardedFor, System::currentTimeMillis);
    }

    // Constructeur de test : horloge injectable
    AuthRateLimitFilter(int maxRequestsPerMinute, boolean trustForwardedFor, LongSupplier clock) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.trustForwardedFor = trustForwardedFor;
        this.clock = clock;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (request.getMethod() != HttpMethod.POST || !LIMITED_PATHS.contains(request.getPath().value())) {
            return chain.filter(exchange);
        }

        long now = clock.getAsLong();
        String key = clientKey(request);
        Window window = windows.computeIfAbsent(key, k -> new Window());
        long retryAfterSeconds = 0;
        boolean blocked;
        synchronized (window) {
            if (now - window.start >= WINDOW_MS) {
                window.start = now;
                window.count = 0;
            }
            window.count++;
            blocked = window.count > maxRequestsPerMinute;
            if (blocked) {
                retryAfterSeconds = Math.max(1, (WINDOW_MS - (now - window.start) + 999) / 1000);
            }
        }
        cleanUp(now);

        if (!blocked) {
            return chain.filter(exchange);
        }

        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set("Retry-After", String.valueOf(retryAfterSeconds));
        byte[] body = ("{\"status\":429,\"message\":\"Trop de requêtes. Réessayez dans " + retryAfterSeconds + " seconde(s).\"}")
                .getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(body);
        return response.writeWith(Mono.just(buffer));
    }

    private String clientKey(ServerHttpRequest request) {
        if (trustForwardedFor) {
            String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String first = forwarded.split(",")[0].trim();
                if (!first.isEmpty() && first.length() <= 45) {
                    return first;
                }
            }
        }
        InetSocketAddress remote = request.getRemoteAddress();
        return (remote != null && remote.getAddress() != null) ? remote.getAddress().getHostAddress() : "unknown";
    }

    // Évite que la table grossisse indéfiniment : on oublie les adresses inactives depuis plus d'une fenêtre
    private void cleanUp(long now) {
        if (windows.size() > MAX_TRACKED_CLIENTS) {
            windows.entrySet().removeIf(entry -> now - entry.getValue().start >= WINDOW_MS);
        }
    }

    @Override
    public int getOrder() {
        return -150; // après l'identifiant de requête, avant le reste
    }
}
