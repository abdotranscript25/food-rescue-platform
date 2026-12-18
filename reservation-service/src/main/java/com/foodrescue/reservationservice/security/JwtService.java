package com.foodrescue.reservationservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class JwtService {

    @Value("${jwt.secret}")
    private String secretKey;

    // En production (app.security.strict-secrets=true), le service refuse de démarrer
    // si JWT_SECRET est absent, trop court ou égal à la valeur par défaut du dépôt.
    // Sans ce contrôle, n'importe qui pourrait signer de faux jetons avec cette clé publique.
    @Value("${app.security.strict-secrets:false}")
    private boolean strictSecrets;

    static final String DEFAULT_SECRET = "MaCleSecreteParDefautPourLeDeveloppementLocalQuiDoitFaireAuMoins256BitsDeLongueur";

    @PostConstruct
    void validateSecret() {
        if (strictSecrets && (secretKey == null || DEFAULT_SECRET.equals(secretKey) || secretKey.length() < 43)) {
            throw new IllegalStateException("JWT_SECRET absent, trop court ou égal à la valeur par défaut du dépôt : "
                    + "définissez un secret aléatoire d'au moins 256 bits (ex : openssl rand -base64 48).");
        }
    }

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractUserId(String token) {
        Claims claims = extractAllClaims(token);
        return claims.get("userId", String.class);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    public List<SimpleGrantedAuthority> extractAuthorities(String token) {
        Claims claims = extractAllClaims(token);
        Object rolesObj = claims.get("roles");
        if (rolesObj instanceof List<?> rolesList) {
            return rolesList.stream()
                    .map(Object::toString)
                    .map(SimpleGrantedAuthority::new)
                    .collect(Collectors.toList());
        }
        return List.of();
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    // ⬇️ AJOUT : jeton interne (ROLE_SYSTEM, valable 1 minute) pour les appels de service à service sans utilisateur
    // (mêmes règles que le jeton système du payment-service : même clé secrète, même format de claims)
    public String generateSystemToken() {
        return Jwts.builder()
                .subject("system-reservation-service")
                .claim("userId", "system")
                .claim("roles", List.of("ROLE_SYSTEM"))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(getSignInKey())
                .compact();
    }
    // ----------------------------------

    private Claims extractAllClaims(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getSignInKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        // Jeton « partiel » (mot de passe validé, code MFA pas encore saisi) : refusé partout, il ne sert qu'à
        // /api/auth/mfa/validate (SCRUM-63).
        if (Boolean.TRUE.equals(claims.get("mfa_pending", Boolean.class))) {
            throw new JwtException("Jeton partiel : vérification MFA non terminée.");
        }
        return claims;
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}