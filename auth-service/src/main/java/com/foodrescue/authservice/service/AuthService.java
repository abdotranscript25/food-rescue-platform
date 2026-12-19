package com.foodrescue.authservice.service;

import com.foodrescue.authservice.client.UserServiceClient;
import com.foodrescue.authservice.dto.*;
import com.foodrescue.authservice.entity.Role;
import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.entity.UserStatus;
import com.foodrescue.authservice.repository.UserRepository;
import com.foodrescue.authservice.util.InputRules; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value; // ⬅️ AJOUT
import org.springframework.http.HttpStatus; // ⬅️ AJOUT
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException; // ⬅️ AJOUT
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.time.LocalDateTime;
import java.util.OptionalLong;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final UserServiceClient userServiceClient;
    private final MfaService mfaService;
    private final LoginAttemptService loginAttemptService; // ⬅️ AJOUT : limite les tentatives de connexion / MFA

    // ⬇️ AJOUT : longueur minimale du mot de passe (6 = règle actuelle du frontend ; à passer à 8 avec le frontend)
    @Value("${app.password.min-length:6}")
    private int minPasswordLength;

    // ⬇️ AJOUT : types de véhicule autorisés pour un livreur
    private static final java.util.Set<String> VEHICLE_TYPES = java.util.Set.of("MOTO", "VELO", "VOITURE");

    // ⬇️ AJOUT : durée maximale d'une session, même si l'utilisateur reste actif
    @Value("${app.session.absolute-max-minutes:480}")
    private long absoluteMaxMinutes;

    // ⬇️ AJOUT : renouvelle le jeton (session glissante) sans jamais dépasser la durée maximale depuis la connexion initiale
    public AuthResponse refresh(String email, String currentToken) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session invalide."));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce compte n'est plus actif.");
        }
        Long authTime = currentToken == null ? null : jwtService.extractAuthTime(currentToken);
        if (authTime == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session invalide.");
        }
        if (System.currentTimeMillis() - authTime > absoluteMaxMinutes * 60_000L) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Votre session a expiré. Veuillez vous reconnecter.");
        }
        return AuthResponse.builder()
                .id(user.getId())
                .token(jwtService.generateToken(user, authTime))
                .email(user.getEmail())
                .role(user.getRole().name())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .build();
    }

    public AuthResponse register(RegisterRequest request) {
        // ⬇️ AJOUT : validations côté serveur (le navigateur seul ne suffit pas)
        // ⬇️ MODIFIÉ : chaque saisie est contrôlée (format, longueur, caractères autorisés) puis nettoyée
        request.setEmail(InputRules.email("Adresse e-mail", request.getEmail(), true));
        request.setFirstName(InputRules.name("Prénom", request.getFirstName(), true));
        request.setLastName(InputRules.name("Nom", request.getLastName(), true));
        request.setPhone(InputRules.phone("Téléphone", request.getPhone(), false));
        request.setAddress(InputRules.label("Adresse", request.getAddress(), 200, false));
        request.setCity(InputRules.label("Ville", request.getCity(), 100, false));
        request.setVehicleType(InputRules.oneOf("Type de véhicule", request.getVehicleType(), VEHICLE_TYPES, false));
        validatePassword(request.getPassword());

        // ⬇️ AJOUT : le rôle ADMIN ne peut jamais être choisi à l'inscription
        Role requestedRole = request.getRole() != null ? request.getRole() : Role.CONSUMER;
        if (requestedRole == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce rôle ne peut pas être choisi à l'inscription.");
        }
        // ----------------------------------

        if (userRepository.existsByEmail(request.getEmail())) {
            // ⬇️ MODIFIÉ : 409 avec message lisible par le frontend (au lieu d'une erreur 500 sans message)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un utilisateur avec cet email existe déjà.");
        }

        User user = User.builder()
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .phone(request.getPhone())
                .role(requestedRole) // ⬅️ MODIFIÉ : rôle vérifié ci-dessus
                .status(UserStatus.ACTIVE)
                .createdAt(LocalDateTime.now())
                .mfaEnabled(false)
                .build();

        User savedUser = userRepository.save(user);

        try {
            UserProfileRequest profileRequest = UserProfileRequest.builder()
                    .id(savedUser.getId())
                    .firstName(savedUser.getFirstName())
                    .lastName(savedUser.getLastName())
                    .email(savedUser.getEmail())
                    .phone(savedUser.getPhone())
                    .address(request.getAddress())
                    .city(request.getCity())
                    .role(savedUser.getRole().name()) // 💡 Ajout indispensable pour transmettre le rôle au user-service
                    .vehicleType(request.getVehicleType()) // ⬅️ AJOUT POUR LE LIVREUR
                    .build();

            userServiceClient.createProfile(profileRequest);
        } catch (Exception e) {
            System.err.println("Erreur lors de la création du profil dans user-service : " + e.getMessage());
            // ⬇️ AJOUT : pas de compte sans profil. On annule la création pour que l'utilisateur puisse réessayer
            // (sinon l'email serait « déjà utilisé » alors que le compte est inutilisable).
            userRepository.delete(savedUser);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Le service est momentanément indisponible. Veuillez réessayer dans quelques instants.");
        }

        String token = jwtService.generateToken(savedUser);

        return AuthResponse.builder()
                .id(savedUser.getId())
                .token(token)
                .email(savedUser.getEmail())
                .role(savedUser.getRole().name())
                .firstName(savedUser.getFirstName())
                .lastName(savedUser.getLastName())
                .mfaRequired(false)
                .build();
    }

    public AuthResponse login(LoginRequest request) {
        // ⬇️ AJOUT : après trop d'échecs, le compte est bloqué quelques minutes (429)
        loginAttemptService.assertNotBlocked(request.getEmail());

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword())
            );
        } catch (AuthenticationException e) {
            loginAttemptService.recordFailure(request.getEmail());
            throw e; // même comportement qu'avant pour l'appelant
        }
        loginAttemptService.reset(request.getEmail());

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        if (user.isMfaEnabled()) {
            String partialToken = jwtService.generatePartialToken(user.getEmail());
            return AuthResponse.builder()
                    .id(user.getId())
                    .partialToken(partialToken)
                    .email(user.getEmail())
                    .role(user.getRole().name())
                    .firstName(user.getFirstName())
                    .lastName(user.getLastName())
                    .mfaRequired(true)
                    .build();
        }

        String token = jwtService.generateToken(user);

        return AuthResponse.builder()
                .id(user.getId())
                .token(token)
                .email(user.getEmail())
                .role(user.getRole().name())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .mfaRequired(false)
                .build();
    }

    public MfaSetupResponse mfaSetup(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        if (user.isMfaEnabled()) {
            throw new RuntimeException("La MFA est déjà active sur ce compte.");
        }

        String secret = mfaService.generateNewSecret();
        user.setMfaSecret(secret);
        userRepository.save(user);

        String qrCodeImage = mfaService.generateQrCodeImage(secret, user.getEmail());
        String otpauthUri = mfaService.generateQrCodeUri(secret, user.getEmail());

        return MfaSetupResponse.builder()
                .qrCodeImage(qrCodeImage)
                .otpauthUri(otpauthUri)
                .secret(secret)
                .build();
    }

    public void mfaVerify(String email, MfaVerifyRequest request) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        if (user.getMfaSecret() == null || user.getMfaSecret().isBlank()) {
            throw new RuntimeException("Le MFA n'a pas été initialisé.");
        }

        OptionalLong codeWindow = mfaService.findCodeWindow(user.getMfaSecret(), request.getCode());
        if (codeWindow.isEmpty()) {
            throw new RuntimeException("Code MFA invalide.");
        }
        claimCode(user, codeWindow.getAsLong()); // le code d'activation ne pourra pas servir à se connecter

        user.setMfaEnabled(true);
        userRepository.save(user);
    }

    public AuthResponse mfaValidate(MfaValidateRequest request) {
        if (!jwtService.isPartialToken(request.getPartialToken())) {
            throw new RuntimeException("Token partiel invalide.");
        }

        if (jwtService.isTokenExpired(request.getPartialToken())) {
            throw new RuntimeException("Token partiel expiré.");
        }

        String email = jwtService.extractUsername(request.getPartialToken());

        // ⬇️ AJOUT : un code à 6 chiffres ne doit pas pouvoir être deviné par essais successifs
        String mfaKey = "mfa:" + email;
        loginAttemptService.assertNotBlocked(mfaKey);

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        if (!user.isMfaEnabled() || user.getMfaSecret() == null) {
            throw new RuntimeException("Le MFA n'est pas activé.");
        }

        OptionalLong codeWindow = mfaService.findCodeWindow(user.getMfaSecret(), request.getCode());
        if (codeWindow.isEmpty()) {
            loginAttemptService.recordFailure(mfaKey); // ⬅️ AJOUT
            throw new RuntimeException("Code MFA invalide.");
        }

        claimCode(user, codeWindow.getAsLong());

        loginAttemptService.reset(mfaKey); // ⬅️ AJOUT

        String token = jwtService.generateToken(user);

        return AuthResponse.builder()
                .id(user.getId())
                .token(token)
                .email(user.getEmail())
                .role(user.getRole().name())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .mfaRequired(false)
                .build();
    }

    // Chaque code MFA ne sert qu'une fois, même s'il reste valide jusqu'à 90 secondes (SCRUM-63)
    private void claimCode(User user, long codeWindow) {
        if (userRepository.claimOtpWindow(user.getId(), codeWindow) == 0) {
            throw new RuntimeException("Ce code MFA a déjà été utilisé.");
        }
    }

    public void updatePassword(String email, UpdatePasswordRequest request) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable."));

        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new RuntimeException("L'ancien mot de passe est incorrect.");
        }

        validatePassword(request.getNewPassword()); // ⬅️ AJOUT : même règle que pour l'inscription

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
    }

    // ⬇️ AJOUT : règle de mot de passe appliquée côté serveur
    private void validatePassword(String password) {
        if (password == null || password.length() < minPasswordLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le mot de passe doit contenir au moins " + minPasswordLength + " caractères.");
        }
        // ⬇️ AJOUT : BCrypt ignore tout ce qui dépasse 72 octets : on refuse plutôt que de tronquer silencieusement
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe ne doit pas dépasser 72 caractères.");
        }
    }
}