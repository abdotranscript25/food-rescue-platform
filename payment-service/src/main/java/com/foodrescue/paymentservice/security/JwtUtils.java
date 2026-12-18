package com.foodrescue.paymentservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders; // ⬅️ AJOUTER CET IMPORT
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import javax.crypto.SecretKey;
import java.util.List;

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

    // ⬇️ CORRIGÉ : Utiliser BASE64 comme les autres services
    private SecretKey getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    // Identifiant (UUID) de l'utilisateur, comme dans les autres services
    public String extractUserId(String token) {
        return extractAllClaims(token).get("userId", String.class);
    }

    public List<SimpleGrantedAuthority> extractAuthorities(String token) {
        if (extractAllClaims(token).get("roles") instanceof List<?> roles) {
            return roles.stream().map(Object::toString).map(SimpleGrantedAuthority::new).toList();
        }
        return List.of();
    }

    public boolean validateToken(String token) {
        try {
            // Jeton « partiel » (mot de passe validé, code MFA pas encore saisi) : refusé (SCRUM-63)
            return !Boolean.TRUE.equals(extractAllClaims(token).get("mfa_pending", Boolean.class));
        } catch (Exception e) {
            return false;
        }
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}