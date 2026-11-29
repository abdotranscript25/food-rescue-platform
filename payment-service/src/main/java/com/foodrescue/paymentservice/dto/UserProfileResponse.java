package com.foodrescue.paymentservice.dto;

import lombok.Data;

@Data
public class UserProfileResponse {
    private String id;
    private String firstName;
    private String lastName;
    private String address;
    private String city;

    // ⬇️ AJOUT POUR LA GÉOLOCALISATION
    private Double latitude;
    private Double longitude;
    // ------------------------------
}