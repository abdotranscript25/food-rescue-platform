package com.foodrescue.authservice.client;

import com.foodrescue.authservice.service.JwtService;
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// ⬇️ AJOUT : l'inscription n'a pas d'utilisateur connecté. Les appels vers user-service (création du profil)
// utilisent donc un jeton système (ROLE_SYSTEM), ce qui permet de fermer la création de profils au public.
@Configuration
public class FeignClientConfig {

    @Bean
    public RequestInterceptor requestInterceptor(JwtService jwtService) {
        return template -> template.header("Authorization", "Bearer " + jwtService.generateSystemToken());
    }
}