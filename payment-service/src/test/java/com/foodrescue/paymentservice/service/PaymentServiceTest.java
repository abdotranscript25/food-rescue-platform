package com.foodrescue.paymentservice.service;

import com.foodrescue.paymentservice.client.OfferClient;
import com.foodrescue.paymentservice.client.ReservationClient;
import com.foodrescue.paymentservice.client.UserClient;
import com.foodrescue.paymentservice.dto.OfferResponse;
import com.foodrescue.paymentservice.dto.ReservationDto;
import com.foodrescue.paymentservice.dto.UserProfileResponse;
import com.foodrescue.paymentservice.model.Payment;
import com.foodrescue.paymentservice.model.PaymentStatus;
import com.foodrescue.paymentservice.repository.PaymentRepository;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class PaymentServiceTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @MockitoBean
    private ReservationClient reservationClient;

    // ⬇️ NÉCESSAIRES POUR LE CONTEXTE SPRING
    @MockitoBean
    private OfferClient offerClient;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;
    // ⬆️ FIN

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        Mockito.reset(reservationClient, offerClient, userClient, rabbitTemplate);
    }

    // ==========================================
    // OUTILS
    // ==========================================

    private ReservationDto reservation(String status, String totalPrice, String deliveryType) {
        ReservationDto reservation = new ReservationDto();
        reservation.setId(1L);
        reservation.setConsumerId("consumer-123");
        reservation.setOfferId(100L);
        reservation.setStatus(status);
        reservation.setTotalPrice(totalPrice == null ? null : new BigDecimal(totalPrice));
        reservation.setDeliveryType(deliveryType);
        return reservation;
    }

    private Payment pendingPayment(long reservationId, String sessionId) {
        return paymentRepository.save(Payment.builder()
                .reservationId(reservationId).clientId("consumer-123").amount(50.0)
                .currency("MAD").paymentMethod("CARD").status(PaymentStatus.PENDING)
                .stripeSessionId(sessionId).build());
    }

    private MockedStatic<Session> stripeReturning(AtomicReference<SessionCreateParams> captured) {
        MockedStatic<Session> mockedSession = mockStatic(Session.class);
        Session mockSession = mock(Session.class);
        when(mockSession.getId()).thenReturn("cs_test_mock123");
        when(mockSession.getUrl()).thenReturn("https://checkout.stripe.com/mock_url");
        mockedSession.when(() -> Session.create(any(SessionCreateParams.class))).thenAnswer(invocation -> {
            captured.set(invocation.getArgument(0));
            return mockSession;
        });
        return mockedSession;
    }

    // Remplacez votre ancienne méthode feignWithStatus par celle-ci :
    private FeignException feignWithStatus(int status) {
        return FeignException.errorStatus(
                "methodKey",
                feign.Response.builder()
                        .status(status)
                        .reason("Simulated Feign Error")
                        .request(feign.Request.create(
                                feign.Request.HttpMethod.GET,
                                "/test",
                                java.util.Map.of(),
                                null,
                                null,
                                null
                        ))
                        .build()
        );
    }

    // ==========================================
    // processPayment
    // ==========================================

    @Test
    @DisplayName("processPayment : utilise le montant et le client OFFICIELS de la réservation (pas ceux du navigateur)")
    void processPayment_shouldUseOfficialAmountAndClient() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "55.00", "PICKUP"));
        AtomicReference<SessionCreateParams> captured = new AtomicReference<>();

        try (MockedStatic<Session> ignored = stripeReturning(captured)) {
            // Le navigateur prétend payer 1 MAD pour un autre client : ces valeurs doivent être ignorées
            String url = paymentService.processPayment(1L, "autre-client", 1.0, "CREDIT_CARD", true);

            assertEquals("https://checkout.stripe.com/mock_url", url);

            Payment saved = paymentRepository.findByReservationId(1L).orElseThrow();
            assertEquals(PaymentStatus.PENDING, saved.getStatus());
            assertEquals(55.0, saved.getAmount());
            assertEquals("consumer-123", saved.getClientId());
            assertEquals("cs_test_mock123", saved.getStripeSessionId());
            assertEquals("MAD", saved.getCurrency());

            SessionCreateParams params = captured.get();
            assertEquals(5500L, params.getLineItems().get(0).getPriceData().getUnitAmount());
            assertEquals("mad", params.getLineItems().get(0).getPriceData().getCurrency());
            assertNotNull(params.getExpiresAt());
            assertTrue(params.getSuccessUrl().contains("/payment-success?session_id="));
            assertTrue(params.getCancelUrl().endsWith("/payment-cancel"));
        }
    }

    @Test
    @DisplayName("processPayment : une réservation PENDING peut être payée, les centimes sont arrondis correctement")
    void processPayment_shouldAcceptPendingAndRoundCents() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("PENDING", "19.99", "PICKUP"));
        AtomicReference<SessionCreateParams> captured = new AtomicReference<>();

        try (MockedStatic<Session> ignored = stripeReturning(captured)) {
            paymentService.processPayment(1L, "consumer-123", 19.99, "CARD", false);

            assertEquals(1999L, captured.get().getLineItems().get(0).getPriceData().getUnitAmount());
        }
    }

    @Test
    @DisplayName("processPayment : utilise l'appelant (admin) si la réservation n'en indique pas")
    void processPayment_shouldFallbackToRequestClient() {
        ReservationDto reservation = reservation("CONFIRMED", "10.00", "PICKUP");
        reservation.setConsumerId(null);
        when(reservationClient.getReservationById(1L)).thenReturn(reservation);

        try (MockedStatic<Session> ignored = stripeReturning(new AtomicReference<>())) {
            paymentService.processPayment(1L, "client-du-corps", null, "CARD", true);

            assertEquals("client-du-corps", paymentRepository.findByReservationId(1L).orElseThrow().getClientId());
        }
    }

    @Test
    @DisplayName("processPayment : doit échouer si la réservation n'existe pas")
    void processPayment_shouldFailIfReservationNotFound() {
        when(reservationClient.getReservationById(999L)).thenReturn(null);

        Exception exception = assertThrows(RuntimeException.class,
                () -> paymentService.processPayment(999L, "100", 50.0, "CREDIT_CARD", true));

        assertTrue(exception.getMessage().contains("introuvable"));
        assertEquals(0, paymentRepository.count());
    }

    @Test
    @DisplayName("processPayment : doit échouer si Feign plante")
    void processPayment_shouldFailIfFeignThrowsException() {
        when(reservationClient.getReservationById(anyLong())).thenThrow(new RuntimeException("Timeout"));

        Exception exception = assertThrows(RuntimeException.class,
                () -> paymentService.processPayment(1L, "100", 50.0, "CREDIT_CARD", true));

        assertTrue(exception.getMessage().contains("Erreur de communication"));
    }

    @Test
    @DisplayName("processPayment : refuse de payer une réservation annulée (409)")
    void processPayment_shouldRejectCancelledReservation() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CANCELLED", "50.00", "PICKUP"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> paymentService.processPayment(1L, "100", 50.0, "CARD", true));

        assertEquals(HttpStatus.CONFLICT.value(), ex.getStatusCode().value());
        assertEquals(0, paymentRepository.count());
    }

    @Test
    @DisplayName("processPayment : refuse un second paiement pour la même réservation (409)")
    void processPayment_shouldRejectDuplicatePayment() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "50.00", "PICKUP"));
        pendingPayment(1L, "cs_existing");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> paymentService.processPayment(1L, "100", 50.0, "CARD", true));

        assertEquals(HttpStatus.CONFLICT.value(), ex.getStatusCode().value());
        assertEquals(1, paymentRepository.count());
    }

    @Test
    @DisplayName("processPayment : refuse un montant absent ou nul (409)")
    void processPayment_shouldRejectInvalidAmount() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", null, "PICKUP"));
        assertEquals(HttpStatus.CONFLICT.value(), assertThrows(ResponseStatusException.class,
                () -> paymentService.processPayment(1L, "100", 50.0, "CARD", true)).getStatusCode().value());

        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "0.00", "PICKUP"));
        assertEquals(HttpStatus.CONFLICT.value(), assertThrows(ResponseStatusException.class,
                () -> paymentService.processPayment(1L, "100", 50.0, "CARD", true)).getStatusCode().value());
    }

    @Test
    @DisplayName("processPayment : si Stripe échoue, la réservation est annulée (le stock est remis en vente)")
    void processPayment_shouldCancelReservationWhenStripeFails() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "50.00", "PICKUP"));

        try (MockedStatic<Session> mockedSession = mockStatic(Session.class)) {
            mockedSession.when(() -> Session.create(any(SessionCreateParams.class))).thenThrow(new RuntimeException("Stripe down"));

            Exception ex = assertThrows(RuntimeException.class,
                    () -> paymentService.processPayment(1L, "100", 50.0, "CARD", true));

            assertTrue(ex.getMessage().contains("Erreur lors de la création de la session Stripe"));
        }

        verify(reservationClient, times(1)).cancelReservation(1L);
        assertEquals(0, paymentRepository.count());
    }

    @Test
    @DisplayName("processPayment : l'erreur Stripe est signalée même si l'annulation échoue aussi")
    void processPayment_shouldStillReportStripeErrorWhenCancelFails() {
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "50.00", "PICKUP"));
        when(reservationClient.cancelReservation(1L)).thenThrow(new RuntimeException("reservation-service down"));

        try (MockedStatic<Session> mockedSession = mockStatic(Session.class)) {
            mockedSession.when(() -> Session.create(any(SessionCreateParams.class))).thenThrow(new RuntimeException("Stripe down"));

            Exception ex = assertThrows(RuntimeException.class,
                    () -> paymentService.processPayment(1L, "100", 50.0, "CARD", true));

            assertTrue(ex.getMessage().contains("Stripe down"));
        }
    }

    // ==========================================
    // getPaymentByReservation
    // ==========================================

    @Test
    @DisplayName("getPaymentByReservation : doit retourner le paiement")
    void getPaymentByReservation_shouldReturnPayment() {
        Payment payment = Payment.builder()
                .reservationId(5L).clientId("200").amount(100.0)
                .currency("MAD").status(PaymentStatus.SUCCESS).paymentMethod("PAYPAL").build();
        paymentRepository.save(payment);

        Payment found = paymentService.getPaymentByReservation(5L);

        assertNotNull(found);
        assertEquals("200", found.getClientId());
    }

    @Test
    @DisplayName("getPaymentByReservation : doit échouer si aucun paiement")
    void getPaymentByReservation_shouldThrowIfNotFound() {
        assertThrows(RuntimeException.class, () -> paymentService.getPaymentByReservation(999L));
    }

    // ==========================================
    // confirmPayment (webhook checkout.session.completed)
    // ==========================================

    @Test
    @DisplayName("confirmPayment : confirme la réservation, marque SUCCESS et publie la livraison")
    void confirmPayment_shouldConfirmAndPublishDelivery() {
        pendingPayment(1L, "cs_test_123");
        when(reservationClient.confirmReservation(1L)).thenReturn(reservation("CONFIRMED", "50.00", "DELIVERY"));
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "50.00", "DELIVERY"));

        OfferResponse offer = new OfferResponse();
        offer.setMerchantId("merchant-123");
        when(offerClient.getOfferById(100L)).thenReturn(offer);

        UserProfileResponse merchant = new UserProfileResponse();
        merchant.setAddress("12 rue du Commerce");
        merchant.setCity("Casablanca");
        merchant.setLatitude(33.5);
        merchant.setLongitude(-7.6);
        UserProfileResponse consumer = new UserProfileResponse();
        consumer.setAddress("3 avenue Client");
        consumer.setLatitude(33.6);
        consumer.setLongitude(-7.7);
        when(userClient.getUserById("merchant-123")).thenReturn(merchant);
        when(userClient.getUserById("consumer-123")).thenReturn(consumer);

        paymentService.confirmPayment("cs_test_123");

        assertEquals(PaymentStatus.SUCCESS, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
        verify(reservationClient, times(1)).confirmReservation(1L);

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(1)).convertAndSend(eq("delivery.exchange"), eq("delivery.routingKey"), eventCaptor.capture());
        @SuppressWarnings("unchecked")
        Map<String, Object> event = (Map<String, Object>) eventCaptor.getValue();
        assertEquals(1L, event.get("reservationId"));
        assertEquals("consumer-123", event.get("consumerId"));
        assertEquals("merchant-123", event.get("merchantId"));
        assertEquals("12 rue du Commerce, Casablanca", event.get("pickupAddress"));
        assertEquals("3 avenue Client, ", event.get("deliveryAddress"));
        assertEquals(33.5, event.get("pickupLatitude"));
        assertEquals(-7.7, event.get("deliveryLongitude"));
    }

    @Test
    @DisplayName("confirmPayment : adresses par défaut si les profils sont absents")
    void confirmPayment_shouldUseDefaultAddressesWhenProfilesMissing() {
        pendingPayment(1L, "cs_test_123");
        when(reservationClient.confirmReservation(1L)).thenReturn(reservation("CONFIRMED", "50.00", "DELIVERY"));
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "50.00", "DELIVERY"));
        OfferResponse offer = new OfferResponse();
        offer.setMerchantId("merchant-123");
        when(offerClient.getOfferById(100L)).thenReturn(offer);
        when(userClient.getUserById(anyString())).thenReturn(null);

        paymentService.confirmPayment("cs_test_123");

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq("delivery.exchange"), eq("delivery.routingKey"), eventCaptor.capture());
        @SuppressWarnings("unchecked")
        Map<String, Object> event = (Map<String, Object>) eventCaptor.getValue();
        assertEquals("Adresse commerçant non renseignée", event.get("pickupAddress"));
        assertEquals("Adresse client non renseignée", event.get("deliveryAddress"));
        assertNull(event.get("pickupLatitude"));
    }

    @Test
    @DisplayName("confirmPayment : retrait en magasin → aucune livraison à créer")
    void confirmPayment_shouldNotPublishDeliveryForPickup() {
        pendingPayment(1L, "cs_test_123");
        when(reservationClient.confirmReservation(1L)).thenReturn(reservation("CONFIRMED", "50.00", "PICKUP"));
        when(reservationClient.getReservationById(1L)).thenReturn(reservation("CONFIRMED", "50.00", "PICKUP"));

        paymentService.confirmPayment("cs_test_123");

        assertEquals(PaymentStatus.SUCCESS, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @DisplayName("confirmPayment : événement rejoué (déjà SUCCESS) → ignoré, aucune nouvelle confirmation")
    void confirmPayment_shouldBeIdempotent() {
        paymentRepository.save(Payment.builder()
                .reservationId(1L).clientId("consumer-123").amount(50.0).currency("MAD")
                .paymentMethod("CARD").status(PaymentStatus.SUCCESS).stripeSessionId("cs_test_123").build());

        paymentService.confirmPayment("cs_test_123");

        verify(reservationClient, never()).confirmReservation(anyLong());
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @DisplayName("confirmPayment : si la confirmation échoue, le paiement reste PENDING (Stripe réessaiera)")
    void confirmPayment_shouldKeepPendingWhenConfirmationFails() {
        pendingPayment(1L, "cs_test_123");
        when(reservationClient.confirmReservation(1L)).thenThrow(new RuntimeException("403 Forbidden"));

        assertThrows(RuntimeException.class, () -> paymentService.confirmPayment("cs_test_123"));

        assertEquals(PaymentStatus.PENDING, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("confirmPayment : réservation annulée entre-temps → paiement SUCCESS tracé pour remboursement, pas de livraison")
    void confirmPayment_shouldNotPublishWhenReservationNoLongerConfirmed() {
        pendingPayment(1L, "cs_test_123");
        when(reservationClient.confirmReservation(1L)).thenReturn(reservation("CANCELLED", "50.00", "DELIVERY"));

        paymentService.confirmPayment("cs_test_123");

        assertEquals(PaymentStatus.SUCCESS, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
        verify(reservationClient, never()).getReservationById(anyLong());
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @DisplayName("confirmPayment : une erreur pendant la préparation de la livraison ne remet pas en cause le paiement")
    void confirmPayment_shouldSurviveDeliveryPreparationError() {
        pendingPayment(1L, "cs_test_123");
        when(reservationClient.confirmReservation(1L)).thenReturn(reservation("CONFIRMED", "50.00", "DELIVERY"));
        when(reservationClient.getReservationById(1L)).thenThrow(new RuntimeException("reservation-service down"));

        assertDoesNotThrow(() -> paymentService.confirmPayment("cs_test_123"));

        assertEquals(PaymentStatus.SUCCESS, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("confirmPayment : session inconnue → rien ne se passe")
    void confirmPayment_shouldIgnoreUnknownSession() {
        paymentService.confirmPayment("cs_inconnue");

        verify(reservationClient, never()).confirmReservation(anyLong());
    }

    // ==========================================
    // handleExpiredSession (webhook checkout.session.expired)
    // ==========================================

    @Test
    @DisplayName("handleExpiredSession : annule la réservation et marque le paiement FAILED")
    void handleExpiredSession_shouldCancelReservation() {
        pendingPayment(1L, "cs_expired");

        paymentService.handleExpiredSession("cs_expired");

        verify(reservationClient, times(1)).cancelReservation(1L);
        assertEquals(PaymentStatus.FAILED, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("handleExpiredSession : réservation déjà annulée/terminée (400, 404) → paiement FAILED sans erreur")
    void handleExpiredSession_shouldTolerateAlreadyCancelled() {
        pendingPayment(1L, "cs_expired_400");
        pendingPayment(2L, "cs_expired_404");
        when(reservationClient.cancelReservation(1L)).thenThrow(feignWithStatus(400));
        when(reservationClient.cancelReservation(2L)).thenThrow(feignWithStatus(404));

        assertDoesNotThrow(() -> paymentService.handleExpiredSession("cs_expired_400"));
        assertDoesNotThrow(() -> paymentService.handleExpiredSession("cs_expired_404"));

        assertEquals(PaymentStatus.FAILED, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
        assertEquals(PaymentStatus.FAILED, paymentRepository.findByReservationId(2L).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("handleExpiredSession : erreur serveur (500) → remonte pour que Stripe réessaie, paiement reste PENDING")
    void handleExpiredSession_shouldRethrowServerErrors() {
        pendingPayment(1L, "cs_expired_500");
        when(reservationClient.cancelReservation(1L)).thenThrow(feignWithStatus(500));

        assertThrows(FeignException.class, () -> paymentService.handleExpiredSession("cs_expired_500"));

        assertEquals(PaymentStatus.PENDING, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("handleExpiredSession : un paiement déjà SUCCESS n'est jamais annulé")
    void handleExpiredSession_shouldNotTouchSuccessfulPayment() {
        paymentRepository.save(Payment.builder()
                .reservationId(1L).clientId("consumer-123").amount(50.0).currency("MAD")
                .paymentMethod("CARD").status(PaymentStatus.SUCCESS).stripeSessionId("cs_paid").build());

        paymentService.handleExpiredSession("cs_paid");

        verify(reservationClient, never()).cancelReservation(anyLong());
        assertEquals(PaymentStatus.SUCCESS, paymentRepository.findByReservationId(1L).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("handleExpiredSession : session inconnue → rien ne se passe")
    void handleExpiredSession_shouldIgnoreUnknownSession() {
        paymentService.handleExpiredSession("cs_inconnue");

        verify(reservationClient, never()).cancelReservation(anyLong());
        Optional<Payment> none = paymentRepository.findByReservationId(1L);
        assertTrue(none.isEmpty());
    }
}