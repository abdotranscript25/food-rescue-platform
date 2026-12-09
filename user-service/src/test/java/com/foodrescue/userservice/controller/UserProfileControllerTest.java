package com.foodrescue.userservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.userservice.dto.UserProfileDto;
import com.foodrescue.userservice.entity.UserProfile;
import com.foodrescue.userservice.repository.UserProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @Autowired
    private ObjectMapper objectMapper;

    // Les profils LIVREUR sont synchronisés vers delivery-service via RabbitMQ : on le simule
    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        userProfileRepository.deleteAll();
        Mockito.reset(rabbitTemplate);
    }

    private UserProfile save(String id, String firstName, String email, String role) {
        return userProfileRepository.save(UserProfile.builder()
                .id(id).firstName(firstName).lastName("Test")
                .email(email).role(role)
                .phone("0600000000").address("12 rue Secrète").city("Marrakech")
                .latitude(31.63).longitude(-8.0)
                .build());
    }

    // ==========================================
    // CRÉATION (réservée au service d'authentification : ROLE_SYSTEM)
    // ==========================================

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("POST /api/users/profiles : doit créer un profil (appel du service d'authentification)")
    void createProfile_shouldReturnSavedProfile() throws Exception {
        UserProfile profile = UserProfile.builder()
                .id("1")
                .firstName("Alice").lastName("Dupont")
                .email("alice@test.com").phone("+33612345678")
                .address("Paris").city("Paris")
                .role("CONSUMER")
                .build();

        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profile)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("1"))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@test.com"));

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("POST /api/users/profiles : interdit à un utilisateur ordinaire (403)")
    void createProfile_shouldBeForbiddenForConsumer() throws Exception {
        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"1\",\"email\":\"x@test.com\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());

        assertEquals(0, userProfileRepository.count());
    }

    @Test
    @DisplayName("POST /api/users/profiles : interdit sans authentification")
    void createProfile_shouldFailWithoutAuth() throws Exception {
        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"1\",\"email\":\"x@test.com\"}"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("POST /api/users/profiles : un profil LIVREUR est synchronisé vers delivery-service")
    void createProfile_shouldSyncDriver() throws Exception {
        UserProfileDto driver = UserProfileDto.builder()
                .id("d1").firstName("Driss").lastName("Livreur")
                .email("driss@test.com").role("DRIVER").vehicleType("MOTO").build();

        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(driver)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleType").value("MOTO"))
                .andExpect(jsonPath("$.isAvailable").value(false));

        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("POST /api/users/profiles : un échec RabbitMQ ne fait pas échouer la création")
    void createProfile_shouldSurviveRabbitFailure() throws Exception {
        doThrow(new RuntimeException("RabbitMQ down")).when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(Object.class));
        UserProfileDto driver = UserProfileDto.builder()
                .id("d2").firstName("Driss").lastName("Livreur")
                .email("driss2@test.com").role("DRIVER").isAvailable(true).build();

        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(driver)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAvailable").value(true));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("POST /api/users/profiles : doit mettre à jour un profil existant (par ID)")
    void createProfile_shouldUpdateExistingProfileById() throws Exception {
        save("10", "Old", "old@test.com", "CONSUMER");

        UserProfileDto updateDto = UserProfileDto.builder()
                .id("10").firstName("New").lastName("Name")
                .email("new@test.com").role("CONSUMER").build();

        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("New"))
                // L'email reste l'ancien car il est en lecture seule
                .andExpect(jsonPath("$.email").value("old@test.com"));

        assertEquals(1, userProfileRepository.count());
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("POST /api/users/profiles : doit mettre à jour un profil existant (par Email)")
    void createProfile_shouldUpdateExistingProfileByEmail() throws Exception {
        save("11", "Old", "same@test.com", "CONSUMER");

        UserProfileDto updateDto = UserProfileDto.builder()
                .id("different-id").firstName("New").lastName("Name")
                .email("same@test.com").role("CONSUMER").build();

        mockMvc.perform(post("/api/users/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("New"))
                .andExpect(jsonPath("$.id").value("11")); // L'ID ne change pas

        assertEquals(1, userProfileRepository.count());
    }

    // ==========================================
    // LECTURE PAR IDENTIFIANT : vue complète pour soi / ADMIN / SYSTEM, vue publique sinon
    // ==========================================

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/{id} : un client voit la vue PUBLIQUE d'un commerçant (sans e-mail)")
    void getProfileById_shouldReturnPublicViewOfMerchant() throws Exception {
        save("2", "Bob", "bob@test.com", "MERCHANT");

        mockMvc.perform(get("/api/users/profiles/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Bob"))
                .andExpect(jsonPath("$.city").value("Marrakech"))
                // un commerçant est contactable et localisable : adresse et GPS visibles
                .andExpect(jsonPath("$.address").value("12 rue Secrète"))
                .andExpect(jsonPath("$.latitude").value(31.63))
                .andExpect(jsonPath("$.phone").value("0600000000"))
                // ... mais jamais son e-mail
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/{id} : le profil d'un autre client ne montre ni adresse, ni e-mail, ni GPS")
    void getProfileById_shouldHidePrivateDataOfOtherConsumer() throws Exception {
        save("3", "Charlie", "charlie@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Charlie"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.address").doesNotExist())
                .andExpect(jsonPath("$.latitude").doesNotExist())
                .andExpect(jsonPath("$.phone").doesNotExist());
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/{id} : l'utilisateur voit son propre profil complet")
    void getProfileById_shouldReturnFullProfileForSelf() throws Exception {
        save("4", "Alice", "alice@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@test.com"))
                .andExpect(jsonPath("$.address").value("12 rue Secrète"))
                .andExpect(jsonPath("$.latitude").value(31.63));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("GET /api/users/profiles/{id} : les services internes (SYSTEM) voient le profil complet")
    void getProfileById_shouldReturnFullProfileForSystem() throws Exception {
        save("5", "Eve", "eve@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("eve@test.com"))
                .andExpect(jsonPath("$.address").value("12 rue Secrète"));
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/{id} : doit retourner 404 si absent")
    void getProfileById_shouldReturn404() throws Exception {
        mockMvc.perform(get("/api/users/profiles/9999"))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // LECTURE PAR E-MAIL (soi-même ou privilégié)
    // ==========================================

    @Test
    @WithMockUser(username = "charlie@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/email/{email} : l'utilisateur retrouve son propre profil")
    void getProfileByEmail_shouldReturnOwnProfile() throws Exception {
        save("3", "Charlie", "charlie@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/email/charlie@test.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Charlie"));
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/email/{email} : refusé pour le profil d'un autre (403)")
    void getProfileByEmail_shouldBeForbiddenForOtherUser() throws Exception {
        save("3", "Charlie", "charlie@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/email/charlie@test.com"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Accès refusé."));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("GET /api/users/profiles/email/{email} : les services internes peuvent chercher par e-mail")
    void getProfileByEmail_shouldWorkForSystem() throws Exception {
        save("3", "Charlie", "charlie@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/email/charlie@test.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("3"));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("GET /api/users/profiles/email/{email} : 404 si l'e-mail est inconnu")
    void getProfileByEmail_shouldReturn404() throws Exception {
        mockMvc.perform(get("/api/users/profiles/email/inconnu@test.com"))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // LISTE COMPLÈTE (ADMIN / SYSTEM uniquement)
    // ==========================================

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("GET /api/users/profiles : un ADMIN voit tous les profils")
    void getAllProfiles_shouldReturnListForAdmin() throws Exception {
        save("4", "A", "a@test.com", "CONSUMER");
        save("5", "B", "b@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles : refusé à un client (annuaire privé)")
    void getAllProfiles_shouldBeForbiddenForConsumer() throws Exception {
        mockMvc.perform(get("/api/users/profiles"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/users/profiles sans auth : doit échouer")
    void getProfiles_withoutAuth_shouldFail() throws Exception {
        mockMvc.perform(get("/api/users/profiles"))
                .andExpect(status().is4xxClientError());
    }

    // ==========================================
    // LISTE DES COMMERÇANTS
    // ==========================================

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("GET /api/users/profiles/merchants : un ADMIN voit les marchands avec toutes les données")
    void getMerchantProfiles_shouldReturnFullListForAdmin() throws Exception {
        save("6", "A", "a@test.com", "MERCHANT");
        save("7", "B", "b@test.com", "CONSUMER");

        mockMvc.perform(get("/api/users/profiles/merchants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].role").value("MERCHANT"))
                .andExpect(jsonPath("$[0].email").value("a@test.com"));
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/users/profiles/merchants : un client voit la vue publique (sans e-mail)")
    void getMerchantProfiles_shouldReturnPublicViewForConsumer() throws Exception {
        save("6", "A", "a@test.com", "MERCHANT");

        mockMvc.perform(get("/api/users/profiles/merchants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].firstName").value("A"))
                .andExpect(jsonPath("$[0].address").value("12 rue Secrète"))
                .andExpect(jsonPath("$[0].email").doesNotExist());
    }

    // ==========================================
    // MISE À JOUR PAR IDENTIFIANT
    // ==========================================

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/users/profiles/{id} : un ADMIN met à jour le profil et peut changer le rôle")
    void updateProfile_adminShouldUpdateFieldsAndRole() throws Exception {
        save("20", "Old", "test@test.com", "CONSUMER");

        UserProfileDto updateDto = UserProfileDto.builder()
                .firstName("Updated").lastName("Name")
                .email("new@test.com").role("MERCHANT").build();

        mockMvc.perform(put("/api/users/profiles/20")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Updated"))
                .andExpect(jsonPath("$.role").value("MERCHANT"))
                // L'email reste l'ancien car il est en lecture seule
                .andExpect(jsonPath("$.email").value("test@test.com"));
    }

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/{id} : l'utilisateur modifie son profil, mais ne peut pas s'attribuer un rôle")
    void updateProfile_selfShouldNotChangeRole() throws Exception {
        save("21", "Old", "me@test.com", "CONSUMER");

        UserProfileDto updateDto = UserProfileDto.builder()
                .firstName("Moi").role("ADMIN").build();

        mockMvc.perform(put("/api/users/profiles/21")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Moi"))
                .andExpect(jsonPath("$.role").value("CONSUMER"));

        assertEquals("CONSUMER", userProfileRepository.findById("21").orElseThrow().getRole());
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/{id} : on ne modifie pas le profil d'un autre (403)")
    void updateProfile_shouldBeForbiddenForOtherUser() throws Exception {
        save("22", "Victime", "victime@test.com", "CONSUMER");

        mockMvc.perform(put("/api/users/profiles/22")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Piraté\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Vous ne pouvez modifier que votre propre profil."));

        assertEquals("Victime", userProfileRepository.findById("22").orElseThrow().getFirstName());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/users/profiles/{id} : doit retourner 404 si absent")
    void updateProfile_shouldReturn404() throws Exception {
        UserProfileDto updateDto = UserProfileDto.builder().firstName("Test").build();

        mockMvc.perform(put("/api/users/profiles/9999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDto)))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "driss@test.com", roles = "DRIVER")
    @DisplayName("PUT /api/users/profiles/{id} : un livreur qui se met en ligne est synchronisé vers delivery-service")
    void updateProfile_driverAvailabilityShouldSync() throws Exception {
        save("23", "Driss", "driss@test.com", "DRIVER");

        mockMvc.perform(put("/api/users/profiles/23")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isAvailable\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAvailable").value(true));

        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    // ==========================================
    // MISE À JOUR DE MON PROFIL
    // ==========================================

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/profile : met à jour le profil de l'utilisateur connecté")
    void updateMyProfile_shouldUpdateCurrentUser() throws Exception {
        save("30", "Old", "me@test.com", "CONSUMER");

        UserProfileDto updateDto = UserProfileDto.builder()
                .firstName("New").lastName("Name")
                .phone("123456").address("Paris").city("Paris")
                .latitude(48.85).longitude(2.35).build();

        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("New"))
                .andExpect(jsonPath("$.latitude").value(48.85))
                .andExpect(jsonPath("$.email").value("me@test.com")); // L'email ne change pas
    }

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/profile : un utilisateur ordinaire ne peut pas changer son rôle")
    void updateMyProfile_shouldIgnoreRoleChange() throws Exception {
        save("31", "Old", "me@test.com", "CONSUMER");

        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\",\"firstName\":\"Moi\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CONSUMER"));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/users/profiles/profile : un ADMIN peut modifier le rôle de son propre profil")
    void updateMyProfile_adminCanChangeRole() throws Exception {
        save("32", "Admin", "admin@test.com", "CONSUMER");

        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MERCHANT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MERCHANT"));
    }

    // ==========================================
    // 🆕 SAISIES : contrôle côté serveur (injections, formats, bornes GPS)
    // ==========================================

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/profile : un prénom contenant du HTML est refusé (400)")
    void updateMyProfile_shouldRejectHtmlInName() throws Exception {
        save("40", "Old", "me@test.com", "CONSUMER");

        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"<img src=x onerror=alert(1)>\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Prénom")));

        assertEquals("Old", userProfileRepository.findById("40").orElseThrow().getFirstName());
    }

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/profile : coordonnées GPS hors limites → 400")
    void updateMyProfile_shouldRejectOutOfRangeCoordinates() throws Exception {
        save("41", "Old", "me@test.com", "CONSUMER");

        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":123.4,\"longitude\":2.35}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Latitude")));

        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":48.8,\"longitude\":-250}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Longitude")));
    }

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/profile : téléphone, adresse ou rôle invalides → 400")
    void updateMyProfile_shouldRejectInvalidPhoneAddressRole() throws Exception {
        save("42", "Old", "me@test.com", "CONSUMER");

        mockMvc.perform(put("/api/users/profiles/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"abc\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/profiles/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"address\":\"<script>x</script>\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/profiles/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"SUPERADMIN\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/profiles/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleType\":\"FUSEE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("POST /api/users/profiles : identifiant ou e-mail invalides → 400, rien n'est enregistré")
    void createProfile_shouldRejectInvalidIdentifierOrEmail() throws Exception {
        mockMvc.perform(post("/api/users/profiles").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"../../etc\",\"email\":\"x@test.com\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/users/profiles").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"ok1\",\"email\":\"pas-un-email\"}"))
                .andExpect(status().isBadRequest());

        assertEquals(0, userProfileRepository.count());
    }

    @Test
    @WithMockUser(username = "me@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/users/profiles/profile : JSON mal formé → 400 avec message")
    void updateMyProfile_shouldRejectMalformedJson() throws Exception {
        mockMvc.perform(put("/api/users/profiles/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Requête invalide : le format des données envoyées est incorrect."));
    }
}