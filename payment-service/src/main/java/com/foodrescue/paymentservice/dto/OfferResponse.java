package com.foodrescue.paymentservice.dto;

import lombok.Data;

@Data
public class OfferResponse {
    private Long id;
    private String merchantId; // L'ID du commerçant
}