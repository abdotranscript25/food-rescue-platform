package com.foodrescue.paymentservice.client;

import com.foodrescue.paymentservice.dto.ReservationDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;

@FeignClient(name = "reservation-service", configuration = FeignClientConfig.class)
public interface ReservationClient {

    @GetMapping("/api/reservations/{id}")
    ReservationDto getReservationById(@PathVariable("id") Long id);

    @PutMapping("/api/reservations/{id}/confirm")
    ReservationDto confirmReservation(@PathVariable("id") Long id); // ⬅️ MODIFIÉ : renvoie la réservation (au lieu de void) pour vérifier son statut

    // ⬇️ AJOUT : annulation (paiement expiré ou impossible) → le stock est remis en vente par le reservation-service
    @PutMapping("/api/reservations/{id}/cancel")
    ReservationDto cancelReservation(@PathVariable("id") Long id);
}