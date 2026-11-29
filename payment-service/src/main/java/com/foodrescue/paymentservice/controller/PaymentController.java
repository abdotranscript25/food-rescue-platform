package com.foodrescue.paymentservice.controller;

import com.foodrescue.paymentservice.dto.PaymentDto;
import com.foodrescue.paymentservice.dto.PaymentRequest;
import com.foodrescue.paymentservice.model.Payment;
import com.foodrescue.paymentservice.service.PaymentService;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.util.Map; // ⬅️ AJOUT

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    // AJOUT STRIPE
    @Value("${stripe.api.webhook-secret}")
    private String stripeWebhookSecret;

    @PostMapping
    public ResponseEntity<?> processPayment(@RequestBody PaymentRequest request) { // ⬅️ MODIFIÉ : ResponseEntity<?> pour pouvoir renvoyer un message d'erreur
        try {
            String checkoutUrl = paymentService.processPayment(
                    request.getReservationId(),
                    request.getClientId(),
                    request.getAmount(),
                    request.getPaymentMethod()
            );

            // Récupérer le paiement tout juste créé pour le renvoyer au frontend
            Payment payment = paymentService.getPaymentByReservation(request.getReservationId());
            PaymentDto dto = mapToDto(payment);
            dto.setCheckoutUrl(checkoutUrl); // Ajout de l'URL Stripe

            return ResponseEntity.ok(dto);
        } catch (ResponseStatusException e) {
            // ⬇️ AJOUT : refus métier (réservation non payable, déjà payée...) avec message lisible côté frontend
            return ResponseEntity.status(e.getStatusCode())
                    .body(Map.of("message", e.getReason() != null ? e.getReason() : "Paiement impossible."));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    // AJOUT STRIPE
    @PostMapping("/webhook")
    public ResponseEntity<String> handleStripeWebhook(
            @RequestBody String payload,
            @RequestHeader("Stripe-Signature") String sigHeader) {

        // ⬇️ MODIFIÉ : signature invalide → 400 (Stripe ne doit pas réessayer)
        Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, stripeWebhookSecret);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Erreur Webhook: " + e.getMessage());
        }

        try {
            if ("checkout.session.completed".equals(event.getType())) {
                Session session = (Session) event.getDataObjectDeserializer().getObject().get();
                paymentService.confirmPayment(session.getId());
            } else if ("checkout.session.expired".equals(event.getType())) {
                // ⬇️ AJOUT : session de paiement abandonnée → la réservation est annulée et le stock remis en vente
                Session session = (Session) event.getDataObjectDeserializer().getObject().get();
                paymentService.handleExpiredSession(session.getId());
            }
            return ResponseEntity.ok("Webhook reçu");
        } catch (Exception e) {
            // ⬇️ MODIFIÉ : erreur de traitement → 500 pour que Stripe réessaie plus tard (le traitement est idempotent)
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur Webhook: " + e.getMessage());
        }
    }

    @GetMapping("/reservation/{reservationId}")
    public ResponseEntity<PaymentDto> getByReservation(@PathVariable Long reservationId) {
        try {
            Payment payment = paymentService.getPaymentByReservation(reservationId);
            return ResponseEntity.ok(mapToDto(payment));
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    private PaymentDto mapToDto(Payment payment) {
        return PaymentDto.builder()
                .id(payment.getId())
                .reservationId(payment.getReservationId())
                .clientId(payment.getClientId())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .status(payment.getStatus())
                .paymentMethod(payment.getPaymentMethod())
                .createdAt(payment.getCreatedAt())
                .build();
    }
}