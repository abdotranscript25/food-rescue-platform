package com.foodrescue.authservice.service;

import com.foodrescue.authservice.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct; // ⬅️ AJOUT
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.List; // ⬅️ AJOUT
import java.util.Map;
import java.util.function.Function;

@Service
public class JwtService {

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.expiration}")
    private long jwtExpiration;

    @Value("${jwt.partial-expiration}")
    private long partialJwtExpiration;

    // ⬇️ AJOUT : en production (app.security.strict-secrets=true), refuse de démarrer avec le secret par défaut du dépôt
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

    // ⬇️ AJOUT : durée de vie du jeton en secondes (sert aussi de durée du cookie)
    public long getExpirationSeconds() {
        return jwtExpiration / 1000;
    }

    // Surcharge pour accepter l'entité User et embarquer l'UUID
    public String generateToken(User user) {
        return generateToken(user, System.currentTimeMillis());
    }

    // ⬇️ AJOUT : « auth_time » = instant de la connexion initiale, conservé à chaque renouvellement (durée maximale de session)
    public String generateToken(User user, long authTimeMillis) {
        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("auth_time", authTimeMillis);
        extraClaims.put("userId", user.getId()); // Injection de l'UUID dans le JWT
        // Nom affiché (avis clients) : le service qui le lit n'a plus à croire le nom envoyé par le navigateur (SCRUM-63)
        extraClaims.put("name", ((user.getFirstName() == null ? "" : user.getFirstName()) + " "
                + (user.getLastName() == null ? "" : user.getLastName())).trim());
        extraClaims.put("roles", user.getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .collect(java.util.stream.Collectors.toList()));
        return generateToken(extraClaims, user);
    }

    public String generateToken(Map<String, Object> extraClaims, UserDetails userDetails) {
        return Jwts.builder()
                .claims(extraClaims)
                .subject(userDetails.getUsername())
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + jwtExpiration))
                .signWith(getSignInKey())
                .compact();
    }

    public String generatePartialToken(String email) {
        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("mfa_pending", true);
        return Jwts.builder()
                .claims(extraClaims)
                .subject(email)
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + partialJwtExpiration))
                .signWith(getSignInKey())
                .compact();
    }

    // ⬇️ AJOUT : jeton interne (ROLE_SYSTEM, valable 1 minute) pour les appels de service à service (ex : création du profil dans user-service)
    public String generateSystemToken() {
        return Jwts.builder()
                .subject("system-auth-service")
                .claim("userId", "system")
                .claim("roles", List.of("ROLE_SYSTEM"))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(getSignInKey())
                .compact();
    }
    // ----------------------------------

    // ⬇️ AJOUT : instant de la connexion initiale (à défaut, date d'émission du jeton : anciens jetons sans auth_time)
    public Long extractAuthTime(String token) {
        try {
            Number authTime = extractClaim(token, claims -> claims.get("auth_time", Number.class));
            if (authTime != null) {
                return authTime.longValue();
            }
            Date issuedAt = extractClaim(token, Claims::getIssuedAt);
            return issuedAt != null ? issuedAt.getTime() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isPartialToken(String token) {
        try {
            Boolean mfaPending = extractClaim(token, claims -> claims.get("mfa_pending", Boolean.class));
            return Boolean.TRUE.equals(mfaPending);
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        final String username = extractUsername(token);
        return username.equals(userDetails.getUsername()) && !isTokenExpired(token);
    }

    public boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSignInKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}