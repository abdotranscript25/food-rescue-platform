package com.foodrescue.deliveryservice.service;

import com.foodrescue.deliveryservice.config.RabbitMQConfig;
import com.foodrescue.deliveryservice.dto.DeliveryEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DeliveryEventConsumer {

    private final DeliveryService deliveryService;

    // C'est ce @RabbitListener qui va "brancher" le service à la file d'attente !
    @RabbitListener(queues = RabbitMQConfig.QUEUE_NAME)
    public void consumeDeliveryEvent(DeliveryEvent event) {
        System.out.println("📥 Événement reçu de RabbitMQ pour la réservation : " + event.getReservationId());
        deliveryService.createDelivery(event);
    }
}