package com.foodrescue.offerservice.service;

import com.foodrescue.offerservice.client.ProductClient;
import com.foodrescue.offerservice.entity.Offer;
import com.foodrescue.offerservice.entity.OfferStatus;
import com.foodrescue.offerservice.repository.OfferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
class OfferStockServiceTest {

    @Autowired
    private OfferStockService offerStockService;

    @Autowired
    private OfferRepository offerRepository;

    @MockitoBean
    private ProductClient productClient;

    @BeforeEach
    void setUp() {
        offerRepository.deleteAll();
    }

    private Offer offer(int quantity, int remaining, OfferStatus status) {
        return offerRepository.save(Offer.builder()
                .title("Panier")
                .merchantId("merchant-1")
                .productId(1L)
                .originalPrice(new BigDecimal("15.00"))
                .discountedPrice(new BigDecimal("5.00"))
                .quantity(quantity)
                .remainingQuantity(remaining)
                .availableFrom(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(1))
                .status(status)
                .build());
    }

    private HttpStatus statusOf(ResponseStatusException ex) {
        return HttpStatus.valueOf(ex.getStatusCode().value());
    }

    // ==========================================
    // decrement
    // ==========================================

    @Test
    @DisplayName("decrement : retire la quantité demandée")
    void decrement_shouldReduceStock() {
        Offer saved = offer(10, 10, OfferStatus.AVAILABLE);

        Offer result = offerStockService.decrement(saved.getId(), 4);

        assertEquals(6, result.getRemainingQuantity());
        assertEquals(OfferStatus.AVAILABLE, result.getStatus());
    }

    @Test
    @DisplayName("decrement : passe en SOLD_OUT quand le stock atteint 0")
    void decrement_shouldSetSoldOutAtZero() {
        Offer saved = offer(3, 3, OfferStatus.AVAILABLE);

        Offer result = offerStockService.decrement(saved.getId(), 3);

        assertEquals(0, result.getRemainingQuantity());
        assertEquals(OfferStatus.SOLD_OUT, result.getStatus());
    }

    @Test
    @DisplayName("decrement : 409 si le stock est insuffisant (rien n'est modifié)")
    void decrement_shouldConflictIfInsufficient() {
        Offer saved = offer(5, 2, OfferStatus.AVAILABLE);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> offerStockService.decrement(saved.getId(), 3));

        assertEquals(HttpStatus.CONFLICT, statusOf(ex));
        assertEquals(2, offerRepository.findById(saved.getId()).orElseThrow().getRemainingQuantity());
    }

    @Test
    @DisplayName("decrement : 409 si l'offre n'est plus AVAILABLE")
    void decrement_shouldConflictIfNotAvailable() {
        Offer saved = offer(5, 5, OfferStatus.CANCELLED);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> offerStockService.decrement(saved.getId(), 1));

        assertEquals(HttpStatus.CONFLICT, statusOf(ex));
    }

    @Test
    @DisplayName("decrement : 404 si l'offre n'existe pas")
    void decrement_shouldReturn404() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> offerStockService.decrement(9999L, 1));

        assertEquals(HttpStatus.NOT_FOUND, statusOf(ex));
    }

    @Test
    @DisplayName("decrement : 400 si la quantité est nulle, négative ou absente")
    void decrement_shouldRejectInvalidQuantity() {
        Offer saved = offer(5, 5, OfferStatus.AVAILABLE);

        assertEquals(HttpStatus.BAD_REQUEST, statusOf(assertThrows(ResponseStatusException.class,
                () -> offerStockService.decrement(saved.getId(), 0))));
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(assertThrows(ResponseStatusException.class,
                () -> offerStockService.decrement(saved.getId(), -2))));
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(assertThrows(ResponseStatusException.class,
                () -> offerStockService.decrement(saved.getId(), null))));
    }

    // ==========================================
    // increment
    // ==========================================

    @Test
    @DisplayName("increment : restitue la quantité")
    void increment_shouldRestoreStock() {
        Offer saved = offer(10, 4, OfferStatus.AVAILABLE);

        Offer result = offerStockService.increment(saved.getId(), 3);

        assertEquals(7, result.getRemainingQuantity());
    }

    @Test
    @DisplayName("increment : ne dépasse jamais la quantité initiale")
    void increment_shouldCapAtInitialQuantity() {
        Offer saved = offer(10, 9, OfferStatus.AVAILABLE);

        Offer result = offerStockService.increment(saved.getId(), 5);

        assertEquals(10, result.getRemainingQuantity());
    }

    @Test
    @DisplayName("increment : repasse une offre SOLD_OUT en AVAILABLE")
    void increment_shouldReopenSoldOutOffer() {
        Offer saved = offer(5, 0, OfferStatus.SOLD_OUT);

        Offer result = offerStockService.increment(saved.getId(), 2);

        assertEquals(2, result.getRemainingQuantity());
        assertEquals(OfferStatus.AVAILABLE, result.getStatus());
    }

    @Test
    @DisplayName("increment : 404 si l'offre n'existe pas")
    void increment_shouldReturn404() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> offerStockService.increment(9999L, 1));

        assertEquals(HttpStatus.NOT_FOUND, statusOf(ex));
    }

    @Test
    @DisplayName("increment : 400 si la quantité est invalide")
    void increment_shouldRejectInvalidQuantity() {
        Offer saved = offer(5, 1, OfferStatus.AVAILABLE);

        assertEquals(HttpStatus.BAD_REQUEST, statusOf(assertThrows(ResponseStatusException.class,
                () -> offerStockService.increment(saved.getId(), 0))));
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(assertThrows(ResponseStatusException.class,
                () -> offerStockService.increment(saved.getId(), null))));
    }
}