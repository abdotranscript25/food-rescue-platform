package com.foodrescue.deliveryservice.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "drivers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Driver {

    @Id
    @Column(length = 36)
    private String id; // Même UUID que dans auth-service / user-service

    private String firstName;
    private String lastName;
    private String phone;

    private String vehicleType; // MOTO, VELO, etc.

    @Column(nullable = false)
    private boolean isAvailable;
}