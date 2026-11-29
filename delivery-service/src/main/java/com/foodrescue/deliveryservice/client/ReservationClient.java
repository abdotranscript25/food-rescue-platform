package com.foodrescue.deliveryservice.client;

import com.foodrescue.deliveryservice.dto.ReservationDto; // ⬅️ AJOUT
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping; // ⬅️ AJOUT
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;

// ⬇️ MODIFIÉ : Ajout de la configuration pour transmettre le Token JWT
@FeignClient(name = "reservation-service", configuration = FeignClientConfig.class)
public interface ReservationClient {

    @PutMapping("/api/reservations/{id}/complete")
    void completeReservation(@PathVariable("id") Long id);

    // ⬇️ AJOUT : permet de vérifier qu'une commande n'a pas été annulée avant qu'un livreur ne l'accepte
    @GetMapping("/api/reservations/{id}")
    ReservationDto getReservationById(@PathVariable("id") Long id);
}