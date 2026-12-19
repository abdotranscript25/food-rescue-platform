package com.foodrescue.apigateway.filter;

import io.netty.handler.ipfilter.IpFilterRuleType;
import io.netty.handler.ipfilter.IpSubnetFilterRule;
import io.netty.util.NetUtil;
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
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.stream.Stream;

// Limite de débit par adresse IP sur les routes sensibles d'authentification (connexion, inscription, code MFA).
// Complète le blocage par compte de l'auth-service : celui-ci protège UN compte, ce filtre protège contre une même machine qui
// essaie beaucoup de comptes ou crée des comptes en masse. Fenêtre fixe d'une minute, en mémoire (suffisant pour une instance).
@Component
public class AuthRateLimitFilter implements GlobalFilter, Ordered {

    // Comparés comme les routes de la Gateway : /api/auth/%6Cogin ne contourne pas la limite
    private static final List<PathPattern> LIMITED_PATHS =
            Stream.of("/api/auth/login", "/api/auth/register", "/api/auth/mfa/validate")
                    .map(PathPatternParser.defaultInstance::parse).toList();
    private static final long WINDOW_MS = 60_000L;
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private static final class Window {
        long start;
        int count;
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final int maxRequestsPerMinute;
    private final List<IpSubnetFilterRule> trustedProxies;
    private final LongSupplier clock;

    @Autowired
    public AuthRateLimitFilter(@Value("${app.rate-limit.auth-per-minute:30}") int maxRequestsPerMinute,
                               @Value("${app.rate-limit.trusted-proxies:}") List<String> trustedProxies) {
        this(maxRequestsPerMinute, trustedProxies, System::currentTimeMillis);
    }

    // Constructeur de test : horloge injectable
    AuthRateLimitFilter(int maxRequestsPerMinute, List<String> trustedProxies, LongSupplier clock) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.trustedProxies = trustedProxies.stream().map(String::trim).filter(cidr -> !cidr.isEmpty())
                .map(AuthRateLimitFilter::parseCidr).toList();
        this.clock = clock;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (request.getMethod() != HttpMethod.POST || !isLimited(request)) {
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

    private static boolean isLimited(ServerHttpRequest request) {
        return LIMITED_PATHS.stream().anyMatch(pattern -> pattern.matches(request.getPath().pathWithinApplication()));
    }

    // Derrière des proxys de confiance (WAF, Traefik), chacun ajoute à droite de X-Forwarded-For l'adresse qui l'a appelé.
    // On lit donc de droite à gauche : la première adresse qui n'est pas un de nos proxys est le client.
    // Ce qui est plus à gauche a pu être inventé par le client : on ne s'en sert jamais.
    private String clientKey(ServerHttpRequest request) {
        if (!trustedProxies.isEmpty()) {
            String[] hops = request.getHeaders().getValuesAsList("X-Forwarded-For").toArray(String[]::new);
            for (int i = hops.length - 1; i >= 0; i--) {
                InetAddress address = NetUtil.createInetAddressFromIpAddressString(hops[i].trim());
                if (address == null) {
                    break; // vide ou illisible
                }
                InetSocketAddress hop = new InetSocketAddress(address, 0);
                if (trustedProxies.stream().noneMatch(proxy -> proxy.matches(hop))) {
                    return address.getHostAddress();
                }
            }
        }
        InetSocketAddress remote = request.getRemoteAddress();
        return (remote != null && remote.getAddress() != null) ? remote.getAddress().getHostAddress() : "unknown";
    }

    private static IpSubnetFilterRule parseCidr(String cidr) {
        String[] parts = cidr.split("/");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Réseau de confiance invalide (attendu : adresse/préfixe) : " + cidr);
        }
        return new IpSubnetFilterRule(parts[0], Integer.parseInt(parts[1]), IpFilterRuleType.ACCEPT);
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
