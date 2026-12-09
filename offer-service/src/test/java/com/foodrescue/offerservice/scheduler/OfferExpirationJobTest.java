package com.foodrescue.offerservice.scheduler;

import com.foodrescue.offerservice.client.ProductClient;
import com.foodrescue.offerservice.entity.Offer;
import com.foodrescue.offerservice.entity.OfferStatus;
import com.foodrescue.offerservice.repository.OfferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

// L'exécution automatique est repoussée d'une heure : le test appelle lui-même le job
@SpringBootTest(properties = "offer.expiration.initial-delay-ms=3600000")
@ActiveProfiles("test")
class OfferExpirationJobTest {

    @Autowired
    private OfferExpirationJob job;

    @Autowired
    private OfferRepository offerRepository;

    @MockitoBean
    private ProductClient productClient;

    @BeforeEach
    void setUp() {
        offerRepository.deleteAll();
    }

    private Offer offer(OfferStatus status, LocalDateTime expiresAt) {
        return offerRepository.save(Offer.builder()
                .title("Panier").merchantId("merchant-1").productId(1L)
                .originalPrice(new BigDecimal("15.00")).discountedPrice(new BigDecimal("5.00"))
                .quantity(5).remainingQuantity(5)
                .availableFrom(LocalDateTime.now().minusDays(2))
                .expiresAt(expiresAt)
                .status(status)
                .build());
    }

    private OfferStatus statusOf(Offer offer) {
        return offerRepository.findById(offer.getId()).orElseThrow().getStatus();
    }

    @Test
    @DisplayName("Job : les offres en ligne dont la date limite est dépassée passent en EXPIRED")
    void job_shouldExpireOverdueOnlineOffers() {
        Offer available = offer(OfferStatus.AVAILABLE, LocalDateTime.now().minusHours(1));
        Offer published = offer(OfferStatus.PUBLISHED, LocalDateTime.now().minusMinutes(5));

        job.expireOffers();

        assertEquals(OfferStatus.EXPIRED, statusOf(available));
        assertEquals(OfferStatus.EXPIRED, statusOf(published));
    }

    @Test
    @DisplayName("Job : une offre encore valable n'est pas touchée")
    void job_shouldKeepValidOffers() {
        Offer valid = offer(OfferStatus.AVAILABLE, LocalDateTime.now().plusHours(3));

        job.expireOffers();

        assertEquals(OfferStatus.AVAILABLE, statusOf(valid));
    }

    @Test
    @DisplayName("Job : brouillons, offres épuisées ou annulées gardent leur statut")
    void job_shouldNotTouchOtherStatuses() {
        Offer draft = offer(OfferStatus.DRAFT, LocalDateTime.now().minusHours(1));
        Offer soldOut = offer(OfferStatus.SOLD_OUT, LocalDateTime.now().minusHours(1));
        Offer cancelled = offer(OfferStatus.CANCELLED, LocalDateTime.now().minusHours(1));

        job.expireOffers();

        assertEquals(OfferStatus.DRAFT, statusOf(draft));
        assertEquals(OfferStatus.SOLD_OUT, statusOf(soldOut));
        assertEquals(OfferStatus.CANCELLED, statusOf(cancelled));
    }

    @Test
    @DisplayName("Job : rien à faire quand aucune offre n'est expirée (pas d'erreur)")
    void job_shouldDoNothingWhenNothingExpired() {
        job.expireOffers();

        assertEquals(0, offerRepository.count());
    }
}