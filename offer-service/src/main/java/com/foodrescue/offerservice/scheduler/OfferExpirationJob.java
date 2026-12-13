package com.foodrescue.offerservice.scheduler;

import com.foodrescue.offerservice.repository.OfferRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

// Les offres dont la date limite est dépassée passent automatiquement en EXPIRED : elles disparaissent des listes
// « disponibles » et du tableau de bord du marchand sans qu'il ait à intervenir.
@Component
@ConditionalOnProperty(name = "offer.expiration.enabled", havingValue = "true", matchIfMissing = true)
public class OfferExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(OfferExpirationJob.class);

    private final OfferRepository offerRepository;

    public OfferExpirationJob(OfferRepository offerRepository) {
        this.offerRepository = offerRepository;
    }

    @Scheduled(fixedDelayString = "${offer.expiration.interval-ms:60000}",
            initialDelayString = "${offer.expiration.initial-delay-ms:30000}")
    public void expireOffers() {
        try {
            int expired = offerRepository.expireOffers(LocalDateTime.now());
            if (expired > 0) {
                log.info("{} offre(s) expirée(s) automatiquement.", expired);
            }
        } catch (Exception e) {
            // Un échec ponctuel (base indisponible...) ne doit pas arrêter la planification : nouvel essai au prochain passage
            log.error("Expiration automatique des offres impossible : {}", e.getMessage());
        }
    }
}