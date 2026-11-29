package com.foodrescue.authservice.service;

import com.foodrescue.authservice.client.UserServiceClient;
import com.foodrescue.authservice.dto.*;
import com.foodrescue.authservice.entity.Role;
import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.entity.UserStatus;
import com.foodrescue.authservice.repository.UserRepository;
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

    public AuthResponse register(RegisterRequest request) {
        // ⬇️ AJOUT : validations côté serveur (le navigateur seul ne suffit pas)
        if (request.getEmail() == null || request.getEmail().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'adresse e-mail est obligatoire.");
        }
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

        if (!mfaService.verifyCode(user.getMfaSecret(), request.getCode())) {
            throw new RuntimeException("Code MFA invalide.");
        }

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

        if (!mfaService.verifyCode(user.getMfaSecret(), request.getCode())) {
            loginAttemptService.recordFailure(mfaKey); // ⬅️ AJOUT
            throw new RuntimeException("Code MFA invalide.");
        }

        long currentWindow = System.currentTimeMillis() / 30000;
        if (user.getLastUsedOtpWindow() != null && user.getLastUsedOtpWindow() == currentWindow) {
            throw new RuntimeException("Ce code MFA a déjà été utilisé.");
        }
        user.setLastUsedOtpWindow(currentWindow);
        userRepository.save(user);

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
    }
}