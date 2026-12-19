package com.foodrescue.reservationservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.reservationservice.client.OfferClient;
import com.foodrescue.reservationservice.client.UserServiceClient;
import com.foodrescue.reservationservice.dto.OfferResponse;
import com.foodrescue.reservationservice.dto.UserProfileResponse;
import com.foodrescue.reservationservice.entity.Reservation;
import com.foodrescue.reservationservice.entity.ReservationStatus;
import com.foodrescue.reservationservice.repository.ReservationRepository;
import com.foodrescue.reservationservice.security.JwtService;
import feign.FeignException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReservationControllerTest {

    private static final String ALICE = "alice@test.com";
    private static final String CONSUMER_ID = "consumer-uuid-123"; // ⚠️ String (UUID)
    private static final String MERCHANT_ID = "merchant-uuid-123"; // ⚠️ String (UUID)

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @MockitoBean
    private OfferClient offerClient;

    @MockitoBean
    private UserServiceClient userServiceClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        Mockito.reset(offerClient, userServiceClient, rabbitTemplate);
    }

    // ==========================================
    // OUTILS
    // ==========================================

    private Reservation createTestReservation() {
        return createTestReservation(ReservationStatus.CONFIRMED);
    }

    private Reservation createTestReservation(ReservationStatus status) {
        return reservationRepository.save(Reservation.builder()
                .consumerId(CONSUMER_ID)
                .offerId(1L)
                .quantity(2)
                .totalPrice(new BigDecimal("10.00"))
                .status(status)
                .reservationDate(LocalDateTime.now())
                .build());
    }

    private OfferResponse mockOffer(int remainingQty) {
        return OfferResponse.builder()
                .id(1L)
                .merchantId(MERCHANT_ID)
                .productId(1L)
                .originalPrice(new BigDecimal("15.00"))
                .discountedPrice(new BigDecimal("5.00"))
                .quantity(10)
                .remainingQuantity(remainingQty)
                .status("AVAILABLE")
                .build();
    }

    private OfferResponse offerWith(String status, LocalDateTime expiresAt) {
        return OfferResponse.builder()
                .id(1L)
                .merchantId(MERCHANT_ID)
                .productId(1L)
                .originalPrice(new BigDecimal("15.00"))
                .discountedPrice(new BigDecimal("5.00"))
                .quantity(10)
                .remainingQuantity(10)
                .status(status)
                .expiresAt(expiresAt)
                .build();
    }

    private UserProfileResponse profile(String id, String email, Double latitude, Double longitude) {
        UserProfileResponse profile = new UserProfileResponse();
        profile.setId(id);
        profile.setEmail(email);
        profile.setFirstName("Alice");
        profile.setLastName("Dupont");
        profile.setAddress("1 rue de Paris");
        profile.setLatitude(latitude);
        profile.setLongitude(longitude);
        return profile;
    }

    // Alice a un profil complet (avec coordonnées GPS) : cas nominal
    private void aliceIsKnownWithLocation() {
        when(userServiceClient.getUserByEmail(ALICE)).thenReturn(profile(CONSUMER_ID, ALICE, 33.5731, -7.5898));
    }

    // Alice est reconnue par e-mail (utile pour les contrôles de propriété)
    private void aliceIsKnown() {
        when(userServiceClient.getUserByEmail(ALICE)).thenReturn(profile(CONSUMER_ID, ALICE, null, null));
    }

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private String createBody(int quantity, String deliveryType) throws Exception {
        return json(Map.of("offerId", 1, "quantity", quantity, "deliveryType", deliveryType));
    }

    private String tokenFor(String userId, String... roles) {
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret));
        return Jwts.builder()
                .subject("user@test.com")
                .claim("userId", userId)
                .claim("roles", List.of(roles))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key)
                .compact();
    }

    private FeignException feignWithStatus(int status) {
        FeignException exception = mock(FeignException.class);
        when(exception.status()).thenReturn(status);
        return exception;
    }

    // ==========================================
    // LISTE GÉNÉRALE (ADMIN / SYSTEM)
    // ==========================================

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("GET /api/reservations : un ADMIN voit la liste")
    void getAllReservations_adminShouldReturnList() throws Exception {
        createTestReservation();

        mockMvc.perform(get("/api/reservations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations : refusé à un client")
    void getAllReservations_shouldBeForbiddenForConsumer() throws Exception {
        mockMvc.perform(get("/api/reservations"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/reservations sans auth : doit échouer")
    void getAllReservations_shouldFailWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/reservations"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("GET /api/reservations : un JWT ADMIN valide authentifie la requête (filtre JWT)")
    void getAllReservations_shouldAcceptValidJwt() throws Exception {
        createTestReservation();

        mockMvc.perform(get("/api/reservations")
                        .header("Authorization", "Bearer " + tokenFor("admin-1", "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("GET /api/reservations : le token système (appels entre services) est accepté")
    void getAllReservations_shouldAcceptSystemToken() throws Exception {
        createTestReservation();

        mockMvc.perform(get("/api/reservations")
                        .header("Authorization", "Bearer " + jwtService.generateSystemToken()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/reservations : un JWT invalide est refusé")
    void getAllReservations_shouldRejectInvalidJwt() throws Exception {
        mockMvc.perform(get("/api/reservations")
                        .header("Authorization", "Bearer ceci.nest.pas.un.jwt"))
                .andExpect(status().is4xxClientError());
    }

    // ==========================================
    // CRÉATION
    // ==========================================

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : création réussie (retrait en magasin)")
    void createReservation_shouldWork() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(2, "PICKUP")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consumerId").value(CONSUMER_ID))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.status").value("PENDING")) // ⬅️ MODIFIÉ : On attend PENDING maintenant
                .andExpect(jsonPath("$.totalPrice").value(10.00));

        verify(offerClient, times(1)).decrementStock(1L, 2);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class)); // ⬅️ MODIFIÉ : Pas d'événement immédiat en mode PENDING
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : le type de livraison par défaut est PICKUP")
    void createReservation_shouldDefaultToPickup() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("offerId", 1, "quantity", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryType").value("PICKUP"))
                .andExpect(jsonPath("$.totalPrice").value(5.00));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : la livraison est ajoutée au total, calculée côté serveur")
    void createReservation_shouldAddDeliveryFee() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();
        // Commerçant au même endroit que le client : distance nulle, tarif minimum de 10 MAD
        when(userServiceClient.getUserById(MERCHANT_ID)).thenReturn(profile(MERCHANT_ID, "m@test.com", 33.5731, -7.5898));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(2, "DELIVERY")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryType").value("DELIVERY"))
                .andExpect(jsonPath("$.deliveryFee").value(10.00))
                .andExpect(jsonPath("$.totalPrice").value(20.00));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : tarif de livraison selon la distance")
    void createReservation_shouldComputeDeliveryFeeFromDistance() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();
        // Environ 1 degré de latitude d'écart (≈ 111 km) : le tarif dépasse largement le minimum
        when(userServiceClient.getUserById(MERCHANT_ID)).thenReturn(profile(MERCHANT_ID, "m@test.com", 34.5731, -7.5898));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "DELIVERY")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryFee").value(org.hamcrest.Matchers.greaterThan(100.0)));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : tarif de repli (15 MAD) si le commerçant n'a pas de coordonnées")
    void createReservation_shouldFallbackFeeWithoutMerchantLocation() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();
        when(userServiceClient.getUserById(MERCHANT_ID)).thenReturn(profile(MERCHANT_ID, "m@test.com", null, null));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "DELIVERY")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryFee").value(15.00));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : tarif de repli (15 MAD) si le profil du commerçant est indisponible")
    void createReservation_shouldFallbackFeeWhenMerchantLookupFails() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();
        when(userServiceClient.getUserById(MERCHANT_ID)).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "DELIVERY")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryFee").value(15.00));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : sans adresse de livraison configurée → 400")
    void createReservation_shouldFailWithoutLocation() throws Exception {
        aliceIsKnown(); // profil sans coordonnées
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, null, null));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("adresse de livraison")));

        verify(offerClient, never()).decrementStock(anyLong(), anyInt());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : la localisation est relue par identifiant si absente du profil trouvé par e-mail")
    void createReservation_shouldRereadProfileById() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnown(); // sans coordonnées
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, 33.5, -7.6));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consumerId").value(CONSUMER_ID));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : 503 si le profil est introuvable et l'identité inconnue")
    void createReservation_shouldReturn503WhenUserUnknown() throws Exception {
        when(userServiceClient.getUserByEmail(ALICE)).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isServiceUnavailable());

        verify(offerClient, never()).decrementStock(anyLong(), anyInt());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : l'identité est lue dans le JWT si le profil par e-mail est indisponible")
    void createReservation_shouldUseIdentityFromToken() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        when(userServiceClient.getUserByEmail(ALICE)).thenThrow(new RuntimeException("user-service down"));
        when(userServiceClient.getUserById("token-user")).thenReturn(profile("token-user", ALICE, 33.5, -7.6));

        mockMvc.perform(post("/api/reservations")
                        .header("Authorization", "Bearer " + tokenFor("token-user", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consumerId").value("token-user"));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : 503 si le profil ne peut pas être vérifié")
    void createReservation_shouldReturn503WhenProfileCannotBeChecked() throws Exception {
        when(userServiceClient.getUserByEmail(ALICE)).thenThrow(new RuntimeException("user-service down"));
        when(userServiceClient.getUserById("token-user")).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(post("/api/reservations")
                        .header("Authorization", "Bearer " + tokenFor("token-user", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : stock insuffisant → 409")
    void createReservation_shouldFailIfInsufficientStock() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(1));
        aliceIsKnownWithLocation();

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(5, "PICKUP")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Stock insuffisant. Disponible : 1"));

        verify(offerClient, never()).decrementStock(anyLong(), anyInt());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : 409 si le stock est pris entre-temps par un autre client")
    void createReservation_shouldReturn409WhenStockTakenMeanwhile() throws Exception {
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        aliceIsKnownWithLocation();
        doThrow(feignWithStatus(409)).when(offerClient).decrementStock(1L, 2);

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(2, "PICKUP")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Stock insuffisant : ces portions viennent d'être réservées."));

        assertEquals(0, reservationRepository.count());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : offre introuvable → 404")
    void createReservation_shouldReturn404IfOfferMissing() throws Exception {
        aliceIsKnownWithLocation();
        when(offerClient.getOfferById(1L)).thenThrow(new RuntimeException("not found"));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Offre introuvable."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : offre non disponible → 400")
    void createReservation_shouldFailIfOfferNotAvailable() throws Exception {
        aliceIsKnownWithLocation();
        when(offerClient.getOfferById(1L)).thenReturn(offerWith("CANCELLED", null));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Impossible de réserver : cette offre n'est plus disponible."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : offre expirée → 400")
    void createReservation_shouldFailIfOfferExpired() throws Exception {
        aliceIsKnownWithLocation();
        when(offerClient.getOfferById(1L)).thenReturn(offerWith("AVAILABLE", LocalDateTime.now().minusHours(1)));

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "PICKUP")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Impossible de réserver : cette offre a expiré."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : offerId manquant → 400")
    void createReservation_shouldFailIfMissingOfferId() throws Exception {
        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("quantity", 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'identifiant de l'offre est obligatoire."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : quantité invalide → 400")
    void createReservation_shouldFailIfQuantityInvalid() throws Exception {
        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("offerId", 1, "quantity", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La quantité doit être supérieure à zéro."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("POST /api/reservations : quantité excessive (> 100) → 400")
    void createReservation_shouldFailIfQuantityTooLarge() throws Exception {
        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("offerId", 1, "quantity", 101))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La quantité ne peut pas dépasser 100 par réservation."));
    }

    @Test
    @DisplayName("POST /api/reservations sans auth : doit échouer")
    void createReservation_shouldFailWithoutAuth() throws Exception {
        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(2, "PICKUP")))
                .andExpect(status().is4xxClientError());
    }

    // ==========================================
    // CONFIRMATION DU PAIEMENT (ROLE_SYSTEM : appelé par payment-service)
    // ==========================================

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/reservations/{id}/confirm : une réservation déjà CONFIRMED reste CONFIRMED")
    void confirmReservation_shouldKeepConfirmed() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/reservations/{id}/confirm : PENDING → CONFIRMED et notification envoyée")
    void confirmReservation_shouldConfirmPending() throws Exception {
        Reservation reservation = createTestReservation(ReservationStatus.PENDING);
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, 33.5, -7.6));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/reservations/{id}/confirm : la notification n'empêche pas la confirmation si le profil est indisponible")
    void confirmReservation_shouldConfirmEvenIfProfileUnavailable() throws Exception {
        Reservation reservation = createTestReservation(ReservationStatus.PENDING);
        when(userServiceClient.getUserById(CONSUMER_ID)).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/reservations/{id}/confirm : ne ressuscite pas une réservation annulée")
    void confirmReservation_shouldNotReviveCancelled() throws Exception {
        Reservation reservation = createTestReservation(ReservationStatus.CANCELLED);

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals(ReservationStatus.CANCELLED, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/reservations/{id}/confirm : 404 si la réservation n'existe pas")
    void confirmReservation_shouldReturn404() throws Exception {
        mockMvc.perform(put("/api/reservations/9999/confirm"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Réservation introuvable."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/confirm : interdit à un client (il ne peut pas « se confirmer » seul)")
    void confirmReservation_shouldBeForbiddenForConsumer() throws Exception {
        Reservation reservation = createTestReservation(ReservationStatus.PENDING);

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/confirm"))
                .andExpect(status().isForbidden());

        assertEquals(ReservationStatus.PENDING, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    // ==========================================
    // ANNULATION
    // ==========================================

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : le propriétaire annule, le stock est restitué")
    void cancelReservation_shouldWork() throws Exception {
        Reservation reservation = createTestReservation();
        aliceIsKnown();
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, null, null));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").exists());

        verify(offerClient, times(1)).incrementStock(1L, 2);
        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : l'annulation réussit même si l'e-mail est introuvable")
    void cancelReservation_shouldWorkWhenEmailLookupFails() throws Exception {
        Reservation reservation = createTestReservation();
        aliceIsKnown();
        when(userServiceClient.getUserById(CONSUMER_ID)).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : le propriétaire est reconnu via le claim userId du JWT")
    void cancelReservation_shouldRecognizeOwnerFromToken() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel")
                        .header("Authorization", "Bearer " + tokenFor(CONSUMER_ID, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : un autre client reçoit 403")
    void cancelReservation_shouldBeForbiddenForNonOwner() throws Exception {
        Reservation reservation = createTestReservation();
        when(userServiceClient.getUserByEmail("pirate@test.com")).thenReturn(profile("someone-else", "pirate@test.com", null, null));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Accès refusé : cette ressource ne vous appartient pas."));

        verify(offerClient, never()).incrementStock(anyLong(), anyInt());
        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : 403 aussi si la vérification d'identité échoue")
    void cancelReservation_shouldBeForbiddenWhenOwnerCheckFails() throws Exception {
        Reservation reservation = createTestReservation();
        when(userServiceClient.getUserByEmail("pirate@test.com")).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/reservations/{id}/cancel : un ADMIN peut annuler")
    void cancelReservation_adminCanCancel() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : déjà annulée → 400")
    void cancelReservation_shouldFailIfAlreadyCancelled() throws Exception {
        Reservation reservation = createTestReservation(ReservationStatus.CANCELLED);
        aliceIsKnown();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Réservation déjà annulée."));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : terminée ou expirée → 400")
    void cancelReservation_shouldFailIfCompletedOrExpired() throws Exception {
        Reservation completed = createTestReservation(ReservationStatus.COMPLETED);
        Reservation expired = createTestReservation(ReservationStatus.EXPIRED);
        aliceIsKnown();

        mockMvc.perform(put("/api/reservations/" + completed.getId() + "/cancel"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/reservations/" + expired.getId() + "/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Impossible d'annuler une réservation terminée ou expirée."));

        verify(offerClient, never()).incrementStock(anyLong(), anyInt());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/cancel : 404 si la réservation n'existe pas")
    void cancelReservation_shouldReturn404() throws Exception {
        mockMvc.perform(put("/api/reservations/9999/cancel"))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // CLÔTURE (retrait validé)
    // ==========================================

    @Test
    @DisplayName("PUT /api/reservations/{id}/complete : delivery-service (jeton système) peut clôturer")
    void completeReservation_systemShouldWork() throws Exception {
        Reservation reservation = createTestReservation();
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, null, null));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete")
                        .header("Authorization", "Bearer " + tokenFor("system", "ROLE_SYSTEM")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    // Le livreur termine sa course dans delivery-service, qui vérifie qu'elle lui est assignée (SCRUM-63)
    @Test
    @DisplayName("PUT /api/reservations/{id}/complete : un livreur ne peut pas clôturer directement (403)")
    void completeReservation_driverShouldBeForbidden() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete")
                        .header("Authorization", "Bearer " + tokenFor("driver-1", "ROLE_DRIVER")))
                .andExpect(status().isForbidden());

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/reservations/{id}/complete : le commerçant propriétaire de l'offre peut clôturer")
    void completeReservation_ownerMerchantShouldWork() throws Exception {
        Reservation reservation = createTestReservation();
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        when(userServiceClient.getUserByEmail("martin@test.com")).thenReturn(profile(MERCHANT_ID, "martin@test.com", null, null));
        when(userServiceClient.getUserById(CONSUMER_ID)).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @WithMockUser(username = "autre@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/reservations/{id}/complete : un autre commerçant reçoit 403")
    void completeReservation_otherMerchantShouldBeForbidden() throws Exception {
        Reservation reservation = createTestReservation();
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        when(userServiceClient.getUserByEmail("autre@test.com")).thenReturn(profile("other-merchant", "autre@test.com", null, null));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Cette réservation ne concerne pas l'une de vos offres."));

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/reservations/{id}/complete : 503 si l'offre ne peut pas être vérifiée")
    void completeReservation_shouldReturn503WhenOfferLookupFails() throws Exception {
        Reservation reservation = createTestReservation();
        when(offerClient.getOfferById(1L)).thenThrow(new RuntimeException("offer-service down"));

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("PUT /api/reservations/{id}/complete : un client ne peut pas se « clôturer » lui-même (403)")
    void completeReservation_shouldBeForbiddenForConsumer() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete"))
                .andExpect(status().isForbidden());

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/reservations/{id}/complete : un ADMIN peut clôturer")
    void completeReservation_adminShouldWork() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/reservations/{id}/complete : pas CONFIRMED → 400")
    void completeReservation_shouldFailIfNotConfirmed() throws Exception {
        Reservation reservation = createTestReservation(ReservationStatus.CANCELLED);

        mockMvc.perform(put("/api/reservations/" + reservation.getId() + "/complete"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Seules les réservations CONFIRMED peuvent être marquées COMPLETED."));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/reservations/{id}/complete : 404 si la réservation n'existe pas")
    void completeReservation_shouldReturn404() throws Exception {
        mockMvc.perform(put("/api/reservations/9999/complete"))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // LECTURE PAR IDENTIFIANT / PAR CLIENT
    // ==========================================

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/{id} : le propriétaire peut consulter")
    void getReservationById_ownerShouldReturn() throws Exception {
        Reservation reservation = createTestReservation();
        aliceIsKnown();

        mockMvc.perform(get("/api/reservations/" + reservation.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reservation.getId()));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/reservations/{id} : un autre client reçoit 403")
    void getReservationById_nonOwnerShouldBeForbidden() throws Exception {
        Reservation reservation = createTestReservation();
        when(userServiceClient.getUserByEmail("pirate@test.com")).thenReturn(profile("someone-else", "pirate@test.com", null, null));

        mockMvc.perform(get("/api/reservations/" + reservation.getId()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/reservations/{id} : seul le commerçant de l'offre peut consulter, les autres reçoivent 403")
    void getReservationById_onlyOfferMerchantShouldRead() throws Exception {
        Reservation reservation = createTestReservation();
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));

        mockMvc.perform(get("/api/reservations/" + reservation.getId())
                        .header("Authorization", "Bearer " + tokenFor(MERCHANT_ID, "ROLE_MERCHANT")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reservations/" + reservation.getId())
                        .header("Authorization", "Bearer " + tokenFor("other-merchant", "ROLE_MERCHANT")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/reservations/{id} : un commerçant lit la réservation qu'il a faite lui-même")
    void getReservationById_merchantShouldReadOwnPurchase() throws Exception {
        Reservation reservation = createTestReservation();

        mockMvc.perform(get("/api/reservations/" + reservation.getId())
                        .header("Authorization", "Bearer " + tokenFor(CONSUMER_ID, "ROLE_MERCHANT")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/reservations/{id} : offre invérifiable → 503, offre inconnue → 403")
    void getReservationById_shouldRefuseWhenOfferCannotBeChecked() throws Exception {
        Reservation reservation = createTestReservation();
        String merchant = "Bearer " + tokenFor(MERCHANT_ID, "ROLE_MERCHANT");

        when(offerClient.getOfferById(1L)).thenThrow(new RuntimeException("offer-service down"));
        mockMvc.perform(get("/api/reservations/" + reservation.getId()).header("Authorization", merchant))
                .andExpect(status().isServiceUnavailable());

        Mockito.reset(offerClient); // renvoie null : offre inconnue
        mockMvc.perform(get("/api/reservations/" + reservation.getId()).header("Authorization", merchant))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/{id} : 404 si introuvable")
    void getReservationById_shouldReturn404() throws Exception {
        mockMvc.perform(get("/api/reservations/9999"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/user/{consumerId} : le client voit ses réservations")
    void getReservationsByUser_ownerShouldReturnList() throws Exception {
        createTestReservation();
        aliceIsKnown();
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));

        mockMvc.perform(get("/api/reservations/user/" + CONSUMER_ID)) // ⚠️ String (UUID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/user/{consumerId} : le propriétaire est reconnu via le JWT, sans appel au user-service")
    void getReservationsByUser_shouldRecognizeOwnerFromToken() throws Exception {
        createTestReservation();
        when(offerClient.getOfferById(1L)).thenThrow(new RuntimeException("offer-service down"));

        mockMvc.perform(get("/api/reservations/user/" + CONSUMER_ID)
                        .header("Authorization", "Bearer " + tokenFor(CONSUMER_ID, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        verify(userServiceClient, never()).getUserByEmail(anyString());
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/reservations/user/{consumerId} : un autre client reçoit 403")
    void getReservationsByUser_nonOwnerShouldBeForbidden() throws Exception {
        createTestReservation();
        when(userServiceClient.getUserByEmail("pirate@test.com")).thenReturn(profile("someone-else", "pirate@test.com", null, null));

        mockMvc.perform(get("/api/reservations/user/" + CONSUMER_ID))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("GET /api/reservations/user/{consumerId} : un ADMIN peut consulter")
    void getReservationsByUser_adminShouldReturnList() throws Exception {
        createTestReservation();
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));

        mockMvc.perform(get("/api/reservations/user/" + CONSUMER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    // ==========================================
    // LECTURE PAR COMMERÇANT
    // ==========================================

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/reservations/merchant/{merchantId} : liste enrichie, adresse du client masquée")
    void getReservationsByMerchant_shouldReturnEnrichedListWithoutAddress() throws Exception {
        createTestReservation();
        when(userServiceClient.getUserByEmail("martin@test.com")).thenReturn(profile(MERCHANT_ID, "martin@test.com", null, null));
        when(offerClient.getOffersByMerchant(MERCHANT_ID)).thenReturn(List.of(mockOffer(10)));
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, 33.5731, -7.5898));

        mockMvc.perform(get("/api/reservations/merchant/" + MERCHANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].offer.id").value(1))
                .andExpect(jsonPath("$[0].consumer.firstName").value("Alice"))
                .andExpect(jsonPath("$[0].consumer.address").doesNotExist())
                .andExpect(jsonPath("$[0].consumer.latitude").doesNotExist())
                .andExpect(jsonPath("$[0].consumer.longitude").doesNotExist());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/reservations/merchant/{merchantId} : le profil du client est lu une seule fois (cache)")
    void getReservationsByMerchant_shouldCacheConsumerProfile() throws Exception {
        createTestReservation();
        createTestReservation();
        when(userServiceClient.getUserByEmail("martin@test.com")).thenReturn(profile(MERCHANT_ID, "martin@test.com", null, null));
        when(offerClient.getOffersByMerchant(MERCHANT_ID)).thenReturn(List.of(mockOffer(10)));
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, 33.5, -7.5));

        mockMvc.perform(get("/api/reservations/merchant/" + MERCHANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        verify(userServiceClient, times(1)).getUserById(CONSUMER_ID);
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/reservations/merchant/{merchantId} : le client reste listé si son profil est indisponible")
    void getReservationsByMerchant_shouldSurviveConsumerLookupFailure() throws Exception {
        createTestReservation();
        when(userServiceClient.getUserByEmail("martin@test.com")).thenReturn(profile(MERCHANT_ID, "martin@test.com", null, null));
        when(offerClient.getOffersByMerchant(MERCHANT_ID)).thenReturn(List.of(mockOffer(10)));
        when(userServiceClient.getUserById(CONSUMER_ID)).thenThrow(new RuntimeException("user-service down"));

        mockMvc.perform(get("/api/reservations/merchant/" + MERCHANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].consumer").doesNotExist());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/reservations/merchant/{merchantId} : liste vide si le commerçant n'a pas d'offre")
    void getReservationsByMerchant_shouldReturnEmptyListWithoutOffers() throws Exception {
        when(userServiceClient.getUserByEmail("martin@test.com")).thenReturn(profile(MERCHANT_ID, "martin@test.com", null, null));
        when(offerClient.getOffersByMerchant(MERCHANT_ID)).thenReturn(List.of());

        mockMvc.perform(get("/api/reservations/merchant/" + MERCHANT_ID))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/reservations/merchant/{merchantId} : 500 avec message si offer-service est indisponible")
    void getReservationsByMerchant_shouldReturn500WhenOfferServiceFails() throws Exception {
        when(userServiceClient.getUserByEmail("martin@test.com")).thenReturn(profile(MERCHANT_ID, "martin@test.com", null, null));
        when(offerClient.getOffersByMerchant(MERCHANT_ID)).thenThrow(new RuntimeException("offer-service down"));

        mockMvc.perform(get("/api/reservations/merchant/" + MERCHANT_ID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Erreur lors de la récupération des réservations du marchand."));
    }

    @Test
    @WithMockUser(username = "autre@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/reservations/merchant/{merchantId} : un autre commerçant reçoit 403")
    void getReservationsByMerchant_otherMerchantShouldBeForbidden() throws Exception {
        when(userServiceClient.getUserByEmail("autre@test.com")).thenReturn(profile("other-merchant", "autre@test.com", null, null));

        mockMvc.perform(get("/api/reservations/merchant/" + MERCHANT_ID))
                .andExpect(status().isForbidden());

        verify(offerClient, never()).getOffersByMerchant(anyString());
    }

    // ==========================================
    // LECTURE PAR STATUT (ADMIN / SYSTEM)
    // ==========================================

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("GET /api/reservations/status/{status} : doit filtrer par statut")
    void getReservationsByStatus_shouldReturnFilteredList() throws Exception {
        createTestReservation(); // CONFIRMED
        createTestReservation(ReservationStatus.CANCELLED);

        mockMvc.perform(get("/api/reservations/status/CONFIRMED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/status/{status} : refusé à un client")
    void getReservationsByStatus_shouldBeForbiddenForConsumer() throws Exception {
        mockMvc.perform(get("/api/reservations/status/CONFIRMED"))
                .andExpect(status().isForbidden());
    }

    // ==========================================
    // ESTIMATION DES FRAIS DE LIVRAISON
    // ==========================================

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/estimate-delivery-fee : estimation pour le client lui-même")
    void estimateDeliveryFee_ownerShouldGetEstimate() throws Exception {
        aliceIsKnown();
        when(offerClient.getOfferById(1L)).thenReturn(mockOffer(10));
        when(userServiceClient.getUserById(CONSUMER_ID)).thenReturn(profile(CONSUMER_ID, ALICE, 33.5731, -7.5898));
        when(userServiceClient.getUserById(MERCHANT_ID)).thenReturn(profile(MERCHANT_ID, "m@test.com", 33.5731, -7.5898));

        mockMvc.perform(get("/api/reservations/estimate-delivery-fee")
                        .param("offerId", "1")
                        .param("consumerId", CONSUMER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string("10.00"));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/estimate-delivery-fee : tarif de repli (15 MAD) si un service est indisponible")
    void estimateDeliveryFee_shouldFallbackOnError() throws Exception {
        aliceIsKnown();
        when(offerClient.getOfferById(1L)).thenThrow(new RuntimeException("offer-service down"));

        mockMvc.perform(get("/api/reservations/estimate-delivery-fee")
                        .param("offerId", "1")
                        .param("consumerId", CONSUMER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string("15.00"));
    }

    @Test
    @WithMockUser(username = ALICE, roles = "CONSUMER")
    @DisplayName("GET /api/reservations/estimate-delivery-fee : on ne peut pas estimer pour un autre client (403)")
    void estimateDeliveryFee_shouldBeForbiddenForOtherConsumer() throws Exception {
        aliceIsKnown();

        mockMvc.perform(get("/api/reservations/estimate-delivery-fee")
                        .param("offerId", "1")
                        .param("consumerId", "someone-else"))
                .andExpect(status().isForbidden());
    }

    // ==========================================
    // JWT : rôles lus dans le token (couvre JwtService / filtre)
    // ==========================================

    @Test
    @DisplayName("JwtService : le token système porte ROLE_SYSTEM et l'identifiant « system »")
    void jwtService_systemTokenShouldCarrySystemRole() {
        String token = jwtService.generateSystemToken();

        assertEquals("system", jwtService.extractUserId(token));
        assertEquals(true, jwtService.extractAuthorities(token).stream()
                .anyMatch(a -> "ROLE_SYSTEM".equals(a.getAuthority())));
    }
}