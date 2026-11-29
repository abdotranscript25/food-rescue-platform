package com.foodrescue.reservationservice.scheduler;

import com.foodrescue.reservationservice.client.OfferClient;
import com.foodrescue.reservationservice.entity.Reservation;
import com.foodrescue.reservationservice.entity.ReservationStatus;
import com.foodrescue.reservationservice.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

// ⬇️ AJOUT : annule les réservations « en attente de paiement » jamais payées et remet leur stock en vente.
// Actif uniquement si reservation.payment.pending-enabled=true (sinon cette classe n'est même pas chargée).
@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "reservation.payment.pending-enabled", havingValue = "true")
public class PendingReservationCleanupJob {

    private final ReservationRepository reservationRepository;
    private final OfferClient offerClient;

    // Doit rester SUPÉRIEUR à la durée de vie de la session Stripe (35 min) pour ne jamais annuler un client en train de payer
    @Value("${reservation.payment.pending-timeout-minutes:40}")
    private long timeoutMinutes;

    @Scheduled(
            initialDelayString = "${reservation.payment.cleanup-initial-delay-ms:30000}",
            fixedDelayString = "${reservation.payment.cleanup-interval-ms:60000}")
    public void cancelUnpaidReservations() {
        LocalDateTime limit = LocalDateTime.now().minusMinutes(timeoutMinutes);
        List<Reservation> stale = reservationRepository.findByStatusAndReservationDateBefore(ReservationStatus.PENDING, limit);

        for (Reservation reservation : stale) {
            try {
                // 1. On « réserve » l'annulation de façon atomique (si le paiement vient d'être confirmé, on n'y touche pas)
                int updated = reservationRepository.updateStatusIfCurrent(
                        reservation.getId(), ReservationStatus.PENDING, ReservationStatus.CANCELLED, LocalDateTime.now());
                if (updated == 0) {
                    continue;
                }

                // 2. On remet le stock en vente
                try {
                    offerClient.incrementStock(reservation.getOfferId(), reservation.getQuantity());
                } catch (Exception e) {
                    // Stock non restitué : on remet la réservation en attente pour réessayer au prochain passage
                    reservationRepository.updateStatusIfCurrent(
                            reservation.getId(), ReservationStatus.CANCELLED, ReservationStatus.PENDING, null);
                    log.error("Stock non restitué pour la réservation impayée {} (nouvel essai au prochain passage) : {}",
                            reservation.getId(), e.getMessage());
                    continue;
                }

                log.info("Réservation impayée {} annulée automatiquement, stock remis en vente.", reservation.getId());
            } catch (Exception e) {
                log.error("Erreur lors de l'annulation automatique de la réservation {} : {}", reservation.getId(), e.getMessage());
            }
        }
    }
}