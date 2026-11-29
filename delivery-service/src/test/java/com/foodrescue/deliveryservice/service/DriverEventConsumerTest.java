package com.foodrescue.deliveryservice.service;

import com.foodrescue.deliveryservice.dto.DriverSyncEvent;
import com.foodrescue.deliveryservice.model.Driver;
import com.foodrescue.deliveryservice.repository.DeliveryRepository;
import com.foodrescue.deliveryservice.repository.DriverRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DriverEventConsumerTest {

    @Mock
    private DriverRepository driverRepository;

    @Mock
    private DeliveryRepository deliveryRepository; // ⬅️ AJOUT : vérifie si le livreur a une course en cours

    @InjectMocks
    private DriverEventConsumer consumer;

    @Test
    void consumeDriverEvent_ShouldCreateNewDriver_WhenNotFound() {
        DriverSyncEvent event = new DriverSyncEvent("driver-123", "John", "Doe", "0600", "MOTO", true);
        when(driverRepository.findById("driver-123")).thenReturn(Optional.empty());

        consumer.consumeDriverEvent(event);

        ArgumentCaptor<Driver> captor = ArgumentCaptor.forClass(Driver.class);
        verify(driverRepository, times(1)).save(captor.capture());
        assertTrue(captor.getValue().isAvailable());
    }

    @Test
    void consumeDriverEvent_ShouldUpdateExistingDriver() {
        DriverSyncEvent event = new DriverSyncEvent("driver-123", "John", "Doe", "0600", "MOTO", true);
        Driver existingDriver = new Driver();
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(existingDriver));

        consumer.consumeDriverEvent(event);

        verify(driverRepository, times(1)).save(existingDriver);
    }

    @Test
    void consumeDriverEvent_ShouldKeepDriverBusy_WhenDeliveryInProgress() {
        DriverSyncEvent event = new DriverSyncEvent("driver-123", "John", "Doe", "0600", "MOTO", true);
        when(driverRepository.findById("driver-123")).thenReturn(Optional.empty());
        when(deliveryRepository.existsByDriverIdAndStatusIn(eq("driver-123"), any())).thenReturn(true);

        consumer.consumeDriverEvent(event);

        ArgumentCaptor<Driver> captor = ArgumentCaptor.forClass(Driver.class);
        verify(driverRepository).save(captor.capture());
        assertFalse(captor.getValue().isAvailable());
    }

    @Test
    void consumeDriverEvent_ShouldBeUnavailable_WhenDriverGoesOffline() {
        DriverSyncEvent event = new DriverSyncEvent("driver-123", "John", "Doe", "0600", "MOTO", false);
        when(driverRepository.findById("driver-123")).thenReturn(Optional.empty());

        consumer.consumeDriverEvent(event);

        ArgumentCaptor<Driver> captor = ArgumentCaptor.forClass(Driver.class);
        verify(driverRepository).save(captor.capture());
        assertFalse(captor.getValue().isAvailable());
    }

    @Test
    void consumeDriverEvent_ShouldBeUnavailable_WhenAvailabilityUnknown() {
        DriverSyncEvent event = new DriverSyncEvent("driver-123", "John", "Doe", "0600", "MOTO", null);
        when(driverRepository.findById("driver-123")).thenReturn(Optional.empty());

        consumer.consumeDriverEvent(event);

        ArgumentCaptor<Driver> captor = ArgumentCaptor.forClass(Driver.class);
        verify(driverRepository).save(captor.capture());
        assertFalse(captor.getValue().isAvailable());
    }
}