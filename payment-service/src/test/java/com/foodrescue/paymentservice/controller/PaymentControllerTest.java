package com.foodrescue.paymentservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.paymentservice.client.OfferClient;
import com.foodrescue.paymentservice.client.ReservationClient;
import com.foodrescue.paymentservice.client.UserClient;
import com.foodrescue.paymentservice.dto.OfferResponse;
import com.foodrescue.paymentservice.dto.ReservationDto;
import com.foodrescue.paymentservice.dto.UserProfileResponse;
import com.foodrescue.paymentservice.model.Payment;
import com.foodrescue.paymentservice.model.PaymentStatus;
import com.foodrescue.paymentservice.repository.PaymentRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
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

import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ObjectMapper objectMapper;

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

    @Value("${jwt.secret}")
    private String jwtSecret;

    // Vrai jeton signé, comme ceux d'auth-service : l'identité et les rôles passent par le vrai filtre JWT
    private String bearer(String userId, String role) {
        return "Bearer " + Jwts.builder().subject(userId + "@test.com")
                .claim("userId", userId).claim("name", "Alice Test").claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret))).compact();
    }

    private String partialBearer(String userId) {
        return "Bearer " + Jwts.builder().subject(userId + "@test.com")
                .claim("userId", userId).claim("mfa_pending", true)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret))).compact();
    }

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        Mockito.reset(reservationClient, offerClient, userClient, rabbitTemplate);
    }

    private ReservationDto reservation(String status) {
        ReservationDto reservation = new ReservationDto();
        reservation.setId(10L);
        reservation.setConsumerId("consumer-123");
        reservation.setOfferId(100L);
        reservation.setStatus(status);
        reservation.setTotalPrice(new BigDecimal("150.00"));
        reservation.setDeliveryType("PICKUP");
        return reservation;
    }

    private Map<String, Object> paymentRequest(long reservationId) {
        Map<String, Object> request = new HashMap<>();
        request.put("reservationId", reservationId);
        request.put("clientId", "500");
        request.put("amount", 150.0);
        request.put("paymentMethod", "CREDIT_CARD");
        return request;
    }

    private Event stripeEvent(String type, String sessionId) {
        Session mockSession = mock(Session.class);
        when(mockSession.getId()).thenReturn(sessionId);

        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(deserializer.getObject()).thenReturn(Optional.of(mockSession));

        Event event = mock(Event.class);
        when(event.getType()).thenReturn(type);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        return event;
    }

    // ==========================================
    // POST /api/payments
    // ==========================================

    @Test
    @DisplayName("POST /api/payments : doit traiter le paiement")
    void processPayment_shouldReturnPayment() throws Exception {
        when(reservationClient.getReservationById(anyLong())).thenReturn(reservation("CONFIRMED"));

        try (MockedStatic<Session> mockedSession = mockStatic(Session.class)) {
            Session mockSession = mock(Session.class);
            when(mockSession.getId()).thenReturn("cs_test_mock123");
            when(mockSession.getUrl()).thenReturn("https://checkout.stripe.com/mock");
            mockedSession.when(() -> Session.create(any(SessionCreateParams.class))).thenReturn(mockSession);

            mockMvc.perform(post("/api/payments")
                        .header("Authorization", bearer("consumer-123", "ROLE_CONSUMER"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(paymentRequest(10L))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.amount").value(150.0))
                    .andExpect(jsonPath("$.clientId").value("consumer-123"))
                    .andExpect(jsonPath("$.checkoutUrl").value("https://checkout.stripe.com/mock"));
        }
    }

    @Test
    @DisplayName("POST /api/payments sans auth : doit échouer")
    void processPayment_shouldFailWithoutAuth() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("reservationId", 1L);

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("POST /api/payments : erreur Feign → 500")
    void processPayment_shouldReturn500IfFeignFails() throws Exception {
        when(reservationClient.getReservationById(anyLong())).thenThrow(new RuntimeException("Service down"));

        Map<String, Object> request = new HashMap<>();
        request.put("reservationId", 1L);

        mockMvc.perform(post("/api/payments")
                        .header("Authorization", bearer("consumer-123", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isInternalServerError());
    }

    @Test
    @DisplayName("POST /api/payments : réservation annulée → 409 avec message")
    void processPayment_shouldReturn409ForCancelledReservation() throws Exception {
        when(reservationClient.getReservationById(anyLong())).thenReturn(reservation("CANCELLED"));

        mockMvc.perform(post("/api/payments")
                        .header("Authorization", bearer("consumer-123", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(paymentRequest(10L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cette réservation ne peut plus être payée (statut : CANCELLED)."));
    }

    @Test
    @DisplayName("POST /api/payments : paiement déjà existant → 409 avec message")
    void processPayment_shouldReturn409ForDuplicatePayment() throws Exception {
        when(reservationClient.getReservationById(anyLong())).thenReturn(reservation("CONFIRMED"));
        paymentRepository.save(Payment.builder()
                .reservationId(10L).clientId("consumer-123").amount(150.0)
                .currency("MAD").status(PaymentStatus.PENDING).paymentMethod("CARD").stripeSessionId("cs_1").build());

        mockMvc.perform(post("/api/payments")
                        .header("Authorization", bearer("consumer-123", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(paymentRequest(10L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Un paiement existe déjà pour cette réservation."));
    }

    // ==========================================
    // GET /api/payments/reservation/{id}
    // ==========================================

    @Test
    @DisplayName("GET /api/payments/reservation/{id} : doit retourner le paiement")
    void getByReservation_shouldReturnPayment() throws Exception {
        Payment payment = Payment.builder()
                .reservationId(20L).clientId("consumer-123").amount(99.0)
                .currency("MAD").status(PaymentStatus.SUCCESS).paymentMethod("PAYPAL").build();
        paymentRepository.save(payment);

        mockMvc.perform(get("/api/payments/reservation/20").header("Authorization", bearer("consumer-123", "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value(20));
    }

    @Test
    @DisplayName("GET /api/payments/reservation/{id} : non trouvé → 404")
    void getByReservation_shouldReturn404IfNotFound() throws Exception {
        mockMvc.perform(get("/api/payments/reservation/999").header("Authorization", bearer("consumer-123", "ROLE_CONSUMER")))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // POST /api/payments/webhook (public : sécurisé par la signature Stripe)
    // ==========================================

    @Test
    @DisplayName("POST /api/payments/webhook : checkout.session.completed → paiement confirmé")
    void handleStripeWebhook_shouldProcessCompletedEvent() throws Exception {
        paymentRepository.save(Payment.builder()
                .reservationId(1L).clientId("consumer-123").amount(50.0)
                .currency("MAD").paymentMethod("CARD").status(PaymentStatus.PENDING)
                .stripeSessionId("cs_test_webhook_123").build());
        Event mockEvent = stripeEvent("checkout.session.completed", "cs_test_webhook_123");

        try (MockedStatic<Webhook> mockedWebhook = mockStatic(Webhook.class)) {
            mockedWebhook.when(() -> Webhook.constructEvent(anyString(), anyString(), anyString())).thenReturn(mockEvent);

            ReservationDto confirmed = reservation("CONFIRMED");
            confirmed.setId(1L);
            when(reservationClient.confirmReservation(1L)).thenReturn(confirmed);
            when(reservationClient.getReservationById(1L)).thenReturn(confirmed); // PICKUP : aucune livraison à créer

            mockMvc.perform(post("/api/payments/webhook")
                            .header("Stripe-Signature", "fake_signature")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"type\": \"checkout.session.completed\" }"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("Webhook reçu"));

            Payment updated = paymentRepository.findByReservationId(1L).get();
            assertEquals(PaymentStatus.SUCCESS, updated.getStatus());
        }
    }

    @Test
    @DisplayName("POST /api/payments/webhook : checkout.session.completed avec livraison → événement RabbitMQ")
    void handleStripeWebhook_shouldPublishDeliveryEvent() throws Exception {
        paymentRepository.save(Payment.builder()
                .reservationId(1L).clientId("consumer-123").amount(50.0)
                .currency("MAD").paymentMethod("CARD").status(PaymentStatus.PENDING)
                .stripeSessionId("cs_test_delivery").build());
        Event mockEvent = stripeEvent("checkout.session.completed", "cs_test_delivery");

        try (MockedStatic<Webhook> mockedWebhook = mockStatic(Webhook.class)) {
            mockedWebhook.when(() -> Webhook.constructEvent(anyString(), anyString(), anyString())).thenReturn(mockEvent);

            ReservationDto delivery = reservation("CONFIRMED");
            delivery.setId(1L);
            delivery.setDeliveryType("DELIVERY");
            when(reservationClient.confirmReservation(1L)).thenReturn(delivery);
            when(reservationClient.getReservationById(1L)).thenReturn(delivery);
            OfferResponse offer = new OfferResponse();
            offer.setMerchantId("merchant-123");
            when(offerClient.getOfferById(100L)).thenReturn(offer);
            when(userClient.getUserById(anyString())).thenReturn(new UserProfileResponse());

            mockMvc.perform(post("/api/payments/webhook")
                            .header("Stripe-Signature", "fake_signature")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk());

            verify(rabbitTemplate, times(1)).convertAndSend(eq("delivery.exchange"), eq("delivery.routingKey"), any(Object.class));
        }
    }

    @Test
    @DisplayName("POST /api/payments/webhook : checkout.session.expired → réservation annulée")
    void handleStripeWebhook_shouldProcessExpiredEvent() throws Exception {
        paymentRepository.save(Payment.builder()
                .reservationId(1L).clientId("consumer-123").amount(50.0)
                .currency("MAD").paymentMethod("CARD").status(PaymentStatus.PENDING)
                .stripeSessionId("cs_test_expired").build());
        Event mockEvent = stripeEvent("checkout.session.expired", "cs_test_expired");

        try (MockedStatic<Webhook> mockedWebhook = mockStatic(Webhook.class)) {
            mockedWebhook.when(() -> Webhook.constructEvent(anyString(), anyString(), anyString())).thenReturn(mockEvent);

            mockMvc.perform(post("/api/payments/webhook")
                            .header("Stripe-Signature", "fake_signature")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("Webhook reçu"));

            verify(reservationClient, times(1)).cancelReservation(1L);
            assertEquals(PaymentStatus.FAILED, paymentRepository.findByReservationId(1L).get().getStatus());
        }
    }

    @Test
    @DisplayName("POST /api/payments/webhook : autre type d'événement → accepté sans action")
    void handleStripeWebhook_shouldIgnoreOtherEvents() throws Exception {
        Event mockEvent = mock(Event.class);
        when(mockEvent.getType()).thenReturn("payment_intent.created");

        try (MockedStatic<Webhook> mockedWebhook = mockStatic(Webhook.class)) {
            mockedWebhook.when(() -> Webhook.constructEvent(anyString(), anyString(), anyString())).thenReturn(mockEvent);

            mockMvc.perform(post("/api/payments/webhook")
                            .header("Stripe-Signature", "fake_signature")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("Webhook reçu"));

            verify(reservationClient, never()).confirmReservation(anyLong());
        }
    }

    @Test
    @DisplayName("POST /api/payments/webhook : signature invalide → 400")
    void handleStripeWebhook_shouldReturn400OnInvalidSignature() throws Exception {
        try (MockedStatic<Webhook> mockedWebhook = mockStatic(Webhook.class)) {
            mockedWebhook.when(() -> Webhook.constructEvent(anyString(), anyString(), anyString()))
                    .thenThrow(new SignatureVerificationException("signature invalide", "fake_signature"));

            mockMvc.perform(post("/api/payments/webhook")
                            .header("Stripe-Signature", "fake_signature")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("POST /api/payments/webhook : erreur de traitement → 500 (Stripe réessaiera)")
    void handleStripeWebhook_shouldReturn500WhenProcessingFails() throws Exception {
        paymentRepository.save(Payment.builder()
                .reservationId(1L).clientId("consumer-123").amount(50.0)
                .currency("MAD").paymentMethod("CARD").status(PaymentStatus.PENDING)
                .stripeSessionId("cs_test_fail").build());
        Event mockEvent = stripeEvent("checkout.session.completed", "cs_test_fail");

        try (MockedStatic<Webhook> mockedWebhook = mockStatic(Webhook.class)) {
            mockedWebhook.when(() -> Webhook.constructEvent(anyString(), anyString(), anyString())).thenReturn(mockEvent);
            when(reservationClient.confirmReservation(1L)).thenThrow(new RuntimeException("reservation-service down"));

            mockMvc.perform(post("/api/payments/webhook")
                            .header("Stripe-Signature", "fake_signature")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isInternalServerError());

            assertEquals(PaymentStatus.PENDING, paymentRepository.findByReservationId(1L).get().getStatus());
        }
    }

    // ==========================================
    // Contrôle d'accès (SCRUM-63)
    // ==========================================

    @Test
    @DisplayName("POST /api/payments : payer la réservation d'un autre → 403, sans Stripe ni annulation")
    void processPayment_shouldRefuseOtherUsers() throws Exception {
        when(reservationClient.getReservationById(anyLong())).thenReturn(reservation("CONFIRMED"));

        // Le marchand passe le contrôle de reservation-service ; le clientId envoyé ne doit rien changer
        Map<String, Object> request = paymentRequest(10L);
        request.put("clientId", "consumer-123");
        mockMvc.perform(post("/api/payments")
                        .header("Authorization", bearer("merchant-9", "ROLE_MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(reservationClient, never()).cancelReservation(anyLong());
        assertEquals(0, paymentRepository.count());
    }

    @Test
    @DisplayName("GET paiement : autre client, livreur, jeton partiel, anonyme → 403 ; admin → 200")
    void getByReservation_shouldOnlyAllowOwnerOrAdmin() throws Exception {
        paymentRepository.save(Payment.builder()
                .reservationId(20L).clientId("consumer-123").amount(99.0)
                .currency("MAD").status(PaymentStatus.SUCCESS).paymentMethod("CARD").build());

        for (String token : List.of(bearer("consumer-999", "ROLE_CONSUMER"), bearer("consumer-123", "ROLE_DRIVER"),
                partialBearer("consumer-123"))) {
            mockMvc.perform(get("/api/payments/reservation/20").header("Authorization", token))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/payments/reservation/20")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/payments/reservation/20").header("Authorization", bearer("admin-1", "ROLE_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "client@test.com", roles = "CONSUMER")
    @DisplayName("Paiement : appelant non identifiable par un jeton → 403 en lecture comme en création")
    void payments_shouldRefuseUnidentifiedCaller() throws Exception {
        when(reservationClient.getReservationById(anyLong())).thenReturn(reservation("CONFIRMED"));
        paymentRepository.save(Payment.builder()
                .reservationId(20L).clientId("consumer-123").amount(99.0)
                .currency("MAD").status(PaymentStatus.SUCCESS).paymentMethod("CARD").build());

        mockMvc.perform(get("/api/payments/reservation/20")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/payments/reservation/20").header("Authorization", "Basic abc"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(paymentRequest(10L))))
                .andExpect(status().isForbidden());
        assertEquals(1, paymentRepository.count());
    }
}
