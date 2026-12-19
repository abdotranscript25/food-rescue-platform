package com.foodrescue.authservice.service;

import com.foodrescue.authservice.client.UserServiceClient;
import com.foodrescue.authservice.dto.AuthResponse;
import com.foodrescue.authservice.dto.LoginRequest;
import com.foodrescue.authservice.dto.MfaSetupResponse;
import com.foodrescue.authservice.dto.MfaValidateRequest;
import com.foodrescue.authservice.dto.MfaVerifyRequest;
import com.foodrescue.authservice.dto.RegisterRequest;
import com.foodrescue.authservice.dto.UpdatePasswordRequest; // ⬅️ IMPORT AJOUTÉ
import com.foodrescue.authservice.entity.Role;
import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.entity.UserStatus;
import com.foodrescue.authservice.repository.UserRepository;
import com.foodrescue.authservice.util.TestMfaHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class AuthServiceTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestMfaHelper testMfaHelper;

    @Autowired
    private JwtService jwtService; // ⬅️ AJOUTÉ pour générer le partial token dans les tests

    @Autowired
    private LoginAttemptService loginAttemptService; // ⬅️ AJOUTÉ : limitation des tentatives

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private UserServiceClient userServiceClient;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        Mockito.reset(userServiceClient);
    }

    private RegisterRequest registerRequest(String email, String password) {
        return RegisterRequest.builder()
                .firstName("Test").lastName("User")
                .email(email).password(password)
                .role(Role.CONSUMER).build();
    }

    // ==========================================
    // Test 1 : Inscription d'un nouvel utilisateur
    // ==========================================
    @Test
    @DisplayName("Register : doit créer un utilisateur CONSUMER avec un token")
    void register_shouldCreateUser() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Alice")
                .lastName("Dupont")
                .email("alice@test.com")
                .password("motDePasse123")
                .role(Role.CONSUMER)
                .phone("+33612345678")
                .address("1 rue de Paris")
                .city("Paris")
                .build();

        AuthResponse response = authService.register(request);

        assertNotNull(response.getToken());
        assertEquals("alice@test.com", response.getEmail());
        assertEquals("CONSUMER", response.getRole());
        assertEquals("Alice", response.getFirstName());
        assertEquals("Dupont", response.getLastName());
        assertFalse(response.isMfaRequired());

        User savedUser = userRepository.findByEmail("alice@test.com").orElse(null);
        assertNotNull(savedUser);
        assertEquals(UserStatus.ACTIVE, savedUser.getStatus());
        assertNotNull(savedUser.getCreatedAt());
        assertFalse(savedUser.isMfaEnabled());

        Mockito.verify(userServiceClient, Mockito.times(1))
                .createProfile(ArgumentMatchers.any());
    }

    // ==========================================
    // Test 2 : Inscription avec email existant
    // ==========================================
    @Test
    @DisplayName("Register : doit échouer si l'email existe déjà")
    void register_shouldFailIfEmailExists() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Alice").lastName("Dupont")
                .email("alice@test.com").password("pass123")
                .role(Role.CONSUMER).build();

        authService.register(request);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> authService.register(request));

        assertTrue(exception.getMessage().contains("existe déjà"));
    }

    @Test
    @DisplayName("Register : l'e-mail déjà utilisé donne un 409")
    void register_shouldReturn409IfEmailExists() {
        authService.register(registerRequest("dup@test.com", "pass123"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest("dup@test.com", "pass123")));

        assertEquals(409, ex.getStatusCode().value());
    }

    // ==========================================
    // 🆕 Inscription : validations côté serveur
    // ==========================================
    @Test
    @DisplayName("Register : le rôle ADMIN ne peut pas être choisi à l'inscription (403)")
    void register_shouldRejectAdminRole() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Eve").lastName("Pirate")
                .email("eve@test.com").password("pass123")
                .role(Role.ADMIN).build();

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.register(request));

        assertEquals(403, ex.getStatusCode().value());
        assertTrue(userRepository.findByEmail("eve@test.com").isEmpty());
    }

    @Test
    @DisplayName("Register : e-mail absent ou vide → 400")
    void register_shouldRejectBlankEmail() {
        ResponseStatusException missing = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest(null, "pass123")));
        ResponseStatusException blank = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest("   ", "pass123")));

        assertEquals(400, missing.getStatusCode().value());
        assertEquals(400, blank.getStatusCode().value());
    }

    @Test
    @DisplayName("Register : mot de passe trop court ou absent → 400")
    void register_shouldRejectWeakPassword() {
        ResponseStatusException tooShort = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest("short@test.com", "12345")));
        ResponseStatusException missing = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest("none@test.com", null)));

        assertEquals(400, tooShort.getStatusCode().value());
        assertTrue(tooShort.getReason().contains("au moins 6 caractères"));
        assertEquals(400, missing.getStatusCode().value());
        assertTrue(userRepository.findByEmail("short@test.com").isEmpty());
    }

    @Test
    @DisplayName("Register : sans rôle précisé, le compte est CONSUMER")
    void register_shouldDefaultToConsumer() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Def").lastName("Ault")
                .email("default@test.com").password("pass123").build();

        AuthResponse response = authService.register(request);

        assertEquals("CONSUMER", response.getRole());
    }

    @Test
    @DisplayName("Register : si le profil ne peut pas être créé, le compte est annulé (503) et l'e-mail reste réutilisable")
    void register_shouldRollbackWhenProfileCreationFails() {
        Mockito.when(userServiceClient.createProfile(ArgumentMatchers.any()))
                .thenThrow(new RuntimeException("Read timed out"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest("retry@test.com", "pass123")));

        assertEquals(503, ex.getStatusCode().value());
        assertTrue(userRepository.findByEmail("retry@test.com").isEmpty());

        // Le service revient : le même e-mail peut s'inscrire
        Mockito.reset(userServiceClient);
        assertNotNull(authService.register(registerRequest("retry@test.com", "pass123")).getToken());
    }

    // ==========================================
    // Test 3 : Connexion sans MFA
    // ==========================================
    @Test
    @DisplayName("Login : doit retourner un token complet pour un user sans MFA")
    void login_shouldReturnTokenWithoutMfa() {
        RegisterRequest registerRequest = RegisterRequest.builder()
                .firstName("Bob").lastName("Martin")
                .email("bob@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(registerRequest);

        LoginRequest loginRequest = LoginRequest.builder()
                .email("bob@test.com").password("pass123").build();

        AuthResponse response = authService.login(loginRequest);

        assertNotNull(response.getToken());
        assertNotNull(response.getId());
        assertFalse(response.isMfaRequired());
        assertNull(response.getPartialToken());
    }

    // ==========================================
    // Test 4 : Connexion avec mauvais mot de passe
    // ==========================================
    @Test
    @DisplayName("Login : doit échouer si le mot de passe est incorrect")
    void login_shouldFailWithWrongPassword() {
        RegisterRequest registerRequest = RegisterRequest.builder()
                .firstName("Bob").lastName("Martin")
                .email("bob@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(registerRequest);

        LoginRequest loginRequest = LoginRequest.builder()
                .email("bob@test.com").password("MAUVAIS").build();

        assertThrows(Exception.class, () -> authService.login(loginRequest));
        loginAttemptService.reset("bob@test.com");
    }

    // ==========================================
    // 🆕 Connexion : limitation des tentatives (anti force brute)
    // ==========================================
    @Test
    @DisplayName("Login : après 5 échecs, le compte est bloqué (429) même avec le bon mot de passe")
    void login_shouldLockAccountAfterRepeatedFailures() {
        authService.register(registerRequest("lock@test.com", "pass123"));
        LoginRequest wrong = LoginRequest.builder().email("lock@test.com").password("MAUVAIS").build();
        LoginRequest correct = LoginRequest.builder().email("lock@test.com").password("pass123").build();

        for (int i = 0; i < 5; i++) {
            assertThrows(Exception.class, () -> authService.login(wrong));
        }

        ResponseStatusException locked = assertThrows(ResponseStatusException.class, () -> authService.login(correct));
        assertEquals(429, locked.getStatusCode().value());

        // Une fois le blocage levé, la connexion fonctionne à nouveau
        loginAttemptService.reset("lock@test.com");
        assertNotNull(authService.login(correct).getToken());
    }

    @Test
    @DisplayName("Login : une connexion réussie remet le compteur d'échecs à zéro")
    void login_shouldResetFailuresAfterSuccess() {
        authService.register(registerRequest("reset@test.com", "pass123"));
        LoginRequest wrong = LoginRequest.builder().email("reset@test.com").password("MAUVAIS").build();
        LoginRequest correct = LoginRequest.builder().email("reset@test.com").password("pass123").build();

        for (int i = 0; i < 4; i++) {
            assertThrows(Exception.class, () -> authService.login(wrong));
        }
        assertNotNull(authService.login(correct).getToken()); // 4 échecs seulement : pas bloqué, et compteur remis à zéro

        for (int i = 0; i < 4; i++) {
            assertThrows(Exception.class, () -> authService.login(wrong));
        }
        assertNotNull(authService.login(correct).getToken());
        loginAttemptService.reset("reset@test.com");
    }

    // ==========================================
    // Test 5 : Setup MFA (génération de secret)
    // ==========================================
    @Test
    @DisplayName("MFA Setup : doit générer un secret et un QR code")
    void mfaSetup_shouldGenerateSecret() {
        RegisterRequest registerRequest = RegisterRequest.builder()
                .firstName("Charlie").lastName("Durand")
                .email("charlie@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(registerRequest);

        MfaSetupResponse response = authService.mfaSetup("charlie@test.com");

        assertNotNull(response.getSecret());
        assertNotNull(response.getQrCodeImage());
        assertNotNull(response.getOtpauthUri());
        assertTrue(response.getOtpauthUri().startsWith("otpauth://totp/"));
        assertTrue(response.getOtpauthUri().contains("charlie"));

        User user = userRepository.findByEmail("charlie@test.com").orElse(null);
        assertNotNull(user);
        assertEquals(response.getSecret(), user.getMfaSecret());
        assertFalse(user.isMfaEnabled());
    }

    // ==========================================
    // Test 6 : Mot de passe haché avec BCrypt
    // ==========================================
    @Test
    @DisplayName("Register : le mot de passe doit être haché avec BCrypt")
    void register_shouldHashPassword() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Hash").lastName("Test")
                .email("hash@test.com").password("motDePasseClair123")
                .role(Role.CONSUMER).build();

        authService.register(request);

        User user = userRepository.findByEmail("hash@test.com").orElseThrow();
        assertNotEquals("motDePasseClair123", user.getPassword());
        assertTrue(user.getPassword().startsWith("$2a$") || user.getPassword().startsWith("$2b$"),
                "Le mot de passe doit être haché avec BCrypt");
    }

    // ==========================================
    // Test 7 : Flux MFA complet (setup → verify → login → validate)
    // ==========================================
    @Test
    @DisplayName("MFA Flow : setup → verify → login → validate")
    void mfaFullFlow_shouldWork() {
        // 1. Créer un utilisateur
        RegisterRequest registerRequest = RegisterRequest.builder()
                .firstName("Dora").lastName("Explorer")
                .email("dora@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(registerRequest);

        // 2. Setup MFA
        MfaSetupResponse setup = authService.mfaSetup("dora@test.com");
        String secret = setup.getSecret();
        assertNotNull(secret);

        // 3. Verify (code généré côté test, PAS en prod)
        long window = testMfaHelper.currentWindow();
        String codeForVerify = testMfaHelper.codeForWindow(secret, window - 1);
        authService.mfaVerify("dora@test.com", new MfaVerifyRequest(codeForVerify));

        User user = userRepository.findByEmail("dora@test.com").orElseThrow();
        assertTrue(user.isMfaEnabled(), "Le MFA doit être activé");

        // 4. Login → partialToken
        LoginRequest loginRequest = LoginRequest.builder()
                .email("dora@test.com").password("pass123").build();
        AuthResponse loginResponse = authService.login(loginRequest);

        assertTrue(loginResponse.isMfaRequired(), "MFA requis");
        assertNull(loginResponse.getToken(), "Pas de token final à cette étape");
        assertNotNull(loginResponse.getPartialToken(), "PartialToken présent");

        // 5. Validate → token final
        String codeForValidate = testMfaHelper.codeForWindow(secret, window);
        AuthResponse finalResponse = authService.mfaValidate(
                new MfaValidateRequest(loginResponse.getPartialToken(), codeForValidate));

        assertNotNull(finalResponse.getToken(), "Token final présent");
        assertNotNull(finalResponse.getId());
        assertFalse(finalResponse.isMfaRequired(), "MFA validé");
        assertEquals("dora@test.com", finalResponse.getEmail());
    }

    @Test
    @DisplayName("MFA Setup : refusé si la MFA est déjà active")
    void mfaSetup_shouldFailIfAlreadyEnabled() {
        authService.register(registerRequest("already@test.com", "pass123"));
        String secret = authService.mfaSetup("already@test.com").getSecret();
        authService.mfaVerify("already@test.com", new MfaVerifyRequest(testMfaHelper.codeForWindow(secret, testMfaHelper.currentWindow())));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.mfaSetup("already@test.com"));

        assertTrue(ex.getMessage().contains("déjà active"));
    }

    // Compte avec MFA activée par le code de la fenêtre précédente ; renvoie le secret
    private String enrollMfa(String email, long window) {
        authService.register(registerRequest(email, "pass123"));
        String secret = authService.mfaSetup(email).getSecret();
        authService.mfaVerify(email, new MfaVerifyRequest(testMfaHelper.codeForWindow(secret, window - 1)));
        return secret;
    }

    private String partialTokenFor(String email) {
        return authService.login(LoginRequest.builder().email(email).password("pass123").build()).getPartialToken();
    }

    private void assertCodeAlreadyUsed(String partial, String code) {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> authService.mfaValidate(new MfaValidateRequest(partial, code)));
        assertTrue(ex.getMessage().contains("déjà été utilisé"), ex.getMessage());
    }

    @Test
    @DisplayName("MFA Validate : un même code ne peut pas être rejoué dans la même fenêtre de 30 s")
    void mfaValidate_shouldRejectReplayedCode() {
        long window = testMfaHelper.currentWindow();
        String secret = enrollMfa("replay@test.com", window);
        String partial = partialTokenFor("replay@test.com");
        String code = testMfaHelper.codeForWindow(secret, window);

        assertNotNull(authService.mfaValidate(new MfaValidateRequest(partial, code)).getToken());

        assertCodeAlreadyUsed(partial, code);
    }

    @Test
    @DisplayName("MFA Validate : un code utilisé reste refusé dans la fenêtre suivante, où il est encore valide")
    void mfaValidate_shouldRejectReplayInNextWindow() {
        long window = testMfaHelper.currentWindow();
        String secret = enrollMfa("replay2@test.com", window);
        // Situation 30 secondes après une connexion réussie avec le code de la fenêtre précédente
        jdbcTemplate.update("update users set last_used_otp_window = ? where email = ?", window - 1, "replay2@test.com");

        assertCodeAlreadyUsed(partialTokenFor("replay2@test.com"), testMfaHelper.codeForWindow(secret, window - 1));
    }

    @Test
    @DisplayName("MFA : le code d'activation ne sert pas à se connecter, ni un code plus ancien ; le suivant est accepté")
    void mfaValidate_shouldRejectEnrollmentCode() {
        long window = testMfaHelper.currentWindow();
        authService.register(registerRequest("enroll@test.com", "pass123"));
        String secret = authService.mfaSetup("enroll@test.com").getSecret();
        String enrollmentCode = testMfaHelper.codeForWindow(secret, window);
        authService.mfaVerify("enroll@test.com", new MfaVerifyRequest(enrollmentCode));
        String partial = partialTokenFor("enroll@test.com");

        assertCodeAlreadyUsed(partial, enrollmentCode);
        assertCodeAlreadyUsed(partial, testMfaHelper.codeForWindow(secret, window - 1));
        assertNotNull(authService.mfaValidate(
                new MfaValidateRequest(partial, testMfaHelper.codeForWindow(secret, window + 1))).getToken());
    }

    @Test
    @DisplayName("MFA Validate : le même code envoyé plusieurs fois en même temps n'ouvre qu'une session")
    void mfaValidate_shouldAcceptOnlyOneOfSimultaneousRequests() throws Exception {
        long window = testMfaHelper.currentWindow();
        String secret = enrollMfa("race@test.com", window);
        MfaValidateRequest request = new MfaValidateRequest(partialTokenFor("race@test.com"),
                testMfaHelper.codeForWindow(secret, window));
        int calls = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(calls);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < calls; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        return authService.mfaValidate(request).getToken() != null;
                    } catch (RuntimeException e) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int accepted = 0;
            for (Future<Boolean> result : results) {
                accepted += result.get(10, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertEquals(1, accepted);
        } finally {
            pool.shutdownNow();
        }
    }

    // ==========================================
    // 🆕 MFA : limitation des tentatives sur le code à 6 chiffres
    // ==========================================
    @Test
    @DisplayName("MFA Validate : après 5 codes erronés, la validation est bloquée (429) même avec le bon code")
    void mfaValidate_shouldLockAfterRepeatedWrongCodes() {
        long window = testMfaHelper.currentWindow();
        String secret = enrollMfa("mfalock@test.com", window);
        String partial = partialTokenFor("mfalock@test.com");

        for (int i = 0; i < 5; i++) {
            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> authService.mfaValidate(new MfaValidateRequest(partial, "00000" + 0)));
            assertTrue(ex.getMessage().contains("Code MFA invalide"));
        }

        String goodCode = testMfaHelper.codeForWindow(secret, window);
        ResponseStatusException locked = assertThrows(ResponseStatusException.class,
                () -> authService.mfaValidate(new MfaValidateRequest(partial, goodCode)));
        assertEquals(429, locked.getStatusCode().value());

        loginAttemptService.reset("mfa:mfalock@test.com");
        assertNotNull(authService.mfaValidate(new MfaValidateRequest(partial, goodCode)).getToken());
    }

    // ==========================================
    // Test 8 : MFA Verify avec code invalide
    // ==========================================
    @Test
    @DisplayName("MFA Verify : doit échouer avec un code invalide")
    void mfaVerify_shouldFailWithInvalidCode() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Invalid").lastName("Code")
                .email("invalid@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(request);
        authService.mfaSetup("invalid@test.com");

        MfaVerifyRequest verifyRequest = new MfaVerifyRequest("000000");

        assertThrows(RuntimeException.class,
                () -> authService.mfaVerify("invalid@test.com", verifyRequest));
    }

    @Test
    @DisplayName("MFA Verify : doit échouer si le setup n'a pas été fait")
    void mfaVerify_shouldFailWithoutSetup() {
        authService.register(registerRequest("nosetup@test.com", "pass123"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> authService.mfaVerify("nosetup@test.com", new MfaVerifyRequest("123456")));

        assertTrue(ex.getMessage().contains("n'a pas été initialisé"));
    }

    // ==========================================
    // Test 9 : MFA Validate avec token invalide
    // ==========================================
    @Test
    @DisplayName("MFA Validate : doit échouer avec un partialToken invalide")
    void mfaValidate_shouldFailWithInvalidToken() {
        MfaValidateRequest request = new MfaValidateRequest("token_bidon_invalide", "123456");

        assertThrows(RuntimeException.class, () -> authService.mfaValidate(request));
    }

    @Test
    @DisplayName("MFA Validate : un token complet (non partiel) est refusé")
    void mfaValidate_shouldRejectFullToken() {
        authService.register(registerRequest("fulltoken@test.com", "pass123"));
        String fullToken = authService.login(LoginRequest.builder().email("fulltoken@test.com").password("pass123").build()).getToken();

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> authService.mfaValidate(new MfaValidateRequest(fullToken, "123456")));

        assertTrue(ex.getMessage().contains("Token partiel invalide"));
    }

    // ==========================================
    // Test 10 : User SUSPENDED ne peut pas se connecter
    // ==========================================
    @Test
    @DisplayName("Login : un utilisateur SUSPENDED doit être bloqué")
    void login_shouldFailForSuspendedUser() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Sus").lastName("Pended")
                .email("sus@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(request);

        // Le suspendre
        User user = userRepository.findByEmail("sus@test.com").orElseThrow();
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        // Tentative de login
        LoginRequest loginRequest = LoginRequest.builder()
                .email("sus@test.com").password("pass123").build();

        assertThrows(Exception.class, () -> authService.login(loginRequest));
        loginAttemptService.reset("sus@test.com");
    }

    // ==========================================
    // 🆕 Test 11 : Update Password (Succès)
    // ==========================================
    @Test
    @DisplayName("Update Password : doit mettre à jour le mot de passe")
    void updatePassword_shouldUpdatePassword() {
        // Création d'un utilisateur
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Pass").lastName("Test")
                .email("pass@test.com").password("oldPass123")
                .role(Role.CONSUMER).build();
        authService.register(request);

        // Mise à jour
        UpdatePasswordRequest updateReq = new UpdatePasswordRequest();
        updateReq.setOldPassword("oldPass123");
        updateReq.setNewPassword("newPass456");

        authService.updatePassword("pass@test.com", updateReq);

        // Vérification
        User user = userRepository.findByEmail("pass@test.com").orElseThrow();
        // On vérifie que le mot de passe a été modifié
        assertNotEquals("oldPass123", user.getPassword());
        assertNotNull(authService.login(LoginRequest.builder().email("pass@test.com").password("newPass456").build()).getToken());
    }

    // ==========================================
    // 🆕 Test 12 : Update Password (Échec)
    // ==========================================
    @Test
    @DisplayName("Update Password : doit échouer avec un mauvais ancien mot de passe")
    void updatePassword_shouldFailWithWrongOldPassword() {
        RegisterRequest request = RegisterRequest.builder()
                .firstName("Pass").lastName("Test")
                .email("pass2@test.com").password("oldPass123")
                .role(Role.CONSUMER).build();
        authService.register(request);

        UpdatePasswordRequest updateReq = new UpdatePasswordRequest();
        updateReq.setOldPassword("WRONG_PASS");
        updateReq.setNewPassword("newPass456");

        assertThrows(RuntimeException.class,
                () -> authService.updatePassword("pass2@test.com", updateReq));
    }

    @Test
    @DisplayName("Update Password : le nouveau mot de passe doit respecter la règle de longueur (400)")
    void updatePassword_shouldRejectWeakNewPassword() {
        authService.register(registerRequest("pass3@test.com", "oldPass123"));

        UpdatePasswordRequest updateReq = new UpdatePasswordRequest();
        updateReq.setOldPassword("oldPass123");
        updateReq.setNewPassword("abc");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> authService.updatePassword("pass3@test.com", updateReq));

        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Update Password : utilisateur introuvable")
    void updatePassword_shouldFailForUnknownUser() {
        UpdatePasswordRequest updateReq = new UpdatePasswordRequest();
        updateReq.setOldPassword("x");
        updateReq.setNewPassword("newPass456");

        assertThrows(RuntimeException.class, () -> authService.updatePassword("inconnu@test.com", updateReq));
    }

    // ==========================================
    // 🆕 Test 13 : MFA Validate (MFA non activé)
    // ==========================================
    @Test
    @DisplayName("MFA Validate : doit échouer si le MFA n'est pas activé sur le compte")
    void mfaValidate_shouldFailIfMfaNotEnabled() {
        // Création d'un utilisateur SANS MFA
        RegisterRequest request = RegisterRequest.builder()
                .firstName("NoMfa").lastName("User")
                .email("nomfa@test.com").password("pass123")
                .role(Role.CONSUMER).build();
        authService.register(request);

        // On génère un vrai partial token pour cet utilisateur
        String partialToken = jwtService.generatePartialToken("nomfa@test.com");

        MfaValidateRequest validateReq = new MfaValidateRequest(partialToken, "123456");

        // On s'attend à une exception car user.isMfaEnabled() == false
        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> authService.mfaValidate(validateReq));

        assertTrue(exception.getMessage().contains("Le MFA n'est pas activé"));
    }

    // ==========================================
    // 🆕 Inscription : contrôle des saisies (injections, formats)
    // ==========================================
    @Test
    @DisplayName("Register : prénom, nom, téléphone, ville ou véhicule invalides → 400")
    void register_shouldRejectInvalidFields() {
        RegisterRequest badFirstName = registerRequest("f1@test.com", "pass123");
        badFirstName.setFirstName("<script>alert(1)</script>");
        RegisterRequest badLastName = registerRequest("f2@test.com", "pass123");
        badLastName.setLastName("Robert'); DROP TABLE users;--");
        RegisterRequest badPhone = registerRequest("f3@test.com", "pass123");
        badPhone.setPhone("06-abc");
        RegisterRequest badCity = registerRequest("f4@test.com", "pass123");
        badCity.setCity("{{7*7}}");
        RegisterRequest badVehicle = registerRequest("f5@test.com", "pass123");
        badVehicle.setVehicleType("FUSEE");
        RegisterRequest badEmail = registerRequest("pas-un-email", "pass123");

        for (RegisterRequest request : new RegisterRequest[]{badFirstName, badLastName, badPhone, badCity, badVehicle, badEmail}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.register(request));
            assertEquals(400, ex.getStatusCode().value());
        }
        assertEquals(0, userRepository.count());
    }

    @Test
    @DisplayName("Register : les saisies valides sont nettoyées (espaces) et acceptées, y compris un véhicule en minuscules")
    void register_shouldNormalizeValidFields() {
        RegisterRequest request = registerRequest("  clean@test.com ", "pass123");
        request.setFirstName("  Amine ");
        request.setPhone("+212 6 12 34 56 78");
        request.setCity("Marrakech");
        request.setAddress("12 rue d'Agadir, N°3");
        request.setVehicleType("moto");

        AuthResponse response = authService.register(request);

        assertEquals("clean@test.com", response.getEmail());
        assertEquals("Amine", response.getFirstName());
        assertTrue(userRepository.findByEmail("clean@test.com").isPresent());
    }

    @Test
    @DisplayName("Register : un mot de passe de plus de 72 caractères est refusé (limite de BCrypt)")
    void register_shouldRejectTooLongPassword() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> authService.register(registerRequest("long@test.com", "a".repeat(73))));

        assertEquals(400, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("72"));
    }

    // ==========================================
    // 🆕 Session glissante : refresh
    // ==========================================
    @Test
    @DisplayName("Refresh : renouvelle le jeton en conservant l'instant de la connexion initiale")
    void refresh_shouldIssueNewTokenKeepingAuthTime() {
        authService.register(registerRequest("refresh@test.com", "pass123"));
        String token = authService.login(LoginRequest.builder().email("refresh@test.com").password("pass123").build()).getToken();

        AuthResponse refreshed = authService.refresh("refresh@test.com", token);

        assertNotNull(refreshed.getToken());
        assertEquals("refresh@test.com", refreshed.getEmail());
        assertEquals(jwtService.extractAuthTime(token), jwtService.extractAuthTime(refreshed.getToken()));
        loginAttemptService.reset("refresh@test.com");
    }

    @Test
    @DisplayName("Refresh : refusé (401) si la session dépasse la durée maximale, même avec un jeton valide")
    void refresh_shouldRejectSessionOlderThanAbsoluteMax() {
        authService.register(registerRequest("old@test.com", "pass123"));
        User user = userRepository.findByEmail("old@test.com").orElseThrow();
        String oldToken = jwtService.generateToken(user, System.currentTimeMillis() - 9 * 3_600_000L); // connexion il y a 9 h (> 8 h)

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.refresh("old@test.com", oldToken));

        assertEquals(401, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("expiré"));
    }

    @Test
    @DisplayName("Refresh : un compte suspendu ne peut plus prolonger sa session (403)")
    void refresh_shouldRejectSuspendedUser() {
        authService.register(registerRequest("susp@test.com", "pass123"));
        User user = userRepository.findByEmail("susp@test.com").orElseThrow();
        String token = jwtService.generateToken(user);
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.refresh("susp@test.com", token));

        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Refresh : utilisateur inconnu ou jeton absent → 401")
    void refresh_shouldRejectUnknownUserOrMissingToken() {
        assertEquals(401, assertThrows(ResponseStatusException.class,
                () -> authService.refresh("inconnu@test.com", "x")).getStatusCode().value());

        authService.register(registerRequest("notoken@test.com", "pass123"));
        assertEquals(401, assertThrows(ResponseStatusException.class,
                () -> authService.refresh("notoken@test.com", null)).getStatusCode().value());
        assertEquals(401, assertThrows(ResponseStatusException.class,
                () -> authService.refresh("notoken@test.com", "jeton.invalide")).getStatusCode().value());
    }
}