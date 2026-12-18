package com.foodrescue.paymentservice.service;

import com.foodrescue.paymentservice.client.OfferClient;
import com.foodrescue.paymentservice.client.ReservationClient;
import com.foodrescue.paymentservice.client.UserClient;
import com.foodrescue.paymentservice.dto.OfferResponse;
import com.foodrescue.paymentservice.dto.ReservationDto;
import com.foodrescue.paymentservice.dto.UserProfileResponse;
import com.foodrescue.paymentservice.model.Payment;
import com.foodrescue.paymentservice.model.PaymentStatus;
import com.foodrescue.paymentservice.repository.PaymentRepository;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import feign.FeignException; // ⬅️ AJOUT
import lombok.extern.slf4j.Slf4j; // ⬅️ AJOUT
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value; // ⬅️ AJOUT
import org.springframework.http.HttpStatus; // ⬅️ AJOUT
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.math.BigDecimal; // ⬅️ AJOUT
import java.math.RoundingMode; // ⬅️ AJOUT
import java.time.Instant; // ⬅️ AJOUT
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j // ⬅️ AJOUT
@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final ReservationClient reservationClient;
    private final OfferClient offerClient; // ⬅️ AJOUT
    private final UserClient userClient;   // ⬅️ AJOUT
    private final RabbitTemplate rabbitTemplate;

    // ⬇️ AJOUT : adresse du frontend (par défaut : développement local, comportement inchangé)
    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    // ⬇️ AJOUT : durée de validité de la session Stripe (Stripe impose entre 30 minutes et 24 heures)
    private static final long CHECKOUT_SESSION_MINUTES = 35;

    // ⬇️ MISE A JOUR DU CONSTRUCTEUR
    public PaymentService(PaymentRepository paymentRepository,
                          ReservationClient reservationClient,
                          OfferClient offerClient,
                          UserClient userClient,
                          RabbitTemplate rabbitTemplate) {
        this.paymentRepository = paymentRepository;
        this.reservationClient = reservationClient;
        this.offerClient = offerClient;
        this.userClient = userClient;
        this.rabbitTemplate = rabbitTemplate;
    }

    // Retourne l'URL Stripe (String) au lieu de l'entité Payment
    public String processPayment(Long reservationId, String callerId, Double amount, String paymentMethod, boolean admin) {
        ReservationDto reservation; // ⬅️ MODIFIÉ (Plus de Object)

        try {
            reservation = reservationClient.getReservationById(reservationId);
        } catch (Exception e) {
            throw new RuntimeException("Erreur de communication avec le service de réservation : " + e.getMessage());
        }

        if (reservation == null) {
            throw new RuntimeException("Réservation introuvable, impossible d'effectuer le paiement.");
        }

        // ⬇️ AJOUT : contrôles côté serveur (on ne fait plus confiance au navigateur)
        // On ne paie que sa propre réservation (sauf admin). À vérifier avant tout : en cas d'échec Stripe, la réservation
        // est annulée, un tiers ne doit donc jamais arriver jusque-là (SCRUM-63).
        if (!admin && (callerId == null || !callerId.equals(reservation.getConsumerId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé : cette réservation ne vous appartient pas.");
        }
        String reservationStatus = reservation.getStatus();
        if (reservationStatus != null
                && !"PENDING".equalsIgnoreCase(reservationStatus)
                && !"CONFIRMED".equalsIgnoreCase(reservationStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette réservation ne peut plus être payée (statut : " + reservationStatus + ").");
        }

        if (paymentRepository.findByReservationId(reservationId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un paiement existe déjà pour cette réservation.");
        }

        // Le montant officiel est celui calculé par le reservation-service ; le montant envoyé par le navigateur est ignoré
        BigDecimal officialAmount = reservation.getTotalPrice();
        if (officialAmount == null || officialAmount.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Montant de la réservation invalide.");
        }
        if (amount != null && Math.abs(amount - officialAmount.doubleValue()) > 0.01) {
            log.warn("Montant reçu ({}) différent du montant officiel ({}) pour la réservation {} : le montant officiel est utilisé.",
                    amount, officialAmount, reservationId);
        }
        long unitAmount = officialAmount.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        String officialClientId = reservation.getConsumerId() != null ? reservation.getConsumerId() : callerId;
        // ----------------------------------

        try {
            // Création de la session Stripe
            SessionCreateParams params = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.PAYMENT)
                    .setSuccessUrl(frontendUrl + "/payment-success?session_id={CHECKOUT_SESSION_ID}") // ⬅️ MODIFIÉ : adresse configurable
                    .setCancelUrl(frontendUrl + "/payment-cancel") // ⬅️ MODIFIÉ : adresse configurable
                    .setExpiresAt(Instant.now().getEpochSecond() + CHECKOUT_SESSION_MINUTES * 60) // ⬅️ AJOUT : la session expire (événement checkout.session.expired)
                    .addLineItem(
                            SessionCreateParams.LineItem.builder()
                                    .setQuantity(1L)
                                    .setPriceData(
                                            SessionCreateParams.LineItem.PriceData.builder()
                                                    .setCurrency("mad") // Doit être en minuscules
                                                    .setUnitAmount(unitAmount) // ⬅️ MODIFIÉ : montant officiel en centimes (calcul exact, sans arrondi flottant)
                                                    .setProductData(
                                                            SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                                                    .setName("Réservation Food Rescue #" + reservationId)
                                                                    .build())
                                                    .build())
                                    .build())
                    .build();

            Session session = Session.create(params);

            // Sauvegarde en PENDING
            Payment payment = Payment.builder()
                    .reservationId(reservationId)
                    .clientId(officialClientId) // ⬅️ MODIFIÉ : client de la réservation
                    .amount(officialAmount.doubleValue()) // ⬅️ MODIFIÉ : montant officiel
                    .currency("MAD")
                    .paymentMethod(paymentMethod)
                    .status(PaymentStatus.PENDING)
                    .stripeSessionId(session.getId())
                    .build();

            paymentRepository.save(payment);

            return session.getUrl(); // On renvoie l'URL au frontend

        } catch (Exception e) {
            // ⬇️ AJOUT : compensation — sans session de paiement, on libère la réservation (le stock est remis en vente)
            try {
                reservationClient.cancelReservation(reservationId);
            } catch (Exception cancelError) {
                log.warn("Impossible d'annuler la réservation {} après l'échec de création de la session Stripe : {}",
                        reservationId, cancelError.getMessage());
            }
            throw new RuntimeException("Erreur lors de la création de la session Stripe : " + e.getMessage());
        }
    }

    public Payment getPaymentByReservation(Long reservationId) {
        return paymentRepository.findByReservationId(reservationId)
                .orElseThrow(() -> new RuntimeException("Aucun paiement trouvé pour cette réservation"));
    }

    // Méthode appelée par le Webhook
    public void confirmPayment(String stripeSessionId) {
        Optional<Payment> paymentOpt = paymentRepository.findByStripeSessionId(stripeSessionId);

        if (paymentOpt.isPresent()) {
            Payment payment = paymentOpt.get();

            // ⬇️ AJOUT : idempotence — Stripe peut renvoyer le même événement plusieurs fois (pas de double traitement ni de double livraison)
            if (payment.getStatus() == PaymentStatus.SUCCESS) {
                log.info("Paiement déjà traité pour la session {} : événement ignoré.", stripeSessionId);
                return;
            }

            // ⬇️ APPEL FEIGN VERS LE RESERVATION SERVICE
            // ⬇️ MODIFIÉ : la réservation est confirmée AVANT de marquer le paiement SUCCESS.
            // En cas d'échec, l'erreur remonte : le webhook répond 500 et Stripe réessaiera (la confirmation est idempotente).
            ReservationDto confirmedReservation = reservationClient.confirmReservation(payment.getReservationId());
            System.out.println("✅ Réservation " + payment.getReservationId() + " notifiée avec succès au reservation-service.");

            payment.setStatus(PaymentStatus.SUCCESS);
            paymentRepository.save(payment);

            // ⬇️ AJOUT : paiement reçu mais réservation annulée / expirée entre-temps → pas de livraison, remboursement à faire
            if (confirmedReservation != null && confirmedReservation.getStatus() != null
                    && !"CONFIRMED".equalsIgnoreCase(confirmedReservation.getStatus())) {
                log.error("⚠️ REMBOURSEMENT À EFFECTUER : la réservation {} est au statut {} alors que le paiement (session {}) a réussi.",
                        payment.getReservationId(), confirmedReservation.getStatus(), stripeSessionId);
                return;
            }

            // ⬇️ ACTION : ENVOYER L'ÉVÉNEMENT RABBITMQ POUR LE DELIVERY-SERVICE (ENRICHISSEMENT DES DONNÉES)
            try {
                // 1. Récupérer les infos de la réservation
                ReservationDto reservation = reservationClient.getReservationById(payment.getReservationId());

                // ⬇️ AJOUT : Si c'est un retrait en magasin, on ne crée pas de livraison
                if ("PICKUP".equalsIgnoreCase(reservation.getDeliveryType())) {
                    System.out.println("ℹ️ Réservation " + payment.getReservationId() + " : Retrait en magasin (Click & Collect). Pas de livraison à créer.");
                    return; // On arrête ici
                }
                // ----------------------------------

                // 2. Récupérer l'offre pour avoir l'ID du commerçant
                OfferResponse offer = offerClient.getOfferById(reservation.getOfferId());

                // 3. Récupérer les profils pour avoir les adresses
                UserProfileResponse merchantProfile = userClient.getUserById(offer.getMerchantId());
                UserProfileResponse consumerProfile = userClient.getUserById(reservation.getConsumerId());

                // 4. Construire l'événement avec les vraies données
                Map<String, Object> deliveryEvent = new HashMap<>();
                deliveryEvent.put("reservationId", payment.getReservationId());
                deliveryEvent.put("consumerId", reservation.getConsumerId());
                deliveryEvent.put("merchantId", offer.getMerchantId());

                // Construction des adresses complètes (si disponibles)
                String pickupAddr = (merchantProfile != null && merchantProfile.getAddress() != null)
                        ? merchantProfile.getAddress() + ", " + (merchantProfile.getCity() != null ? merchantProfile.getCity() : "")
                        : "Adresse commerçant non renseignée";

                String deliveryAddr = (consumerProfile != null && consumerProfile.getAddress() != null)
                        ? consumerProfile.getAddress() + ", " + (consumerProfile.getCity() != null ? consumerProfile.getCity() : "")
                        : "Adresse client non renseignée";

                deliveryEvent.put("pickupAddress", pickupAddr);
                deliveryEvent.put("deliveryAddress", deliveryAddr);

                // ⬇️ AJOUT POUR LA GÉOLOCALISATION
                deliveryEvent.put("pickupLatitude", merchantProfile != null ? merchantProfile.getLatitude() : null);
                deliveryEvent.put("pickupLongitude", merchantProfile != null ? merchantProfile.getLongitude() : null);
                deliveryEvent.put("deliveryLatitude", consumerProfile != null ? consumerProfile.getLatitude() : null);
                deliveryEvent.put("deliveryLongitude", consumerProfile != null ? consumerProfile.getLongitude() : null);
                // ------------------------------

                // Envoi vers l'exchange du delivery-service
                rabbitTemplate.convertAndSend("delivery.exchange", "delivery.routingKey", deliveryEvent);
                System.out.println("📦 Événement de livraison complet envoyé à RabbitMQ pour la réservation " + payment.getReservationId());
            } catch (Exception e) {
                System.err.println("❌ Erreur lors de la préparation de l'événement delivery-service : " + e.getMessage());
            }
        }
    }

    // ⬇️ AJOUT : appelée par le webhook quand une session Stripe expire sans paiement
    public void handleExpiredSession(String stripeSessionId) {
        Optional<Payment> paymentOpt = paymentRepository.findByStripeSessionId(stripeSessionId);
        if (paymentOpt.isEmpty()) {
            return;
        }

        Payment payment = paymentOpt.get();
        if (payment.getStatus() != PaymentStatus.PENDING) {
            // Déjà payé ou déjà traité : on ne touche à rien
            return;
        }

        // On annule la réservation AVANT de marquer le paiement FAILED : si le reservation-service est indisponible,
        // l'erreur remonte, Stripe réessaiera et le stock finira par être remis en vente.
        try {
            reservationClient.cancelReservation(payment.getReservationId());
            log.info("Session {} expirée : réservation {} annulée, stock remis en vente.", stripeSessionId, payment.getReservationId());
        } catch (FeignException e) {
            // 400 / 404 : réservation déjà annulée, terminée ou introuvable → rien d'autre à faire
            if (e.status() != 400 && e.status() != 404) {
                throw e;
            }
            log.info("Session {} expirée : la réservation {} n'était plus annulable (statut HTTP {}).",
                    stripeSessionId, payment.getReservationId(), e.status());
        }

        payment.setStatus(PaymentStatus.FAILED);
        paymentRepository.save(payment);
    }
}