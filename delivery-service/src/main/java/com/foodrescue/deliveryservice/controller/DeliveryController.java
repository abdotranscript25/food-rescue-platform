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
        // ⬇️ MODIFIÉ : avant acceptation, le livreur ne voit qu'un aperçu : l'adresse exacte du client et son identifiant ne sont
        // communiqués qu'une fois la course acceptée (vie privée : n'importe quel livreur peut consulter cette liste)
        return deliveryService.getAvailableDeliveries().stream().map(this::toPreview).toList();
    }

    // ⬇️ AJOUT : aperçu d'une course non encore acceptée (zone approximative, ~1 km de précision)
    private Delivery toPreview(Delivery d) {
        return Delivery.builder()
                .id(d.getId())
                .reservationId(d.getReservationId())
                .status(d.getStatus())
                .pickupAddress(d.getPickupAddress())
                .pickupLatitude(d.getPickupLatitude())
                .pickupLongitude(d.getPickupLongitude())
                .deliveryAddress(approximateAddress(d.getDeliveryAddress()))
                .deliveryLatitude(roundCoordinate(d.getDeliveryLatitude()))
                .deliveryLongitude(roundCoordinate(d.getDeliveryLongitude()))
                .deliveryFee(d.getDeliveryFee())
                .build();
    }

    private static Double roundCoordinate(Double value) {
        return value == null ? null : Math.round(value * 100.0) / 100.0;
    }

    // Retire le numéro et la rue (deux premiers segments) : il reste le quartier, la ville, le pays
    private static String approximateAddress(String address) {
        if (address == null || address.isBlank()) {
            return "Adresse communiquée après acceptation de la course.";
        }
        String[] parts = address.split(",");
        if (parts.length <= 2) {
            return "Adresse communiquée après acceptation de la course.";
        }
        StringBuilder area = new StringBuilder();
        for (int i = 2; i < parts.length; i++) {
            if (area.length() > 0) {
                area.append(", ");
            }
            area.append(parts[i].trim());
        }
        return area.toString();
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