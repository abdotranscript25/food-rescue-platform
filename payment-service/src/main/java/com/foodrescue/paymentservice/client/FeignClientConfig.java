package com.foodrescue.paymentservice.client;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpServletRequest;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.List;

@Configuration
public class FeignClientConfig {

    // ⬇️ AJOUT : Récupération de la clé secrète
    @Value("${jwt.secret}")
    private String secretKey;

    @Bean
    public RequestInterceptor requestInterceptor() {
        return template -> {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            String authorizationHeader = null;

            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                authorizationHeader = request.getHeader("Authorization");
            }

            // ⬇️ AJOUT : Si pas de token utilisateur (Stripe Webhook), on génère un token Système
            if (authorizationHeader == null) {
                authorizationHeader = "Bearer " + generateInternalToken();
            }

            if (authorizationHeader != null) {
                template.header("Authorization", authorizationHeader);
            }
        };
    }

    // ⬇️ AJOUT : Méthode de génération du Token Système
    private String generateInternalToken() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);

        return Jwts.builder()
                .setSubject("system-payment-service")
                .claim("userId", "system")
                .claim("roles", List.of("ROLE_SYSTEM"))
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60000)) // Valide 1 minute
                .signWith(key)
                .compact();
    }
}