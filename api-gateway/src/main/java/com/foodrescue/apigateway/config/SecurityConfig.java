package com.foodrescue.apigateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, CorsConfigurationSource corsConfigurationSource) {
        return http
                // Pas de jeton CSRF de Spring : la provenance des requêtes est vérifiée par CsrfOriginFilter
                .csrf(ServerHttpSecurity.CsrfSpec::disable)

                // Désactiver l'authentification Basic/Form
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)

                // Autoriser TOUTES les requêtes (le gateway ne fait que router)
                .authorizeExchange(exchanges -> exchanges
                        .anyExchange().permitAll()
                )

                // Activer CORS au niveau de Spring Security
                .cors(cors -> cors.configurationSource(corsConfigurationSource))

                .build();
    }

    // ⬇️ MODIFIÉ : les origines autorisées viennent de la configuration (variable CORS_ALLOWED_ORIGINS en production),
    // au lieu d'être écrites en dur. Valeur par défaut : le frontend de développement.
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000}") List<String> allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}