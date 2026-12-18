package com.foodrescue.productservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class JwtUtils {

    @Value("${jwt.secret}")
    private String jwtSecret;

    // En production (app.security.strict-secrets=true), le service refuse de démarrer
    // si JWT_SECRET est absent, trop court ou égal à la valeur par défaut du dépôt.
    // Sans ce contrôle, n'importe qui pourrait signer de faux jetons avec cette clé publique.
    @Value("${app.security.strict-secrets:false}")
    private boolean strictSecrets;

    static final String DEFAULT_SECRET = "MaCleSecreteParDefautPourLeDeveloppementLocalQuiDoitFaireAuMoins256BitsDeLongueur";

    @PostConstruct
    void validateSecret() {
        if (strictSecrets && (jwtSecret == null || DEFAULT_SECRET.equals(jwtSecret) || jwtSecret.length() < 43)) {
            throw new IllegalStateException("JWT_SECRET absent, trop court ou égal à la valeur par défaut du dépôt : "
                    + "définissez un secret aléatoire d'au moins 256 bits (ex : openssl rand -base64 48).");
        }
    }

    private Key getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public boolean validateJwtToken(String authToken) {
        try {
            Claims claims = Jwts.parserBuilder().setSigningKey(getSigningKey()).build().parseClaimsJws(authToken).getBody();
            // Jeton « partiel » (mot de passe validé, code MFA pas encore saisi) : refusé (SCRUM-63)
            return !Boolean.TRUE.equals(claims.get("mfa_pending", Boolean.class));
        } catch (Exception e) {
            return false;
        }
    }

    public String getUsernameFromJwtToken(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
        return claims.getSubject();
    }

    // ⬇️ AJOUT : identifiant (UUID) de l'utilisateur stocké dans le claim "userId" (comme dans les autres services)
    public String getUserIdFromJwtToken(String token) {
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(getSigningKey())
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
            return claims.get("userId", String.class);
        } catch (Exception e) {
            return null;
        }
    }

    // ⬇️ NOUVELLE MÉTHODE : Extraire les rôles depuis le claim "roles"
    public List<String> getRolesFromJwtToken(String token) {
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(getSigningKey())
                    .build()
                    .parseClaimsJws(token)
                    .getBody();

            List<?> roles = claims.get("roles", List.class);
            if (roles == null) {
                return Collections.emptyList();
            }

            return roles.stream()
                    .map(Object::toString)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}