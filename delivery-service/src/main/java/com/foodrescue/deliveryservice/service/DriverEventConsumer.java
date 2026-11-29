package com.foodrescue.deliveryservice.service;

import com.foodrescue.deliveryservice.config.RabbitMQConfig;
import com.foodrescue.deliveryservice.dto.DriverSyncEvent;
import com.foodrescue.deliveryservice.model.DeliveryStatus; // ⬅️ AJOUT
import com.foodrescue.deliveryservice.model.Driver;
import com.foodrescue.deliveryservice.repository.DeliveryRepository; // ⬅️ AJOUT
import com.foodrescue.deliveryservice.repository.DriverRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.util.List; // ⬅️ AJOUT

@Service
@RequiredArgsConstructor
public class DriverEventConsumer {

    private final DriverRepository driverRepository;
    private final DeliveryRepository deliveryRepository; // ⬅️ AJOUT

    @RabbitListener(queues = RabbitMQConfig.DRIVER_QUEUE)
    public void consumeDriverEvent(DriverSyncEvent event) {
        System.out.println("🛵 Synchronisation du livreur reçue : " + event.getDriverId());

        // On cherche si le livreur existe déjà dans la base locale du delivery-service
        Driver driver = driverRepository.findById(event.getDriverId())
                .orElse(new Driver());

        // On met à jour ses informations
        driver.setId(event.getDriverId());
        driver.setFirstName(event.getFirstName());
        driver.setLastName(event.getLastName());
        driver.setPhone(event.getPhone());
        driver.setVehicleType(event.getVehicleType());

        // ⬇️ MODIFIÉ : un livreur en pleine course (ASSIGNED / PICKED_UP) reste indisponible, quelle que soit la valeur envoyée par son profil
        boolean busy = deliveryRepository.existsByDriverIdAndStatusIn(
                event.getDriverId(), List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP));
        driver.setAvailable(!busy && Boolean.TRUE.equals(event.getIsAvailable()));

        driverRepository.save(driver);
        System.out.println("✅ Livreur synchronisé. Disponibilité : " + driver.isAvailable());
    }
}