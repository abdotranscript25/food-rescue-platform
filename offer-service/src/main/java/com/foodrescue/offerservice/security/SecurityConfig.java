package com.foodrescue.offerservice.security;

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
                        // 1. Consultation publique des offres
                        .requestMatchers(HttpMethod.GET, "/api/offers/**").permitAll()

                        // 2. Endpoints internes (appelés par reservation-service)
                        // ⬇️ MODIFIÉ : ne sont plus publics. Seul un jeton « système » (ROLE_SYSTEM) peut modifier le stock.
                        .requestMatchers(HttpMethod.PUT, "/api/offers/*/decrement").hasAuthority("ROLE_SYSTEM")
                        .requestMatchers(HttpMethod.PUT, "/api/offers/*/increment").hasAuthority("ROLE_SYSTEM")

                        // 3. Publication et annulation : MERCHANT ou ADMIN
                        .requestMatchers(HttpMethod.PUT, "/api/offers/*/publish").hasAnyAuthority("ROLE_MERCHANT", "ROLE_ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/offers/*/cancel").hasAnyAuthority("ROLE_MERCHANT", "ROLE_ADMIN")

                        // 4. CRUD (Création, Modification, Suppression) : MERCHANT ou ADMIN
                        .requestMatchers(HttpMethod.POST, "/api/offers/**").hasAnyAuthority("ROLE_MERCHANT", "ROLE_ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/offers/**").hasAnyAuthority("ROLE_MERCHANT", "ROLE_ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/offers/**").hasAnyAuthority("ROLE_MERCHANT", "ROLE_ADMIN")

                        // Avis : réservé aux rôles qui peuvent réserver (SCRUM-63)
                        .requestMatchers(HttpMethod.POST, "/api/reviews").hasAnyAuthority("ROLE_CONSUMER", "ROLE_MERCHANT", "ROLE_ADMIN")
                        // 5. Actuator (monitoring)
                        .requestMatchers("/actuator/**").permitAll()

                        // 6. Tout le reste nécessite un token
                        .anyRequest().authenticated()
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}