package com.foodrescue.deliveryservice.client;

import com.foodrescue.deliveryservice.security.JwtService; // ⬅️ AJOUT
import feign.RequestInterceptor;
import feign.RequestTemplate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
public class FeignClientConfig {

    @Bean
    public RequestInterceptor requestInterceptor(JwtService jwtService) { // ⬅️ MODIFIÉ : JwtService injecté pour générer le jeton système
        return template -> {
            // ⬇️ AJOUT : la lecture d'une réservation est un appel « de service » : le jeton d'un livreur n'a pas le droit de la lire,
            // on utilise donc un jeton système (ROLE_SYSTEM).
            if ("GET".equalsIgnoreCase(template.method())) {
                template.header("Authorization", "Bearer " + jwtService.generateSystemToken());
                return;
            }
            // ----------------------------------

            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                String authorizationHeader = request.getHeader("Authorization");
                if (authorizationHeader != null) {
                    template.header("Authorization", authorizationHeader);
                }
            }
        };
    }
}