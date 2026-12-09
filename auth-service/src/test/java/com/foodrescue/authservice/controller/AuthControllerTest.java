package com.foodrescue.authservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.authservice.dto.*;
import com.foodrescue.authservice.entity.Role;
import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.entity.UserStatus;
import com.foodrescue.authservice.repository.UserRepository;
import com.foodrescue.authservice.service.AuthService;
import com.foodrescue.authservice.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private UserRepository userRepository;

    private User mockUser;

    @BeforeEach
    void setUp() {
        mockUser = User.builder()
                .id(UUID.randomUUID().toString())
                .firstName("Alice")
                .lastName("Test")
                .email("alice@test.com")
                .password("hashed_password")
                .role(Role.CONSUMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    // ==========================================
    // TESTS EXISTANTS (CONSERVÉS)
    // ==========================================

    @Test
    @DisplayName("POST /api/auth/register : doit appeler le service et retourner 200")
    void register_shouldReturnAuthResponse() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setEmail("alice@test.com");
        request.setFirstName("Alice");

        AuthResponse response = AuthResponse.builder()
                .email("alice@test.com")
                .token("jwt.token.here")
                .build();

        when(authService.register(any())).thenReturn(response);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@test.com"));
    }

    @Test
    @DisplayName("POST /api/auth/login : doit retourner un cookie JWT si pas de MFA")
    void login_shouldReturnCookie() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setEmail("alice@test.com");

        AuthResponse response = AuthResponse.builder()
                .email("alice@test.com")
                .token("jwt.token.here")
                .mfaRequired(false)
                .build();

        when(authService.login(any())).thenReturn(response);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("jwt"))
                .andExpect(jsonPath("$.email").value("alice@test.com"));
    }

    @Test
    @DisplayName("GET /api/auth/me : doit retourner le DTO (sans mot de passe)")
    @WithMockUser(username = "alice@test.com")
    void getCurrentUser_shouldReturnDtoWithoutPassword() throws Exception {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(mockUser));

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.id").value(mockUser.getId()))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.mfaSecret").doesNotExist());
    }

    @Test
    @DisplayName("PUT /api/auth/update-profile : doit mettre à jour le prénom")
    @WithMockUser(username = "alice@test.com")
    void updateProfile_shouldUpdateUser() throws Exception {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(mockUser));

        String requestJson = "{\"firstName\":\"Nouveau\",\"lastName\":\"Nom\"}";

        mockMvc.perform(put("/api/auth/update-profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andExpect(content().string("Profil mis à jour dans la base Auth avec succès."));
    }

    @Test
    @DisplayName("PUT /api/auth/update-password : doit mettre à jour le mot de passe")
    @WithMockUser(username = "alice@test.com")
    void updatePassword_shouldWork() throws Exception {
        String requestJson = "{\"oldPassword\":\"old\",\"newPassword\":\"new\"}";

        // On mocke l'appel au service (qui ne renvoie rien, donc void)
        Mockito.doNothing().when(authService).updatePassword(anyString(), any(UpdatePasswordRequest.class));

        mockMvc.perform(put("/api/auth/update-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andExpect(content().string("Mot de passe mis à jour avec succès."));
    }

    @Test
    @DisplayName("POST /api/auth/mfa/setup : doit retourner le QR code")
    @WithMockUser(username = "alice@test.com")
    void mfaSetup_shouldReturnQrCode() throws Exception {
        MfaSetupResponse mockResponse = MfaSetupResponse.builder()
                .secret("SECRET123")
                .qrCodeImage("data:image/png;base64,...")
                .build();

        when(authService.mfaSetup("alice@test.com")).thenReturn(mockResponse);

        mockMvc.perform(post("/api/auth/mfa/setup"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").value("SECRET123"));
    }

    @Test
    @DisplayName("POST /api/auth/mfa/verify : doit valider le code MFA")
    @WithMockUser(username = "alice@test.com")
    void mfaVerify_shouldWork() throws Exception {
        MfaVerifyRequest request = new MfaVerifyRequest("123456");

        Mockito.doNothing().when(authService).mfaVerify(anyString(), any(MfaVerifyRequest.class));

        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/auth/mfa/validate : doit retourner un cookie JWT")
    void mfaValidate_shouldReturnCookie() throws Exception {
        MfaValidateRequest request = new MfaValidateRequest("partial_token", "123456");

        AuthResponse response = AuthResponse.builder()
                .email("alice@test.com")
                .token("full_jwt_token")
                .build();

        when(authService.mfaValidate(any())).thenReturn(response);

        mockMvc.perform(post("/api/auth/mfa/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("jwt"))
                .andExpect(jsonPath("$.token").value("full_jwt_token"));
    }

    // ==========================================
    // 🆕 COOKIE DE SESSION : attributs de sécurité, inscription, déconnexion
    // ==========================================

    @Test
    @DisplayName("Le cookie de session est HttpOnly, SameSite=Lax, valable 24 h (et non « secure » en développement)")
    void login_cookieShouldHaveSecureAttributes() throws Exception {
        AuthResponse response = AuthResponse.builder().email("alice@test.com").token("jwt.token.here").mfaRequired(false).build();
        when(authService.login(any())).thenReturn(response);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@test.com\",\"password\":\"secret1\"}"))
                .andExpect(status().isOk())
                .andExpect(cookie().httpOnly("jwt", true))
                .andExpect(cookie().secure("jwt", false))
                .andExpect(cookie().sameSite("jwt", "Lax"))
                .andExpect(cookie().path("jwt", "/"))
                .andExpect(cookie().maxAge("jwt", 86400));
    }

    @Test
    @DisplayName("POST /api/auth/login : si la MFA est requise, aucun cookie n'est posé (jeton partiel seulement)")
    void login_shouldNotSetCookieWhenMfaRequired() throws Exception {
        AuthResponse response = AuthResponse.builder().email("alice@test.com").mfaRequired(true).partialToken("partial").build();
        when(authService.login(any())).thenReturn(response);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@test.com\",\"password\":\"secret1\"}"))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist("jwt"))
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.partialToken").value("partial"));
    }

    @Test
    @DisplayName("POST /api/auth/register : l'inscription connecte l'utilisateur (cookie de session)")
    void register_shouldSetSessionCookie() throws Exception {
        AuthResponse response = AuthResponse.builder().email("alice@test.com").token("jwt.token.here").build();
        when(authService.register(any())).thenReturn(response);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@test.com\",\"password\":\"secret1\"}"))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("jwt"))
                .andExpect(cookie().httpOnly("jwt", true));
    }

    @Test
    @DisplayName("POST /api/auth/logout : le cookie est expiré (publique)")
    void logout_shouldExpireCookie() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("jwt", 0))
                .andExpect(cookie().value("jwt", ""));
    }

    // ==========================================
    // 🆕 MESSAGES D'ERREUR LISIBLES PAR LE FRONTEND (GlobalExceptionHandler)
    // ==========================================

    @Test
    @DisplayName("POST /api/auth/register : e-mail déjà utilisé → 409 avec message")
    void register_shouldReturn409WithMessage() throws Exception {
        when(authService.register(any()))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Un utilisateur avec cet email existe déjà."));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@test.com\",\"password\":\"secret1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Un utilisateur avec cet email existe déjà."))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("POST /api/auth/login : trop de tentatives → 429 avec message")
    void login_shouldReturn429WithMessage() throws Exception {
        when(authService.login(any()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Trop de tentatives échouées. Réessayez dans 15 minute(s)."));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@test.com\",\"password\":\"mauvais\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Trop de tentatives échouées. Réessayez dans 15 minute(s)."));
    }

    @Test
    @DisplayName("Une ResponseStatusException sans message renvoie un message par défaut")
    void handler_shouldProvideDefaultMessage() throws Exception {
        when(authService.login(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Erreur."));
    }

    // ==========================================
    // 🆕 SÉCURITÉ : routes protégées et JWT (filtre d'authentification)
    // ==========================================

    @Test
    @DisplayName("GET /api/auth/me sans authentification : refusé")
    void getCurrentUser_shouldFailWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("GET /api/auth/me : un JWT complet valide authentifie l'utilisateur")
    void getCurrentUser_shouldAcceptValidJwt() throws Exception {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(mockUser));
        String token = jwtService.generateToken(mockUser);

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@test.com"));
    }

    @Test
    @DisplayName("GET /api/auth/me : un jeton PARTIEL (MFA en attente) ne donne aucun accès")
    void getCurrentUser_shouldRejectPartialToken() throws Exception {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(mockUser));
        String partial = jwtService.generatePartialToken("alice@test.com");

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + partial))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("GET /api/auth/me : un JWT falsifié est refusé")
    void getCurrentUser_shouldRejectInvalidJwt() throws Exception {
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer ceci.nest.pas.un.jwt"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("Les routes MFA protégées (setup, verify) exigent d'être connecté")
    void mfaRoutes_shouldRequireAuthentication() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/setup")).andExpect(status().is4xxClientError());
        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().is4xxClientError());
    }

    // ==========================================
    // 🆕 SESSION GLISSANTE : /api/auth/refresh
    // ==========================================

    @Test
    @DisplayName("POST /api/auth/refresh : renouvelle le cookie de session (204)")
    @WithMockUser(username = "alice@test.com")
    void refresh_shouldRenewCookie() throws Exception {
        when(authService.refresh(anyString(), any())).thenReturn(AuthResponse.builder().email("alice@test.com").token("nouveau.jwt").build());

        mockMvc.perform(post("/api/auth/refresh")
                        .header("Authorization", "Bearer ancien.jwt"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().value("jwt", "nouveau.jwt"))
                .andExpect(cookie().httpOnly("jwt", true))
                .andExpect(cookie().maxAge("jwt", 86400));
    }

    @Test
    @DisplayName("POST /api/auth/refresh : sans en-tête Authorization, le service reçoit un jeton nul")
    @WithMockUser(username = "alice@test.com")
    void refresh_shouldPassNullTokenWithoutHeader() throws Exception {
        when(authService.refresh(anyString(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session invalide."));

        mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Session invalide."));
    }

    @Test
    @DisplayName("POST /api/auth/refresh : session trop ancienne → 401 avec message")
    @WithMockUser(username = "alice@test.com")
    void refresh_shouldReturn401WhenSessionTooOld() throws Exception {
        when(authService.refresh(anyString(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Votre session a expiré. Veuillez vous reconnecter."));

        mockMvc.perform(post("/api/auth/refresh")
                        .header("Authorization", "Bearer ancien.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Votre session a expiré. Veuillez vous reconnecter."));
    }

    @Test
    @DisplayName("POST /api/auth/refresh : refusé sans authentification")
    void refresh_shouldRequireAuthentication() throws Exception {
        mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().is4xxClientError());
    }

    // ==========================================
    // 🆕 SAISIES INVALIDES → 400 avec message
    // ==========================================

    @Test
    @DisplayName("POST /api/auth/register : JSON mal formé → 400 avec message")
    void register_shouldReturn400OnMalformedJson() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ceci n'est pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Requête invalide : le format des données envoyées est incorrect."));
    }

    @Test
    @DisplayName("PUT /api/auth/update-profile : un prénom contenant du HTML est refusé (400)")
    @WithMockUser(username = "alice@test.com")
    void updateProfile_shouldRejectInjection() throws Exception {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(mockUser));

        mockMvc.perform(put("/api/auth/update-profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"<script>alert(1)</script>\",\"lastName\":\"Nom\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Prénom")));
    }
}