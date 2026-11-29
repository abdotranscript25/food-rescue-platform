package com.foodrescue.deliveryservice.service;

import com.foodrescue.deliveryservice.dto.DeliveryEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DeliveryEventConsumerTest {

    @Mock
    private DeliveryService deliveryService;

    @InjectMocks
    private DeliveryEventConsumer consumer;

    @Test
    void consumeDeliveryEvent_ShouldCallService() {
        DeliveryEvent event = new DeliveryEvent();
        event.setReservationId(100L);

        consumer.consumeDeliveryEvent(event);

        verify(deliveryService).createDelivery(event);
    }
}