package com.foodrescue.reservationservice.repository;

import com.foodrescue.reservationservice.entity.Reservation;
import com.foodrescue.reservationservice.entity.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying; // ⬅️ AJOUT
import org.springframework.data.jpa.repository.Query; // ⬅️ AJOUT
import org.springframework.data.repository.query.Param; // ⬅️ AJOUT
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional; // ⬅️ AJOUT

import java.time.LocalDateTime; // ⬅️ AJOUT
import java.util.Collection; // ⬅️ AJOUT
import java.util.List;

@Repository
public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    List<Reservation> findByConsumerId(String consumerId); // 💡 String (UUID)

    List<Reservation> findByOfferId(Long offerId);

    List<Reservation> findByOfferIdIn(Collection<Long> offerIds); // ⬅️ AJOUT : réservations de plusieurs offres en une seule requête

    List<Reservation> findByStatus(ReservationStatus status);

    List<Reservation> findByConsumerIdAndStatus(String consumerId, ReservationStatus status);

    // ⬇️ AJOUT : réservations d'un statut créées avant une date (annulation automatique des réservations impayées)
    List<Reservation> findByStatusAndReservationDateBefore(ReservationStatus status, LocalDateTime date);

    // ⬇️ AJOUT : changement de statut ATOMIQUE « seulement si le statut actuel est celui attendu »
    // (évite qu'une confirmation de paiement et une annulation automatique s'écrasent mutuellement)
    @Modifying
    @Transactional
    @Query("UPDATE Reservation r SET r.status = :newStatus, r.cancelledAt = :cancelledAt " +
            "WHERE r.id = :id AND r.status = :expectedStatus")
    int updateStatusIfCurrent(@Param("id") Long id,
                              @Param("expectedStatus") ReservationStatus expectedStatus,
                              @Param("newStatus") ReservationStatus newStatus,
                              @Param("cancelledAt") LocalDateTime cancelledAt);
}