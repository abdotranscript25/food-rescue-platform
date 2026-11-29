package com.foodrescue.deliveryservice.repository;

import com.foodrescue.deliveryservice.model.Delivery;
import com.foodrescue.deliveryservice.model.DeliveryStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class DeliveryRepositoryTest {

    @Autowired
    private DeliveryRepository deliveryRepository;

    @BeforeEach
    void setUp() {
        deliveryRepository.deleteAll();
    }

    @Test
    void findByStatus_ShouldReturnPendingDeliveries() {
        Delivery d1 = Delivery.builder().reservationId(1L).status(DeliveryStatus.PENDING).build();
        Delivery d2 = Delivery.builder().reservationId(2L).status(DeliveryStatus.DELIVERED).build();
        deliveryRepository.save(d1);
        deliveryRepository.save(d2);

        List<Delivery> pending = deliveryRepository.findByStatus(DeliveryStatus.PENDING);
        assertEquals(1, pending.size());
        assertEquals(1L, pending.get(0).getReservationId());
    }

    @Test
    void findByDriverId_ShouldReturnDriverDeliveries() {
        // ⬇️ AJOUT DE .status(DeliveryStatus.PENDING) ICI
        Delivery d1 = Delivery.builder().reservationId(1L).driverId("driver-1").status(DeliveryStatus.PENDING).build();
        Delivery d2 = Delivery.builder().reservationId(2L).driverId("driver-2").status(DeliveryStatus.PENDING).build();
        deliveryRepository.save(d1);
        deliveryRepository.save(d2);

        List<Delivery> result = deliveryRepository.findByDriverId("driver-1");
        assertEquals(1, result.size());
    }

    @Test
    void findByReservationId_ShouldReturnDelivery() {
        Delivery d1 = Delivery.builder().reservationId(99L).status(DeliveryStatus.PENDING).build();
        deliveryRepository.save(d1);

        assertTrue(deliveryRepository.findByReservationId(99L).isPresent());
    }

    // Le verrou pessimiste (SELECT ... FOR UPDATE) exige une transaction en cours
    @Test
    @Transactional
    void findWithLockById_ShouldReturnDelivery() {
        Delivery saved = deliveryRepository.save(Delivery.builder().reservationId(7L).status(DeliveryStatus.PENDING).build());

        assertTrue(deliveryRepository.findWithLockById(saved.getId()).isPresent());
        assertFalse(deliveryRepository.findWithLockById(99999L).isPresent());
    }

    @Test
    void existsByDriverIdAndStatusIn_ShouldDetectBusyDriver() {
        deliveryRepository.save(Delivery.builder().reservationId(1L).driverId("driver-1").status(DeliveryStatus.ASSIGNED).build());
        deliveryRepository.save(Delivery.builder().reservationId(2L).driverId("driver-2").status(DeliveryStatus.DELIVERED).build());

        List<DeliveryStatus> inProgress = List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP);

        assertTrue(deliveryRepository.existsByDriverIdAndStatusIn("driver-1", inProgress));
        assertFalse(deliveryRepository.existsByDriverIdAndStatusIn("driver-2", inProgress));
        assertFalse(deliveryRepository.existsByDriverIdAndStatusIn("inconnu", inProgress));
    }
}