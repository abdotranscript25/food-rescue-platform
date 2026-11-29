package com.foodrescue.authservice.dto;

import com.foodrescue.authservice.entity.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RegisterRequest {
    private String firstName;
    private String lastName;
    private String email;
    private String password;
    private Role role;
    private String phone;
    private String address;
    private String city;

    // ⬇️ AJOUT POUR LE LIVREUR ⬇️
    private String vehicleType;
}