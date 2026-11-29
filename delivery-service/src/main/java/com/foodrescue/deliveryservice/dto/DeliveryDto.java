package com.foodrescue.deliveryservice.dto;

import com.foodrescue.deliveryservice.model.DeliveryStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeliveryDto {
    private Long id;
    private Long reservationId;
    private String consumerId;
    private String merchantId;
    private String driverId;
    private DeliveryStatus status;
    private String pickupAddress;
    private String deliveryAddress;

    // ⬇️ AJOUT POUR LA GÉOLOCALISATION
    private Double pickupLatitude;
    private Double pickupLongitude;
    private Double deliveryLatitude;
    private Double deliveryLongitude;
    // ------------------------------

    private BigDecimal deliveryFee;
    private LocalDateTime createdAt;
    private LocalDateTime assignedAt;
    private LocalDateTime pickedUpAt;
    private LocalDateTime deliveredAt;
}