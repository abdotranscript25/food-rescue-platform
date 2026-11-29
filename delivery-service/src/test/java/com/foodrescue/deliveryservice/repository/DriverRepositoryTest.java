package com.foodrescue.deliveryservice.repository;

import com.foodrescue.deliveryservice.model.Driver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class DriverRepositoryTest {

    @Autowired
    private DriverRepository driverRepository;

    @BeforeEach
    void setUp() {
        driverRepository.deleteAll();
    }

    @Test
    void findByIsAvailableTrue_ShouldReturnOnlyAvailableDrivers() {
        Driver d1 = Driver.builder().id("1").isAvailable(true).build();
        Driver d2 = Driver.builder().id("2").isAvailable(false).build();
        driverRepository.save(d1);
        driverRepository.save(d2);

        List<Driver> available = driverRepository.findByIsAvailableTrue();
        assertEquals(1, available.size());
        assertEquals("1", available.get(0).getId());
    }
}