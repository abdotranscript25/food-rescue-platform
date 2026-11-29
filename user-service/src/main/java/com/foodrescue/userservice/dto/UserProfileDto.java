package com.foodrescue.userservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserProfileDto {
    private String id;
    private String firstName;
    private String lastName;
    private String email;
    private String phone;
    private String address;
    private String city;

    // ⬇️ AJOUT POUR LA GÉOLOCALISATION
    private Double latitude;
    private Double longitude;
    // ------------------------------

    private String role;

    // --- AJOUTS POUR LE RÔLE DRIVER ---
    private String vehicleType;
    private Boolean isAvailable;
    // ----------------------------------

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}