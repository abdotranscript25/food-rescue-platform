package com.foodrescue.deliveryservice.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class DriverSyncEvent {
    private String driverId;
    private String firstName;
    private String lastName;
    private String phone;
    private String vehicleType;
    private Boolean isAvailable;
}