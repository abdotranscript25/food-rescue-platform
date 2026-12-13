package com.foodrescue.productservice.config;

import com.foodrescue.productservice.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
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
                .csrf(csrf -> csrf.disable()) // NOSONAR - API REST Stateless
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 1. GET : public (Cela inclut la lecture des images)
                        .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()

                        // 2. POST / PUT / DELETE : MERCHANT ou ADMIN (avec ou sans le préfixe ROLE_)
                        .requestMatchers(HttpMethod.POST, "/api/products/**").hasAnyAuthority("ROLE_MERCHANT", "MERCHANT", "ROLE_ADMIN", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/products/**").hasAnyAuthority("ROLE_MERCHANT", "MERCHANT", "ROLE_ADMIN", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/products/**").hasAnyAuthority("ROLE_MERCHANT", "MERCHANT", "ROLE_ADMIN", "ADMIN")

                        // 3. Actuator (déjà présent et parfait pour Prometheus)
                        .requestMatchers("/actuator/**").permitAll()

                        // 4. Tout le reste nécessite un token
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}