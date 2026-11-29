package com.foodrescue.reservationservice.scheduler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.reservationservice.client.OfferClient;
import com.foodrescue.reservationservice.client.UserServiceClient;
import com.foodrescue.reservationservice.dto.OfferResponse;
import com.foodrescue.reservationservice.dto.UserProfileResponse;
import com.foodrescue.reservationservice.entity.Reservation;
import com.foodrescue.reservationservice.entity.ReservationStatus;
import com.foodrescue.reservationservice.repository.ReservationRepository;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Scénario « paiement obligatoire » : activé par reservation.payment.pending-enabled=true
// (la réservation reste PENDING tant que le paiement Stripe n'est pas validé, et l'annulation automatique est active).
@SpringBootTest(properties = {
        "reservation.payment.pending-enabled=true",
        "reservation.payment.cleanup-initial-delay-ms=3600000",
        "reservation.payment.pending-timeout-minutes=40"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReservationPendingFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private PendingReservationCleanupJob cleanupJob;

    @Autowired
    private ObjectMapper objectMapper;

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

    private Reservation pending(LocalDateTime reservationDate, ReservationStatus status) {
        return reservationRepository.save(Reservation.builder()
                .consumerId("consumer-uuid-123")
                .offerId(1L)
                .quantity(2)
                .totalPrice(new BigDecimal("10.00"))
                .status(status)
                .reservationDate(reservationDate)
                .build());
    }

    private UserProfileResponse aliceProfile() {
        UserProfileResponse profile = new UserProfileResponse();
        profile.setId("consumer-uuid-123");
        profile.setEmail("alice@test.com");
        profile.setLatitude(33.5);
        profile.setLongitude(-7.6);
        return profile;
    }

    // ==========================================
    // Création : PENDING, sans notification tant que le paiement n'est pas validé
    // ==========================================

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("POST /api/reservations : la réservation reste PENDING et aucun e-mail n'est envoyé")
    void createReservation_shouldBePendingWithoutNotification() throws Exception {
        OfferResponse offer = OfferResponse.builder()
                .id(1L).merchantId("merchant-uuid-123").productId(1L)
                .originalPrice(new BigDecimal("15.00")).discountedPrice(new BigDecimal("5.00"))
                .quantity(10).remainingQuantity(10).status("AVAILABLE").build();
        when(offerClient.getOfferById(1L)).thenReturn(offer);
        when(userServiceClient.getUserByEmail("alice@test.com")).thenReturn(aliceProfile());

        mockMvc.perform(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("offerId", 1, "quantity", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        verify(offerClient, times(1)).decrementStock(1L, 2);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    // ==========================================
    // Annulation automatique des réservations impayées
    // ==========================================

    @Test
    @DisplayName("Job : annule une réservation PENDING trop ancienne et restitue le stock")
    void job_shouldCancelStalePendingAndRestoreStock() {
        Reservation stale = pending(LocalDateTime.now().minusMinutes(60), ReservationStatus.PENDING);

        cleanupJob.cancelUnpaidReservations();

        Reservation reloaded = reservationRepository.findById(stale.getId()).orElseThrow();
        assertEquals(ReservationStatus.CANCELLED, reloaded.getStatus());
        verify(offerClient, times(1)).incrementStock(1L, 2);
    }

    @Test
    @DisplayName("Job : ne touche pas une réservation PENDING récente")
    void job_shouldKeepRecentPending() {
        Reservation recent = pending(LocalDateTime.now().minusMinutes(5), ReservationStatus.PENDING);

        cleanupJob.cancelUnpaidReservations();

        assertEquals(ReservationStatus.PENDING, reservationRepository.findById(recent.getId()).orElseThrow().getStatus());
        verify(offerClient, never()).incrementStock(anyLong(), anyInt());
    }

    @Test
    @DisplayName("Job : ne touche pas une réservation déjà payée (CONFIRMED), même ancienne")
    void job_shouldIgnoreConfirmedReservations() {
        Reservation confirmed = pending(LocalDateTime.now().minusMinutes(120), ReservationStatus.CONFIRMED);

        cleanupJob.cancelUnpaidReservations();

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(confirmed.getId()).orElseThrow().getStatus());
        verify(offerClient, never()).incrementStock(anyLong(), anyInt());
    }

    @Test
    @DisplayName("Job : si le stock ne peut pas être restitué, la réservation redevient PENDING (nouvel essai au prochain passage)")
    void job_shouldRevertWhenStockRestoreFails() {
        Reservation stale = pending(LocalDateTime.now().minusMinutes(60), ReservationStatus.PENDING);
        doThrow(new RuntimeException("offer-service down")).when(offerClient).incrementStock(1L, 2);

        cleanupJob.cancelUnpaidReservations();

        assertEquals(ReservationStatus.PENDING, reservationRepository.findById(stale.getId()).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("Job : traite chaque réservation indépendamment")
    void job_shouldProcessEachReservation() {
        Reservation first = pending(LocalDateTime.now().minusMinutes(90), ReservationStatus.PENDING);
        Reservation second = pending(LocalDateTime.now().minusMinutes(70), ReservationStatus.PENDING);

        cleanupJob.cancelUnpaidReservations();

        assertEquals(ReservationStatus.CANCELLED, reservationRepository.findById(first.getId()).orElseThrow().getStatus());
        assertEquals(ReservationStatus.CANCELLED, reservationRepository.findById(second.getId()).orElseThrow().getStatus());
        verify(offerClient, times(2)).incrementStock(1L, 2);
    }

    @Test
    @DisplayName("Job : une réservation confirmée par le paiement entre-temps n'est pas annulée (changement de statut atomique)")
    void job_shouldNotCancelReservationConfirmedMeanwhile() {
        Reservation stale = pending(LocalDateTime.now().minusMinutes(60), ReservationStatus.PENDING);
        // Le paiement confirme la réservation au moment où le job allait l'annuler
        int updated = reservationRepository.updateStatusIfCurrent(stale.getId(), ReservationStatus.PENDING, ReservationStatus.CONFIRMED, null);
        assertEquals(1, updated);

        cleanupJob.cancelUnpaidReservations();

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findById(stale.getId()).orElseThrow().getStatus());
        verify(offerClient, never()).incrementStock(anyLong(), anyInt());
    }
}