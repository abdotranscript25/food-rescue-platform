package com.foodrescue.paymentservice.client;

import com.foodrescue.paymentservice.dto.OfferResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "offer-service", configuration = FeignClientConfig.class)
public interface OfferClient {

    @GetMapping("/api/offers/{id}")
    OfferResponse getOfferById(@PathVariable("id") Long id);
}