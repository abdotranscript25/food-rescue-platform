package com.foodrescue.reservationservice.config;

import com.foodrescue.reservationservice.security.JwtService; // ⬅️ AJOUT
import feign.RequestInterceptor;
import feign.RequestTemplate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
public class FeignConfig {

    @Bean
    public RequestInterceptor requestInterceptor(JwtService jwtService) { // ⬅️ MODIFIÉ : JwtService injecté pour générer le jeton système
        return new RequestInterceptor() {
            @Override
            public void apply(RequestTemplate template) {
                // ⬇️ AJOUT : les mises à jour de stock vers offer-service sont des appels « de service » :
                // elles utilisent toujours un jeton système (ROLE_SYSTEM), jamais le jeton de l'utilisateur.
                // ⬇️ AJOUT : les lectures de profils vers user-service sont aussi des appels « de service » :
                // user-service ne renvoie plus que des vues publiques aux utilisateurs ordinaires, alors qu'ici on a besoin du profil complet.
                String path = template.path();
                if (path != null && (path.endsWith("/decrement") || path.endsWith("/increment") || path.startsWith("/api/users/"))) {
                    template.header("Authorization", "Bearer " + jwtService.generateSystemToken());
                    return;
                }
                // ----------------------------------

                ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
                if (attributes != null) {
                    HttpServletRequest request = attributes.getRequest();
                    String authHeader = request.getHeader("Authorization");
                    if (authHeader != null) {
                        template.header("Authorization", authHeader);
                    }
                }
            }
        };
    }
}