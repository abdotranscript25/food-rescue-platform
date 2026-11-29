package com.foodrescue.reservationservice.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "reservations")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "consumer_id", length = 36, nullable = false)
    private String consumerId; // 💡 String (UUID)

    @Column(nullable = false)
    private Long offerId;

    @Column(nullable = false)
    private Integer quantity;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    // ⬇️ AJOUT : Type de récupération
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private DeliveryType deliveryType = DeliveryType.PICKUP;
    // ----------------------------------

    // ⬇️ AJOUT : Frais de livraison inclus dans totalPrice (0 pour un retrait en magasin)
    // Colonne volontairement NULLABLE : les anciennes réservations n'ont pas cette valeur (ddl-auto=update ne casse rien)
    @Column(precision = 10, scale = 2)
    private BigDecimal deliveryFee;
    // ----------------------------------

    @Column(nullable = false)
    private LocalDateTime reservationDate;

    @Column
    private LocalDateTime cancelledAt;
}