package com.foodrescue.deliveryservice.service;

import com.foodrescue.deliveryservice.client.ReservationClient;
import com.foodrescue.deliveryservice.dto.DeliveryEvent;
import com.foodrescue.deliveryservice.dto.ReservationDto; // ⬅️ AJOUT
import com.foodrescue.deliveryservice.model.Delivery;
import com.foodrescue.deliveryservice.model.DeliveryStatus;
import com.foodrescue.deliveryservice.model.Driver;
import com.foodrescue.deliveryservice.repository.DeliveryRepository;
import com.foodrescue.deliveryservice.repository.DriverRepository;
import feign.FeignException; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus; // ⬅️ AJOUT
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.math.BigDecimal;
import java.math.RoundingMode; // ⬅️ AJOUT
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class DeliveryService {

    private final DeliveryRepository deliveryRepository;
    private final DriverRepository driverRepository;
    private final ReservationClient reservationClient;

    // 1. Création automatique via RabbitMQ
    @Transactional
    public void createDelivery(DeliveryEvent event) {
        if (deliveryRepository.findByReservationId(event.getReservationId()).isPresent()) {
            return; // Déjà créée
        }

        // ⬇️ AJOUT : Calcul dynamique des frais de livraison
        BigDecimal deliveryFee = calculateDeliveryFee(
                event.getPickupLatitude(), event.getPickupLongitude(),
                event.getDeliveryLatitude(), event.getDeliveryLongitude()
        );

        Delivery delivery = Delivery.builder()
                .reservationId(event.getReservationId())
                .consumerId(event.getConsumerId())
                .merchantId(event.getMerchantId())
                .pickupAddress(event.getPickupAddress())
                .deliveryAddress(event.getDeliveryAddress())
                .pickupLatitude(event.getPickupLatitude())
                .pickupLongitude(event.getPickupLongitude())
                .deliveryLatitude(event.getDeliveryLatitude())
                .deliveryLongitude(event.getDeliveryLongitude())
                .status(DeliveryStatus.PENDING)
                .deliveryFee(deliveryFee) // ⬅️ MODIFIÉ : Plus de valeur fixe
                .build();

        deliveryRepository.save(delivery);
        System.out.println("✅ Nouvelle livraison PENDING créée pour la réservation " + event.getReservationId() + " | Frais : " + deliveryFee + " MAD");
    }

    // ⬇️ AJOUT : Méthode pour calculer les frais
    private BigDecimal calculateDeliveryFee(Double lat1, Double lon1, Double lat2, Double lon2) {
        // Si les coordonnées manquent (ex: anciens comptes), on met un prix par défaut de 15
        if (lat1 == null || lon1 == null || lat2 == null || lon2 == null) {
            return new BigDecimal("15.00");
        }

        double distanceKm = calculateDistance(lat1, lon1, lat2, lon2);

        // Règle tarifaire : 5 MAD de base + 2.50 MAD par km
        double baseFee = 5.0;
        double perKmRate = 2.50;

        double totalFee = baseFee + (distanceKm * perKmRate);

        // Prix minimum de 10 MAD
        if (totalFee < 10.0) totalFee = 10.0;

        // On arrondit à 2 chiffres après la virgule (ex: 12.34)
        return BigDecimal.valueOf(totalFee).setScale(2, RoundingMode.HALF_UP);
    }

    // ⬇️ AJOUT : Formule de Haversine pour calculer la distance en km
    private double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371; // Rayon de la Terre en km
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }

    // 2. Le livreur accepte une course
    // ⬇️ MODIFIÉ : noRollbackFor permet d'enregistrer l'annulation d'une course dont la commande a été annulée avant de refuser l'acceptation
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Delivery acceptDelivery(Long deliveryId, String driverId) {
        // ⬇️ MODIFIÉ : lecture avec verrou (deux livreurs ne peuvent plus prendre la même course) + erreurs lisibles (409 / 404 au lieu de 500)
        Delivery delivery = deliveryRepository.findWithLockById(deliveryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Livraison introuvable"));

        if (delivery.getStatus() != DeliveryStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette livraison a déjà été prise en charge.");
        }

        // ⬇️ AJOUT : on ne livre pas une commande annulée entre-temps
        ensureReservationStillActive(delivery);

        Driver driver = driverRepository.findById(driverId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Livreur introuvable"));

        if (!driver.isAvailable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vous avez déjà une course en cours.");
        }

        delivery.setDriverId(driverId);
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(LocalDateTime.now());

        driver.setAvailable(false);
        driverRepository.save(driver);

        return deliveryRepository.save(delivery);
    }

    // 3. Mise à jour du statut (PICKED_UP, DELIVERED)
    // ⬇️ MODIFIÉ : le livreur connecté est maintenant vérifié (driverId)
    @Transactional
    public Delivery updateStatus(Long deliveryId, DeliveryStatus newStatus, String driverId) {
        Delivery delivery = deliveryRepository.findWithLockById(deliveryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Livraison introuvable"));

        // ⬇️ AJOUT : seul le livreur assigné peut faire avancer la course
        if (delivery.getDriverId() == null || !delivery.getDriverId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette course ne vous est pas assignée.");
        }

        // ⬇️ AJOUT : seules les transitions ASSIGNED → PICKED_UP et PICKED_UP → DELIVERED sont autorisées
        boolean validTransition =
                (delivery.getStatus() == DeliveryStatus.ASSIGNED && newStatus == DeliveryStatus.PICKED_UP)
                        || (delivery.getStatus() == DeliveryStatus.PICKED_UP && newStatus == DeliveryStatus.DELIVERED);
        if (!validTransition) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Changement de statut impossible : " + delivery.getStatus() + " → " + newStatus);
        }
        // ----------------------------------

        delivery.setStatus(newStatus);

        if (newStatus == DeliveryStatus.PICKED_UP) {
            delivery.setPickedUpAt(LocalDateTime.now());
        } else if (newStatus == DeliveryStatus.DELIVERED) {
            delivery.setDeliveredAt(LocalDateTime.now());

            if (delivery.getDriverId() != null) {
                driverRepository.findById(delivery.getDriverId()).ifPresent(driver -> {
                    driver.setAvailable(true);
                    driverRepository.save(driver);
                });
            }

            try {
                reservationClient.completeReservation(delivery.getReservationId());
            } catch (Exception e) {
                System.err.println("Erreur lors de la complétion de la réservation : " + e.getMessage());
            }
        }

        return deliveryRepository.save(delivery);
    }

    // ⬇️ AJOUT : vérifie auprès du reservation-service que la commande est toujours active (CONFIRMED)
    private void ensureReservationStillActive(Delivery delivery) {
        String status;
        try {
            ReservationDto reservation = reservationClient.getReservationById(delivery.getReservationId());
            status = reservation != null ? reservation.getStatus() : null;
        } catch (FeignException e) {
            if (e.status() == 404) {
                status = "NOT_FOUND"; // la réservation n'existe plus
            } else {
                System.err.println("⚠️ Vérification de la réservation " + delivery.getReservationId() + " impossible : " + e.getMessage());
                return; // on ne bloque pas le livreur si le reservation-service est indisponible
            }
        } catch (Exception e) {
            System.err.println("⚠️ Vérification de la réservation " + delivery.getReservationId() + " impossible : " + e.getMessage());
            return;
        }

        if (status != null && !"CONFIRMED".equalsIgnoreCase(status)) {
            // La commande a été annulée : la course disparaît de la liste des courses disponibles
            delivery.setStatus(DeliveryStatus.CANCELLED);
            deliveryRepository.save(delivery);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette commande a été annulée : la course n'est plus disponible.");
        }
    }

    // 4. Récupérer les courses disponibles
    public List<Delivery> getAvailableDeliveries() {
        return deliveryRepository.findByStatus(DeliveryStatus.PENDING);
    }

    // 5. Récupérer les courses d'un livreur spécifique
    public List<Delivery> getDriverDeliveries(String driverId) {
        return deliveryRepository.findByDriverId(driverId);
    }

    // 6. Récupérer une livraison par l'ID de sa réservation (pour le client)
    public Optional<Delivery> getDeliveryByReservationId(Long reservationId) {
        return deliveryRepository.findByReservationId(reservationId);
    }
}