package com.foodrescue.deliveryservice.config;

import com.foodrescue.deliveryservice.security.JwtAuthenticationFilter;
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
                // ⬇️ AJOUT : // NOSONAR indique à SonarQube d'ignorer cette ligne (API Stateless sécurisée par JWT)
                .csrf(AbstractHttpConfigurer::disable) // NOSONAR
                .authorizeHttpRequests(auth -> auth
                        // ⬇️ AJOUT : Le client et le marchand peuvent voir le statut d'une livraison
                        .requestMatchers(HttpMethod.GET, "/api/deliveries/reservation/**").hasAnyAuthority("ROLE_CONSUMER", "ROLE_MERCHANT", "ROLE_ADMIN")

                        // Le livreur peut voir les courses disponibles
                        .requestMatchers(HttpMethod.GET, "/api/deliveries/available").hasAuthority("ROLE_DRIVER")

                        // Le livreur peut voir ses propres courses
                        .requestMatchers(HttpMethod.GET, "/api/deliveries/driver").hasAuthority("ROLE_DRIVER")

                        // Le livreur peut accepter une course
                        .requestMatchers(HttpMethod.POST, "/api/deliveries/*/accept").hasAuthority("ROLE_DRIVER")

                        // Le livreur peut mettre à jour le statut (PICKED_UP, DELIVERED)
                        .requestMatchers(HttpMethod.PUT, "/api/deliveries/*/status").hasAuthority("ROLE_DRIVER")

                        // ⬇️ AJOUT POUR PROMETHEUS (et Docker/Render) ⬇️
                        .requestMatchers("/actuator/**").permitAll()

                        // Tout le reste nécessite d'être authentifié
                        .anyRequest().authenticated()
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}