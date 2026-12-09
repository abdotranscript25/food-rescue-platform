package com.foodrescue.productservice.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.unit.DataSize;

@Configuration
public class UploadConfig {

    // Limite technique du serveur : un peu au-dessus de la limite métier (app.upload.max-bytes) pour que le
    // contrôle applicatif réponde avec un message clair plutôt qu'une erreur brute du conteneur.
    @Bean
    public MultipartConfigElement multipartConfigElement(@Value("${app.upload.max-bytes:2097152}") long maxBytes) {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofBytes(maxBytes + 1024 * 1024)); // NOSONAR
        factory.setMaxRequestSize(DataSize.ofBytes(maxBytes + 1024 * 1024 + 64 * 1024)); // NOSONAR
        return factory.createMultipartConfig();
    }

    // Les images sont affichées par le navigateur dans des balises <img> (parfois sans cookie, selon les domaines) :
    // leur LECTURE est publique, uniquement pour ce chemin et la méthode GET. L'envoi (POST) reste protégé par la chaîne principale.
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityFilterChain publicImagesFilterChain(HttpSecurity http) throws Exception {
        // ⬇️ MODIFIÉ : Plus de AntPathRequestMatcher. On utilise securityMatcher avec le path,
        // et on gère la méthode GET à l'intérieur de authorizeHttpRequests.
        http.securityMatcher("/api/products/images/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/products/images/**").permitAll()
                        .anyRequest().denyAll() // Tout ce qui n'est pas GET sur ce chemin est refusé
                )
                .csrf(AbstractHttpConfigurer::disable) // NOSONAR - API REST Stateless
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        return http.build();
    }
}