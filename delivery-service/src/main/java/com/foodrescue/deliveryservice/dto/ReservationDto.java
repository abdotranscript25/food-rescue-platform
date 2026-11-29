package com.foodrescue.deliveryservice.dto;

import lombok.Data;

// ⬇️ AJOUT : vue minimale d'une réservation (seul le statut nous intéresse ici)
@Data
public class ReservationDto {
    private Long id;
    private String status; // PENDING, CONFIRMED, CANCELLED, COMPLETED, EXPIRED
}