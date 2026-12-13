package com.foodrescue.authservice.controller;

import com.foodrescue.authservice.dto.*;
import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.repository.UserRepository;
import com.foodrescue.authservice.service.AuthService;
import com.foodrescue.authservice.service.JwtService; // ⬅️ AJOUT
import com.foodrescue.authservice.util.InputRules; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value; // ⬅️ AJOUT
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepository;
    private final JwtService jwtService; // ⬅️ AJOUT : durée de vie du jeton = durée du cookie

    // ⬇️ AJOUT : attributs du cookie JWT configurables (défauts = développement local, comportement inchangé).
    // En production (HTTPS) : app.cookie.secure=true ; si le frontend et l'API sont sur des domaines différents : app.cookie.same-site=None
    @Value("${app.cookie.secure:false}")
    private boolean cookieSecure;

    @Value("${app.cookie.same-site:Lax}")
    private String cookieSameSite;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@RequestBody RegisterRequest request) {
        AuthResponse authResponse = authService.register(request);

        // ⬇️ AJOUT : l'utilisateur est connecté dès son inscription (le frontend l'envoie directement sur le tableau de bord)
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildJwtCookie(authResponse.getToken(), jwtService.getExpirationSeconds()).toString())
                .body(authResponse);
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        AuthResponse authResponse = authService.login(request);

        if (authResponse.isMfaRequired()) {
            return ResponseEntity.ok(authResponse);
        }

        ResponseCookie jwtCookie = buildJwtCookie(authResponse.getToken(), jwtService.getExpirationSeconds()); // ⬅️ MODIFIÉ : attributs configurables

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, jwtCookie.toString())
                .body(authResponse);
    }

    // ⬇️ AJOUT : déconnexion réelle — le cookie HttpOnly ne peut pas être supprimé par le frontend, c'est le serveur qui l'expire
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, buildJwtCookie("", 0).toString())
                .build();
    }

    // ==========================================
    // CORRECTION SÉCURITÉ : Renvoie un DTO au lieu de l'Entité
    // ==========================================
    @GetMapping("/me")
    public ResponseEntity<UserDto> getCurrentUser(Authentication authentication) {
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        return ResponseEntity.ok(mapToDto(user));
    }

    @PostMapping("/mfa/setup")
    public ResponseEntity<MfaSetupResponse> mfaSetup(Authentication authentication) {
        String email = authentication.getName();
        return ResponseEntity.ok(authService.mfaSetup(email));
    }

    @PostMapping("/mfa/verify")
    public ResponseEntity<Void> mfaVerify(
            Authentication authentication,
            @RequestBody MfaVerifyRequest request
    ) {
        String email = authentication.getName();
        authService.mfaVerify(email, request);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/mfa/validate")
    public ResponseEntity<?> mfaValidate(@RequestBody MfaValidateRequest request) {
        AuthResponse authResponse = authService.mfaValidate(request);

        ResponseCookie jwtCookie = buildJwtCookie(authResponse.getToken(), jwtService.getExpirationSeconds()); // ⬅️ MODIFIÉ : mêmes attributs que le login

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, jwtCookie.toString())
                .body(authResponse);
    }

    // ⬇️ AJOUT : renouvelle la session tant que l'utilisateur est actif (le frontend l'appelle périodiquement s'il y a eu de l'activité).
    // Sans appel (utilisateur inactif), le jeton expire tout seul : c'est le délai d'inactivité de la session.
    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(
            Authentication authentication,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        String token = (authHeader != null && authHeader.startsWith("Bearer ")) ? authHeader.substring(7) : null;
        AuthResponse refreshed = authService.refresh(authentication.getName(), token);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, buildJwtCookie(refreshed.getToken(), jwtService.getExpirationSeconds()).toString())
                .build();
    }

    @PutMapping("/update-password")
    public ResponseEntity<?> updatePassword(
            Authentication authentication,
            @RequestBody UpdatePasswordRequest request
    ) {
        String email = authentication.getName();
        authService.updatePassword(email, request);
        return ResponseEntity.ok().body("Mot de passe mis à jour avec succès.");
    }

    @PutMapping("/update-profile")
    public ResponseEntity<?> updateProfile(
            Authentication authentication,
            @RequestBody UpdateProfileRequest request
    ) {
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        // ⬇️ MODIFIÉ : saisies contrôlées (lettres, espaces, apostrophes, tirets) avant enregistrement
        String firstName = InputRules.name("Prénom", request.getFirstName(), false);
        String lastName = InputRules.name("Nom", request.getLastName(), false);
        if (firstName != null) user.setFirstName(firstName);
        if (lastName != null) user.setLastName(lastName);

        userRepository.save(user);
        return ResponseEntity.ok().body("Profil mis à jour dans la base Auth avec succès.");
    }

    // ==========================================
    // MÉTHODE UTILITAIRE : Mapping Entity -> DTO
    // ==========================================
    private UserDto mapToDto(User user) {
        return UserDto.builder()
                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .role(user.getRole())
                .status(user.getStatus())
                .createdAt(user.getCreatedAt())
                .mfaEnabled(user.isMfaEnabled())
                .build();
    }

    // ⬇️ AJOUT : construction unique du cookie JWT (login, inscription, MFA, déconnexion)
    private ResponseCookie buildJwtCookie(String token, long maxAgeSeconds) {
        return ResponseCookie.from("jwt", token)
                .httpOnly(true)
                .secure(cookieSecure)
                .path("/")
                .maxAge(maxAgeSeconds)
                .sameSite(cookieSameSite)
                .build();
    }
}