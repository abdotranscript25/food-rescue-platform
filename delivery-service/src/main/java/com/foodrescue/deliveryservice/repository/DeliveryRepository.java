package com.foodrescue.deliveryservice.repository;

import com.foodrescue.deliveryservice.model.Delivery;
import com.foodrescue.deliveryservice.model.DeliveryStatus;
import jakarta.persistence.LockModeType; // ⬅️ AJOUT
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock; // ⬅️ AJOUT
import org.springframework.stereotype.Repository;

import java.util.Collection; // ⬅️ AJOUT
import java.util.List;
import java.util.Optional;

@Repository
public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    List<Delivery> findByDriverId(String driverId);

    List<Delivery> findByStatus(DeliveryStatus status);

    Optional<Delivery> findByReservationId(Long reservationId);

    // ⬇️ AJOUT : lecture avec verrou (SELECT ... FOR UPDATE) : deux livreurs ne peuvent plus accepter la même course en même temps
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Delivery> findWithLockById(Long id);

    // ⬇️ AJOUT : un livreur est-il actuellement en course ?
    boolean existsByDriverIdAndStatusIn(String driverId, Collection<DeliveryStatus> statuses);
}