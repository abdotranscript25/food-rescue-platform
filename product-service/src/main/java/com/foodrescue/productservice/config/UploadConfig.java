package com.foodrescue.productservice.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

@Configuration
public class UploadConfig {

    // Limite technique du serveur : un peu au-dessus de la limite métier (app.upload.max-bytes) pour que le
    // contrôle applicatif réponde avec un message clair plutôt qu'une erreur brute du conteneur.
    @Bean
    public MultipartConfigElement multipartConfigElement(@Value("${app.upload.max-bytes:2097152}") long maxBytes) {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        // ⬇️ AJOUT // NOSONAR sur la ligne exacte qui pose problème à Sonar
        factory.setMaxFileSize(DataSize.ofBytes(maxBytes + 1024 * 1024)); // NOSONAR
        factory.setMaxRequestSize(DataSize.ofBytes(maxBytes + 1024 * 1024 + 64 * 1024)); // NOSONAR
        return factory.createMultipartConfig();
    }
}