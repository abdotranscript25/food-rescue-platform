package com.foodrescue.userservice.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        // ⚠️ AJOUT : Autoriser /error pour ne pas masquer les erreurs 500 en 403
                        .requestMatchers("/error").permitAll()

                        // 1. Création de profil (appel Feign de auth-service)
                        // ⬇️ MODIFIÉ : n'est plus public. auth-service envoie un jeton système (ROLE_SYSTEM).
                        // (avant : permitAll → n'importe qui pouvait créer ou écraser le profil de n'importe quel utilisateur)
                        .requestMatchers(HttpMethod.POST, "/api/users/profiles", "/api/users/profiles/**").hasAuthority("ROLE_SYSTEM")

                        // 2. Lecture des profils
                        .requestMatchers(HttpMethod.GET, "/api/users/**", "/api/users/profiles/**").hasAnyAuthority(
                                "ROLE_SYSTEM", // ⬅️ AJOUT : Pour le payment-service
                                "ROLE_CONSUMER", "ROLE_MERCHANT", "ROLE_DRIVER", "ROLE_ADMIN",
                                "CONSUMER", "MERCHANT", "DRIVER", "ADMIN"
                        )

                        // 3. Modification
                        // ⬇️ MODIFIÉ : un rôle est exigé (avant : authenticated() → un token « partiel » sans rôle suffisait)
                        .requestMatchers(HttpMethod.PUT, "/api/users/**", "/api/users/profiles/**").hasAnyAuthority(
                                "ROLE_CONSUMER", "ROLE_MERCHANT", "ROLE_DRIVER", "ROLE_ADMIN"
                        )

                        // 4. Suppression
                        .requestMatchers(HttpMethod.DELETE, "/api/users/**", "/api/users/profiles/**").hasAnyAuthority("ROLE_ADMIN", "ADMIN")

                        // ⬇️ AJOUT POUR PROMETHEUS ⬇️
                        .requestMatchers("/actuator/**").permitAll()

                        // 6. Tout le reste
                        .anyRequest().authenticated()
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}