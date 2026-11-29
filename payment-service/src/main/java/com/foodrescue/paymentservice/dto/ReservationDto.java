package com.foodrescue.paymentservice.dto;

import lombok.Data;

import java.math.BigDecimal; // ⬅️ AJOUT

@Data
public class ReservationDto {
    private Long id;
    private String consumerId;
    private Long offerId;
    private String deliveryType; // ⬅️ AJOUT : On lit le type de livraison
    private BigDecimal totalPrice; // ⬅️ AJOUT : montant officiel calculé par le reservation-service (articles + livraison)
    private String status; // ⬅️ AJOUT : PENDING, CONFIRMED, CANCELLED...
    // autres champs ignorés pour l'exemple
}