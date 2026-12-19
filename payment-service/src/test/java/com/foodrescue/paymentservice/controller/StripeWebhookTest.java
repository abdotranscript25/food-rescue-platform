package com.foodrescue.paymentservice.controller;

import com.foodrescue.paymentservice.service.PaymentService;
import com.stripe.Stripe;
import com.stripe.net.Webhook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Messages Stripe réellement signés, lus par la vraie bibliothèque Stripe (aucun objet Stripe simulé) (SCRUM-58)
@SpringBootTest(properties = "stripe.api.webhook-secret=" + StripeWebhookTest.SECRET)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StripeWebhookTest {

    static final String SECRET = "secret-de-test";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    private ResultActions send(String type, String apiVersion, String secret) throws Exception {
        String payload = new ClassPathResource("stripe/checkout-session.json").getContentAsString(StandardCharsets.UTF_8)
                .replace("__TYPE__", type).replace("__API_VERSION__", apiVersion);
        long now = System.currentTimeMillis() / 1000;
        String signature = Webhook.Util.computeHmacSha256(secret, now + "." + payload);
        return mockMvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", "t=" + now + ",v1=" + signature).content(payload));
    }

    // La version vient du compte Stripe : elle n'est pas forcément celle de la bibliothèque Java
    @ParameterizedTest
    @ValueSource(strings = {Stripe.API_VERSION, "2025-03-31.basil", "2024-06-20", "2027-03-31.future"})
    @DisplayName("Paiement reçu : confirmé quelle que soit la version d'API du compte Stripe")
    void shouldConfirmPaymentForAnyApiVersion(String apiVersion) throws Exception {
        send("checkout.session.completed", apiVersion, SECRET).andExpect(status().isOk());
        verify(paymentService).confirmPayment("cs_test_real123");
    }

    @Test
    @DisplayName("Session expirée : traitée même avec une autre version d'API")
    void shouldHandleExpiredSession() throws Exception {
        send("checkout.session.expired", "2024-06-20", SECRET).andExpect(status().isOk());
        verify(paymentService).handleExpiredSession("cs_test_real123");
    }

    @Test
    @DisplayName("Message signé avec un autre secret : refusé (400), aucun paiement confirmé")
    void shouldRefuseForgedMessage() throws Exception {
        send("checkout.session.completed", Stripe.API_VERSION, "autre-secret").andExpect(status().isBadRequest());
        verify(paymentService, never()).confirmPayment(any());
    }
}
