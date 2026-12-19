package com.foodrescue.deliveryservice.client;

import com.foodrescue.deliveryservice.security.JwtService; // ⬅️ AJOUT
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeignClientConfig {

    @Bean
    public RequestInterceptor requestInterceptor(JwtService jwtService) { // ⬅️ MODIFIÉ : JwtService injecté pour générer le jeton système
        // Les appels vers reservation-service sont des appels « de service » : toujours un jeton système (ROLE_SYSTEM),
        // jamais celui du livreur, qui n'a le droit ni de lire ni de clôturer une réservation.
        // DeliveryService vérifie avant chaque clôture que la course est assignée au livreur connecté (SCRUM-63).
        return template -> template.header("Authorization", "Bearer " + jwtService.generateSystemToken());
    }
}
