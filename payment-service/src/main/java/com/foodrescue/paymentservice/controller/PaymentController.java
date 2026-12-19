package com.foodrescue.paymentservice.controller;

import com.foodrescue.paymentservice.dto.PaymentDto;
import com.foodrescue.paymentservice.dto.PaymentRequest;
import com.foodrescue.paymentservice.model.Payment;
import com.foodrescue.paymentservice.security.JwtUtils;
import com.foodrescue.paymentservice.service.PaymentService;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.util.Map; // ⬅️ AJOUT

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final JwtUtils jwtUtils;

    // AJOUT STRIPE
    @Value("${stripe.api.webhook-secret}")
    private String stripeWebhookSecret;

    @PostMapping
    public ResponseEntity<?> processPayment(
            @RequestBody PaymentRequest request,
            Authentication authentication,
            @RequestHeader(value = "Authorization", required = false) String authHeader) { // ⬅️ MODIFIÉ : ResponseEntity<?> pour pouvoir renvoyer un message d'erreur
        try {
            String checkoutUrl = paymentService.processPayment(
                    request.getReservationId(),
                    extractCallerId(authHeader), // identité du jeton : le clientId du corps de requête n'est pas fiable
                    request.getAmount(),
                    request.getPaymentMethod(),
                    isAdmin(authentication)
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
                paymentService.confirmPayment(sessionId(event));
            } else if ("checkout.session.expired".equals(event.getType())) {
                // ⬇️ AJOUT : session de paiement abandonnée → la réservation est annulée et le stock remis en vente
                paymentService.handleExpiredSession(sessionId(event));
            }
            return ResponseEntity.ok("Webhook reçu");
        } catch (Exception e) {
            // ⬇️ MODIFIÉ : erreur de traitement → 500 pour que Stripe réessaie plus tard (le traitement est idempotent)
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur Webhook: " + e.getMessage());
        }
    }

    // La version d'API du message vient du compte Stripe. Si elle diffère de celle de la bibliothèque Java, getObject() est
    // vide : on lit alors le message quand même (sa signature est déjà vérifiée), car seul l'identifiant de session nous sert.
    private static String sessionId(Event event) throws EventDataObjectDeserializationException {
        EventDataObjectDeserializer data = event.getDataObjectDeserializer();
        StripeObject object = data.getObject().isPresent() ? data.getObject().get() : data.deserializeUnsafe();
        return ((Session) object).getId();
    }

    @GetMapping("/reservation/{reservationId}")
    public ResponseEntity<PaymentDto> getByReservation(
            @PathVariable Long reservationId,
            Authentication authentication,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        Payment payment;
        try {
            payment = paymentService.getPaymentByReservation(reservationId);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
        // Seul le client qui a payé (ou un admin) peut consulter le paiement (SCRUM-63)
        String callerId = extractCallerId(authHeader);
        if (!isAdmin(authentication) && (callerId == null || !callerId.equals(payment.getClientId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé : ce paiement ne vous concerne pas.");
        }
        return ResponseEntity.ok(mapToDto(payment));
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(granted -> "ROLE_ADMIN".equals(granted.getAuthority()));
    }

    private String extractCallerId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return jwtUtils.extractUserId(authHeader.substring(7));
        }
        return null;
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