package com.foodrescue.offerservice.service;

import com.foodrescue.offerservice.entity.Offer;
import com.foodrescue.offerservice.entity.OfferStatus;
import com.foodrescue.offerservice.repository.OfferRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// ⬇️ AJOUT : mises à jour de stock protégées par un verrou de ligne.
// La logique est celle de l'ancien OfferController (decrement / increment), exécutée dans une transaction
// qui verrouille l'offre : deux réservations simultanées ne peuvent plus prendre le même dernier panier.
@Service
@RequiredArgsConstructor
public class OfferStockService {

    private final OfferRepository offerRepository;

    @Transactional
    public Offer decrement(Long id, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La quantité doit être > 0.");
        }

        Offer offer = offerRepository.findWithLockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));

        if (offer.getStatus() != OfferStatus.AVAILABLE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Offre non disponible.");
        }
        if (offer.getRemainingQuantity() < quantity) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock insuffisant. Disponible : " + offer.getRemainingQuantity());
        }
        offer.setRemainingQuantity(offer.getRemainingQuantity() - quantity);
        if (offer.getRemainingQuantity() == 0) offer.setStatus(OfferStatus.SOLD_OUT);

        return offerRepository.save(offer);
    }

    @Transactional
    public Offer increment(Long id, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La quantité doit être > 0.");
        }

        Offer offer = offerRepository.findWithLockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));

        int newRemaining = offer.getRemainingQuantity() + quantity;
        if (newRemaining > offer.getQuantity()) newRemaining = offer.getQuantity();

        offer.setRemainingQuantity(newRemaining);
        if (newRemaining > 0 && offer.getStatus() == OfferStatus.SOLD_OUT) {
            offer.setStatus(OfferStatus.AVAILABLE);
        }
        return offerRepository.save(offer);
    }
}