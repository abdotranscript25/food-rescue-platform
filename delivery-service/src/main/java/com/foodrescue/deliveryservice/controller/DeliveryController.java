package com.foodrescue.deliveryservice.controller;

import com.foodrescue.deliveryservice.model.Delivery;
import com.foodrescue.deliveryservice.model.DeliveryStatus;
import com.foodrescue.deliveryservice.security.JwtService;
import com.foodrescue.deliveryservice.service.DeliveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus; // ⬅️ AJOUT
import org.springframework.http.ResponseEntity; // ⬅️ AJOUT
import org.springframework.security.core.Authentication; // ⬅️ AJOUT
import org.springframework.security.core.GrantedAuthority; // ⬅️ AJOUT
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.util.List;

@RestController
@RequestMapping("/api/deliveries")
@RequiredArgsConstructor
public class DeliveryController {

    private final DeliveryService deliveryService;
    private final JwtService jwtService;

    // 1. Liste des courses en attente (PENDING) pour les livreurs
    @GetMapping("/available")
    public List<Delivery> getAvailableDeliveries() {
        return deliveryService.getAvailableDeliveries();
    }

    // 2. Les courses assignées au livreur connecté
    @GetMapping("/driver")
    public List<Delivery> getDriverDeliveries(@RequestHeader("Authorization") String authHeader) {
        String token = authHeader.substring(7);
        String driverId = jwtService.extractUserId(token);
        return deliveryService.getDriverDeliveries(driverId);
    }

    // 3. Le livreur accepte une course (Passe la livraison en ASSIGNED et le livreur en indisponible)
    @PostMapping("/{id}/accept")
    public Delivery acceptDelivery(@PathVariable Long id, @RequestHeader("Authorization") String authHeader) {
        String token = authHeader.substring(7);
        String driverId = jwtService.extractUserId(token);
        return deliveryService.acceptDelivery(id, driverId);
    }

    // 4. Le livreur met à jour le statut (PICKED_UP ou DELIVERED)
    @PutMapping("/{id}/status")
    public Delivery updateStatus(
            @PathVariable Long id,
            @RequestParam DeliveryStatus status,
            @RequestHeader("Authorization") String authHeader) { // ⬅️ AJOUT : identité du livreur connecté
        String token = authHeader.substring(7);
        String driverId = jwtService.extractUserId(token);
        return deliveryService.updateStatus(id, status, driverId);
    }

    // ⬇️ AJOUT : 5. Le client peut voir le statut de livraison de sa réservation
    @GetMapping("/reservation/{reservationId}")
    public ResponseEntity<Delivery> getDeliveryByReservationId(
            @PathVariable Long reservationId,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader) { // ⬅️ AJOUT
        return deliveryService.getDeliveryByReservationId(reservationId)
                .map(delivery -> {
                    // ⬇️ AJOUT : seuls le client, le marchand concernés (ou un admin) peuvent consulter cette livraison
                    assertCanView(delivery, authentication, authHeader);
                    return ResponseEntity.ok(delivery);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==========================================
    // SÉCURITÉ (⬇️ AJOUT)
    // ==========================================
    private void assertCanView(Delivery delivery, Authentication authentication, String authHeader) {
        if (authentication != null) {
            for (GrantedAuthority granted : authentication.getAuthorities()) {
                if ("ROLE_ADMIN".equals(granted.getAuthority())) {
                    return;
                }
            }
        }

        String callerId = null;
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                callerId = jwtService.extractUserId(authHeader.substring(7));
            } catch (Exception ignored) {}
        }

        boolean allowed = callerId != null
                && (callerId.equals(delivery.getConsumerId()) || callerId.equals(delivery.getMerchantId()));
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé : cette livraison ne vous concerne pas.");
        }
    }
}