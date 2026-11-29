package com.foodrescue.paymentservice.client;

import com.foodrescue.paymentservice.dto.UserProfileResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "user-service", configuration = FeignClientConfig.class)
public interface UserClient {

    @GetMapping("/api/users/profiles/{id}")
    UserProfileResponse getUserById(@PathVariable("id") String id);
}