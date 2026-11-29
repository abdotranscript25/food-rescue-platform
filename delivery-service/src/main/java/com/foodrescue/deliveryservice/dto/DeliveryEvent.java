package com.foodrescue.deliveryservice.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class DeliveryEvent implements Serializable {
    private Long reservationId;
    private String consumerId;
    private String merchantId;
    private String pickupAddress;   // Optionnel (si envoyé)
    private String deliveryAddress; // Optionnel (si envoyé)

    // ⬇️ AJOUT POUR LA GÉOLOCALISATION
    private Double pickupLatitude;
    private Double pickupLongitude;
    private Double deliveryLatitude;
    private Double deliveryLongitude;
    // ------------------------------
}