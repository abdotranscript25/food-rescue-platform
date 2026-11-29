package com.foodrescue.deliveryservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "deliveries")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long reservationId;

    @Column(length = 36)
    private String consumerId; // UUID du client

    @Column(length = 36)
    private String merchantId; // UUID du commerçant

    @Column(length = 36)
    private String driverId; // UUID du livreur assigné

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryStatus status;

    // Adresses (pour plus de réalisme)
    private String pickupAddress;
    private String deliveryAddress;

    // ⬇️ AJOUT POUR LA GÉOLOCALISATION
    private Double pickupLatitude;
    private Double pickupLongitude;
    private Double deliveryLatitude;
    private Double deliveryLongitude;
    // ------------------------------

    // Finances
    @Column(precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    // Dates de suivi
    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    private LocalDateTime assignedAt;
    private LocalDateTime pickedUpAt;
    private LocalDateTime deliveredAt;
}