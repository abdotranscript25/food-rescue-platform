package com.foodrescue.reservationservice.controller;

import com.foodrescue.reservationservice.client.OfferClient;
import com.foodrescue.reservationservice.client.UserServiceClient;
import com.foodrescue.reservationservice.config.RabbitMQConfig;
import com.foodrescue.reservationservice.dto.*;
import com.foodrescue.reservationservice.entity.DeliveryType; // ⬅️ AJOUT
import com.foodrescue.reservationservice.entity.Reservation;
import com.foodrescue.reservationservice.entity.ReservationStatus;
import com.foodrescue.reservationservice.repository.ReservationRepository;
import com.foodrescue.reservationservice.security.JwtService;
import feign.FeignException; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j; // ⬅️ AJOUT : journaux à la place de System.out / System.err
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication; // ⬅️ AJOUT
import org.springframework.security.core.GrantedAuthority; // ⬅️ AJOUT
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode; // ⬅️ AJOUT
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j // ⬅️ AJOUT
@RestController
@RequestMapping("/api/reservations")
@RequiredArgsConstructor // ⬅️ Injection par constructeur
public class ReservationController {

    private final ReservationRepository reservationRepository;
    private final OfferClient offerClient;
    private final UserServiceClient userServiceClient;
    private final JwtService jwtService;
    private final RabbitTemplate rabbitTemplate;

    @Value("${MAIL_USERNAME}")
    private String mailUsername;

    // ⬇️ AJOUT : true = réservation « PENDING » jusqu'au paiement (voir application.yml) ; false = comportement actuel
    @Value("${reservation.payment.pending-enabled:false}")
    private boolean pendingPaymentEnabled;

    // ==========================================
    // LECTURE
    // ==========================================

    @GetMapping
    public List<ReservationDto> getAllReservations(Authentication authentication) {
        // ⬇️ AJOUT : la liste globale est réservée à l'administration et aux services internes
        if (!isPrivileged(authentication)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé.");
        }
        return reservationRepository.findAll().stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/user/{consumerId}")
    public List<ReservationEnrichedResponse> getReservationsByUser(
            @PathVariable String consumerId,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : un utilisateur ne peut consulter que ses propres réservations
        assertOwnerOrPrivileged(consumerId, authentication, authHeader);

        try {
            List<Reservation> reservations = reservationRepository.findByConsumerId(consumerId);
            if (reservations == null || reservations.isEmpty()) {
                return List.of();
            }

            Set<Long> offerIds = reservations.stream()
                    .map(Reservation::getOfferId)
                    .filter(id -> id != null)
                    .collect(Collectors.toSet());

            Map<Long, OfferResponse> offerMap = new HashMap<>();
            for (Long offerId : offerIds) {
                try {
                    OfferResponse offer = offerClient.getOfferById(offerId);
                    if (offer != null) {
                        offerMap.put(offerId, offer);
                    }
                } catch (Exception e) {
                    log.warn("Impossible de récupérer l'offre ID {} : {}", offerId, e.getMessage());
                }
            }

            // ⬇️ AJOUT : le profil du client est identique pour toutes ses réservations, on ne l'interroge qu'une fois
            UserProfileResponse consumerProfile = null;
            try {
                consumerProfile = userServiceClient.getUserById(consumerId);
            } catch (Exception e) {
                consumerProfile = null;
            }

            List<ReservationEnrichedResponse> enrichedList = new ArrayList<>();
            for (Reservation r : reservations) {
                ReservationEnrichedResponse dto = new ReservationEnrichedResponse();
                dto.setId(r.getId());
                dto.setQuantity(r.getQuantity());
                dto.setTotalPrice(r.getTotalPrice());
                dto.setStatus(r.getStatus());
                dto.setReservationDate(r.getReservationDate());
                dto.setCancelledAt(r.getCancelledAt());

                if (r.getOfferId() != null) {
                    dto.setOffer(offerMap.get(r.getOfferId()));
                }

                if (r.getConsumerId() != null) {
                    dto.setConsumer(consumerProfile); // ⬅️ MODIFIÉ : plus d'appel à user-service par réservation
                }

                enrichedList.add(dto);
            }

            return enrichedList;

        } catch (Exception e) {
            // ⬇️ MODIFIÉ : le détail technique n'est plus renvoyé au client, il est seulement journalisé
            log.error("Erreur lors de la récupération des réservations de l'utilisateur", e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Erreur lors de la récupération des réservations de l'utilisateur.");
        }
    }

    @GetMapping("/merchant/{merchantId}")
    public List<ReservationEnrichedResponse> getReservationsByMerchant(
            @PathVariable String merchantId,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : un marchand ne peut consulter que les réservations de ses propres offres
        assertOwnerOrPrivileged(merchantId, authentication, authHeader);

        try {
            List<OfferResponse> merchantOffers = offerClient.getOffersByMerchant(merchantId);
            if (merchantOffers == null || merchantOffers.isEmpty()) {
                return List.of();
            }

            Map<Long, OfferResponse> offerMap = merchantOffers.stream()
                    .collect(Collectors.toMap(OfferResponse::getId, o -> o));

            List<Long> offerIds = new ArrayList<>(offerMap.keySet());

            // ⬇️ MODIFIÉ : requête ciblée en base au lieu de findAll() + filtre en mémoire
            List<Reservation> reservations = reservationRepository.findByOfferIdIn(offerIds);

            // ⬇️ AJOUT : un même client peut avoir plusieurs réservations, on ne charge son profil qu'une fois
            Map<String, UserProfileResponse> consumerCache = new HashMap<>();

            List<ReservationEnrichedResponse> enrichedList = new ArrayList<>();
            for (Reservation r : reservations) {
                ReservationEnrichedResponse dto = new ReservationEnrichedResponse();
                dto.setId(r.getId());
                dto.setQuantity(r.getQuantity());
                dto.setTotalPrice(r.getTotalPrice());
                dto.setStatus(r.getStatus());
                dto.setReservationDate(r.getReservationDate());
                dto.setCancelledAt(r.getCancelledAt());
                dto.setOffer(offerMap.get(r.getOfferId()));

                if (r.getConsumerId() != null) {
                    if (!consumerCache.containsKey(r.getConsumerId())) {
                        UserProfileResponse userProfile = null;
                        try {
                            userProfile = userServiceClient.getUserById(r.getConsumerId());
                            // ⬇️ AJOUT : vie privée — le marchand n'a pas besoin de l'adresse ni de la position du domicile du client
                            if (userProfile != null) {
                                userProfile.setLatitude(null);
                                userProfile.setLongitude(null);
                                userProfile.setAddress(null);
                            }
                        } catch (Exception e) {
                            userProfile = null;
                        }
                        consumerCache.put(r.getConsumerId(), userProfile);
                    }
                    dto.setConsumer(consumerCache.get(r.getConsumerId()));
                }

                enrichedList.add(dto);
            }

            return enrichedList;

        } catch (Exception e) {
            // ⬇️ MODIFIÉ : le détail technique n'est plus renvoyé au client, il est seulement journalisé
            log.error("Erreur lors de la récupération des réservations du marchand", e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Erreur lors de la récupération des réservations du marchand.");
        }
    }

    @GetMapping("/status/{status}")
    public List<ReservationDto> getReservationsByStatus(
            @PathVariable ReservationStatus status,
            Authentication authentication // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : liste globale réservée à l'administration et aux services internes
        if (!isPrivileged(authentication)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé.");
        }
        return reservationRepository.findByStatus(status).stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/{id}")
    public ReservationDto getReservationById(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Réservation introuvable."));

        // Lecture réservée au client concerné, au marchand de l'offre, à l'administration et aux services internes (SCRUM-63)
        if (!isPrivileged(authentication) && !isOwner(reservation.getConsumerId(), authentication, authHeader)) {
            assertMerchantOfOffer(reservation, authentication, authHeader);
        }

        return mapToDto(reservation);
    }

    // ⬇️ AJOUT : Endpoint pour estimer les frais de livraison AVANT paiement
    @GetMapping("/estimate-delivery-fee")
    public BigDecimal estimateDeliveryFee(
            @RequestParam Long offerId,
            @RequestParam String consumerId,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : on ne peut estimer que pour soi-même (sinon fuite indirecte de la position d'un autre client)
        assertOwnerOrPrivileged(consumerId, authentication, authHeader);

        try {
            OfferResponse offer = offerClient.getOfferById(offerId);
            UserProfileResponse consumer = userServiceClient.getUserById(consumerId);
            return computeDeliveryFee(offer, consumer); // ⬅️ MODIFIÉ : calcul déplacé dans computeDeliveryFee (réutilisé à la création)
        } catch (Exception e) {
            log.warn("Estimation des frais de livraison impossible : {}", e.getMessage());
            return new BigDecimal("15.00"); // Fallback en cas d'erreur
        }
    }
    // ----------------------------------

    // ==========================================
    // CRÉATION & MODIFICATION
    // ==========================================

    @PostMapping
    public ReservationDto createReservation(
            @RequestBody ReservationDto reservationDto,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            Principal principal
    ) {
        if (reservationDto.getOfferId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'identifiant de l'offre est obligatoire.");
        }
        if (reservationDto.getQuantity() == null || reservationDto.getQuantity() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La quantité doit être supérieure à zéro.");
        }
        // ⬇️ AJOUT : plafond raisonnable (évite des quantités aberrantes envoyées à la main)
        if (reservationDto.getQuantity() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La quantité ne peut pas dépasser 100 par réservation.");
        }

        // ⬇️ AJOUT : l'utilisateur doit être authentifié (déjà imposé par SecurityConfig, double sécurité)
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentification requise.");
        }

        String userEmail = (principal != null) ? principal.getName() : mailUsername;
        String consumerId = null; // ⬅️ MODIFIÉ : l'identifiant envoyé dans le corps de la requête n'est jamais utilisé (non fiable)
        String recipientEmail = userEmail;

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                String token = authHeader.substring(7);
                String tokenUuid = jwtService.extractUserId(token);
                if (tokenUuid != null) {
                    consumerId = tokenUuid;
                }
            } catch (Exception ignored) {}
        }

        UserProfileResponse userProfile = null; // ⬅️ AJOUT : déclaré avant le try pour la vérification de localisation
        try {
            userProfile = userServiceClient.getUserByEmail(userEmail); // ⬅️ MODIFIÉ : assignation (au lieu d'une déclaration locale)
            if (userProfile != null) {
                if (userProfile.getId() != null) {
                    consumerId = userProfile.getId();
                }
                if (userProfile.getEmail() != null) {
                    recipientEmail = userProfile.getEmail();
                }
            }
        } catch (Exception e) {
            // ⬅️ MODIFIÉ : plus d'identifiant « default-uuid » ; l'identité est vérifiée juste après
            log.warn("Profil utilisateur introuvable par e-mail : {}", e.getMessage());
        }

        // ⬇️ AJOUT : sans identité fiable, on refuse (pas de réservation « fantôme »)
        if (consumerId == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Impossible d'identifier l'utilisateur pour le moment. Veuillez réessayer.");
        }

        // ⬇️ AJOUT : règle métier côté serveur — le client doit avoir enregistré sa localisation
        if (!hasLocation(userProfile)) {
            // Le profil retrouvé par e-mail peut être incomplet : on le relit par identifiant avant de refuser
            try {
                userProfile = userServiceClient.getUserById(consumerId);
            } catch (Exception e) {
                log.warn("Relecture du profil par identifiant impossible : {}", e.getMessage());
            }
        }
        if (userProfile == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Impossible de vérifier votre profil pour le moment. Veuillez réessayer.");
        }
        if (!hasLocation(userProfile)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Veuillez configurer votre adresse de livraison dans votre profil avant de commander (Menu 'Mon profil').");
        }
        // ----------------------------------

        OfferResponse offer;
        try {
            offer = offerClient.getOfferById(reservationDto.getOfferId());
        } catch (Exception e) {
            log.warn("Offre introuvable (id={}) : {}", reservationDto.getOfferId(), e.getMessage()); // ⬅️ MODIFIÉ : plus de détail technique renvoyé au client
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable.");
        }

        if (offer.getStatus() != null && !"AVAILABLE".equalsIgnoreCase(offer.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Impossible de réserver : cette offre n'est plus disponible.");
        }
        if (offer.getExpiresAt() != null && offer.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Impossible de réserver : cette offre a expiré.");
        }

        if (offer.getRemainingQuantity() == null || offer.getRemainingQuantity() < reservationDto.getQuantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Stock insuffisant. Disponible : " + offer.getRemainingQuantity());
        }

        // ⬇️ AJOUT : type de récupération et frais de livraison calculés côté serveur (0 pour un retrait en magasin)
        DeliveryType deliveryType = reservationDto.getDeliveryType() != null ? reservationDto.getDeliveryType() : DeliveryType.PICKUP;
        BigDecimal deliveryFee = (deliveryType == DeliveryType.DELIVERY)
                ? computeDeliveryFee(offer, userProfile)
                : BigDecimal.ZERO;
        // ----------------------------------

        try {
            offerClient.decrementStock(reservationDto.getOfferId(), reservationDto.getQuantity());
        } catch (FeignException e) {
            // ⬇️ AJOUT : le stock a été pris entre-temps par un autre client (409 de l'offer-service)
            if (e.status() == 409) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock insuffisant : ces portions viennent d'être réservées.");
            }
            throw e;
        }

        // ⬇️ MODIFIÉ : le total contient maintenant les frais de livraison (même montant que celui encaissé)
        BigDecimal totalPrice = offer.getDiscountedPrice()
                .multiply(BigDecimal.valueOf(reservationDto.getQuantity()))
                .add(deliveryFee);

        Reservation reservation = Reservation.builder()
                .offerId(reservationDto.getOfferId())
                .quantity(reservationDto.getQuantity())
                .consumerId(consumerId)
                .totalPrice(totalPrice)
                .status(pendingPaymentEnabled ? ReservationStatus.PENDING : ReservationStatus.CONFIRMED) // ⬅️ MODIFIÉ : PENDING tant que le paiement n'est pas validé (si activé)
                .deliveryType(deliveryType)
                .deliveryFee(deliveryFee) // ⬅️ AJOUT
                .reservationDate(LocalDateTime.now())
                .build();

        Reservation savedReservation;
        try {
            savedReservation = reservationRepository.save(reservation);
        } catch (RuntimeException e) {
            // ⬇️ AJOUT : compensation — si l'enregistrement échoue, on remet le stock décrémenté
            try {
                offerClient.incrementStock(reservationDto.getOfferId(), reservationDto.getQuantity());
            } catch (Exception ex) {
                log.error("Stock non restitué après échec d'enregistrement (offre {}) : {}", reservationDto.getOfferId(), ex.getMessage());
            }
            throw e;
        }

        // ⬇️ MODIFIÉ : si le paiement est obligatoire, l'événement « CREATED » est publié à la confirmation du paiement (voir /confirm)
        if (!pendingPaymentEnabled) {
            publishEvent(savedReservation, "CREATED",
                    "Nouvelle réservation confirmée pour " + savedReservation.getQuantity() + " portion(s).",
                    recipientEmail);
        }

        return mapToDto(savedReservation);
    }

    @PutMapping("/{id}/confirm")
    public ReservationDto confirmReservationPayment(@PathVariable Long id) {
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Réservation introuvable."));

        if (reservation.getStatus() == ReservationStatus.PENDING) {
            // ⬇️ AJOUT : passage atomique PENDING → CONFIRMED (évite le conflit avec l'annulation automatique des impayées)
            int updated = reservationRepository.updateStatusIfCurrent(
                    id, ReservationStatus.PENDING, ReservationStatus.CONFIRMED, null);
            reservation = reservationRepository.findById(id).orElse(reservation);
            if (updated == 1) {
                publishConfirmedEvent(reservation);
            }
        }

        if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
            // ⬇️ AJOUT : on ne « ressuscite » jamais une réservation annulée, terminée ou expirée
            // (son stock a déjà été remis en vente) : un remboursement est à prévoir côté paiement.
            log.warn("Confirmation ignorée : la réservation {} est au statut {} (remboursement éventuel à prévoir).",
                    id, reservation.getStatus());
            return mapToDto(reservation);
        }

        log.info("✅ Paiement Stripe validé pour la réservation : {}", id);

        return mapToDto(reservation);
    }

    @PutMapping("/{id}/cancel")
    public ReservationDto cancelReservation(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Réservation introuvable."));

        // ⬇️ AJOUT : seul le propriétaire (ou l'administration) peut annuler
        assertOwnerOrPrivileged(reservation.getConsumerId(), authentication, authHeader);

        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Réservation déjà annulée.");
        }

        // ⬇️ AJOUT : une réservation déjà retirée ou expirée ne peut plus être annulée (sinon le stock serait remis en vente à tort)
        if (reservation.getStatus() == ReservationStatus.COMPLETED || reservation.getStatus() == ReservationStatus.EXPIRED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Impossible d'annuler une réservation terminée ou expirée.");
        }

        if (reservation.getOfferId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "offerId introuvable.");
        }

        offerClient.incrementStock(reservation.getOfferId(), reservation.getQuantity());

        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setCancelledAt(LocalDateTime.now());
        Reservation updatedReservation = reservationRepository.save(reservation);

        String recipientEmail = mailUsername;
        try {
            if (updatedReservation.getConsumerId() != null) {
                UserProfileResponse userProfile = userServiceClient.getUserById(updatedReservation.getConsumerId());
                if (userProfile != null && userProfile.getEmail() != null) {
                    recipientEmail = userProfile.getEmail();
                }
            }
        } catch (Exception e) {
            log.warn("Impossible de récupérer l'email pour l'annulation : {}", e.getMessage());
        }

        publishEvent(updatedReservation, "CANCELLED",
                "La réservation a été annulée avec succès.", recipientEmail);

        return mapToDto(updatedReservation);
    }

    @PutMapping("/{id}/complete")
    public ReservationDto completeReservation(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Réservation introuvable."));

        // Clôture par l'administration, le marchand de l'offre, ou delivery-service (jeton système) : c'est lui qui vérifie
        // que la course est bien assignée au livreur. Un livreur ne peut donc pas clôturer directement (SCRUM-63)
        if (!isPrivileged(authentication)) {
            assertMerchantOfOffer(reservation, authentication, authHeader);
        }
        // ----------------------------------

        if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Seules les réservations CONFIRMED peuvent être marquées COMPLETED.");
        }

        reservation.setStatus(ReservationStatus.COMPLETED);
        Reservation updatedReservation = reservationRepository.save(reservation);

        String recipientEmail = mailUsername;
        try {
            if (updatedReservation.getConsumerId() != null) {
                UserProfileResponse userProfile = userServiceClient.getUserById(updatedReservation.getConsumerId());
                if (userProfile != null && userProfile.getEmail() != null) {
                    recipientEmail = userProfile.getEmail();
                }
            }
        } catch (Exception e) {
            log.warn("Impossible de récupérer l'email pour la complétion : {}", e.getMessage());
        }

        publishEvent(updatedReservation, "COMPLETED",
                "Réservation complétée. Merci d'avoir sauvé de la nourriture !", recipientEmail);

        return mapToDto(updatedReservation);
    }

    // ==========================================
    // SÉCURITÉ (⬇️ AJOUT : contrôle de propriété et de rôle)
    // ==========================================

    private boolean hasAuthority(Authentication authentication, String... authorities) {
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            for (String authority : authorities) {
                if (authority.equals(granted.getAuthority())) {
                    return true;
                }
            }
        }
        return false;
    }

    // Administration et services internes (ex. payment-service)
    private boolean isPrivileged(Authentication authentication) {
        return hasAuthority(authentication, "ROLE_ADMIN", "ROLE_SYSTEM");
    }

    // L'appelant est-il le propriétaire ? (identifiant du JWT d'abord, puis profil retrouvé par e-mail)
    private boolean isOwner(String ownerId, Authentication authentication, String authHeader) {
        if (ownerId == null || authentication == null) {
            return false;
        }

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                String tokenId = jwtService.extractUserId(authHeader.substring(7));
                if (ownerId.equals(tokenId)) {
                    return true;
                }
            } catch (Exception ignored) {}
        }

        try {
            UserProfileResponse profile = userServiceClient.getUserByEmail(authentication.getName());
            return profile != null && ownerId.equals(profile.getId());
        } catch (Exception e) {
            log.warn("Vérification de propriété impossible : {}", e.getMessage());
            return false;
        }
    }

    // L'appelant doit être le marchand qui a publié l'offre réservée
    private void assertMerchantOfOffer(Reservation reservation, Authentication authentication, String authHeader) {
        if (!hasAuthority(authentication, "ROLE_MERCHANT")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé.");
        }
        OfferResponse offer;
        try {
            offer = offerClient.getOfferById(reservation.getOfferId());
        } catch (Exception e) {
            log.warn("Impossible de vérifier l'offre de la réservation {} : {}", reservation.getId(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Impossible de vérifier l'offre pour le moment. Veuillez réessayer.");
        }
        if (offer == null || !isOwner(offer.getMerchantId(), authentication, authHeader)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette réservation ne concerne pas l'une de vos offres.");
        }
    }

    private void assertOwnerOrPrivileged(String ownerId, Authentication authentication, String authHeader) {
        if (isPrivileged(authentication) || isOwner(ownerId, authentication, authHeader)) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé : cette ressource ne vous appartient pas.");
    }

    // ==========================================
    // OUTILS (⬇️ AJOUT)
    // ==========================================

    private boolean hasLocation(UserProfileResponse profile) {
        return profile != null && profile.getLatitude() != null && profile.getLongitude() != null;
    }

    // Calcul des frais de livraison (même formule qu'avant, utilisée par l'estimation et par la création)
    private BigDecimal computeDeliveryFee(OfferResponse offer, UserProfileResponse consumer) {
        try {
            UserProfileResponse merchant = userServiceClient.getUserById(offer.getMerchantId());

            if (merchant.getLatitude() == null || merchant.getLongitude() == null
                    || consumer.getLatitude() == null || consumer.getLongitude() == null) {
                return new BigDecimal("15.00"); // Fallback si pas de coordonnées
            }

            double lat1 = merchant.getLatitude();
            double lon1 = merchant.getLongitude();
            double lat2 = consumer.getLatitude();
            double lon2 = consumer.getLongitude();

            final int R = 6371;
            double latDistance = Math.toRadians(lat2 - lat1);
            double lonDistance = Math.toRadians(lon2 - lon1);
            double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                    + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                    * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
            double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
            double distanceKm = R * c;

            double totalFee = 5.0 + (distanceKm * 2.50);
            if (totalFee < 10.0) totalFee = 10.0;

            return BigDecimal.valueOf(totalFee).setScale(2, RoundingMode.HALF_UP);
        } catch (Exception e) {
            log.warn("Calcul des frais de livraison impossible, valeur de repli utilisée : {}", e.getMessage());
            return new BigDecimal("15.00"); // Fallback en cas d'erreur
        }
    }

    // ==========================================
    // MAPPING & ÉVÉNEMENTS
    // ==========================================

    private ReservationDto mapToDto(Reservation reservation) {
        return ReservationDto.builder()
                .id(reservation.getId())
                .consumerId(reservation.getConsumerId())
                .offerId(reservation.getOfferId())
                .quantity(reservation.getQuantity())
                .totalPrice(reservation.getTotalPrice())
                .status(reservation.getStatus())
                .deliveryType(reservation.getDeliveryType())
                .deliveryFee(reservation.getDeliveryFee()) // ⬅️ AJOUT
                .reservationDate(reservation.getReservationDate())
                .cancelledAt(reservation.getCancelledAt())
                .build();
    }

    // ⬇️ AJOUT : événement « CREATED » publié au moment où le paiement confirme la réservation
    private void publishConfirmedEvent(Reservation reservation) {
        String recipientEmail = mailUsername;
        try {
            if (reservation.getConsumerId() != null) {
                UserProfileResponse userProfile = userServiceClient.getUserById(reservation.getConsumerId());
                if (userProfile != null && userProfile.getEmail() != null) {
                    recipientEmail = userProfile.getEmail();
                }
            }
        } catch (Exception e) {
            log.warn("Impossible de récupérer l'email pour la confirmation : {}", e.getMessage());
        }

        publishEvent(reservation, "CREATED",
                "Nouvelle réservation confirmée pour " + reservation.getQuantity() + " portion(s).", recipientEmail);
    }

    private void publishEvent(Reservation reservation, String status, String message, String recipientEmail) {
        try {
            ReservationEvent event = new ReservationEvent(
                    reservation.getId() != null ? reservation.getId().toString() : "",
                    reservation.getOfferId() != null ? reservation.getOfferId().toString() : "",
                    recipientEmail,
                    status,
                    message
            );
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.ROUTING_KEY, event);
        } catch (Exception e) {
            log.error("Échec de l'envoi de l'événement RabbitMQ : {}", e.getMessage());
        }
    }
}