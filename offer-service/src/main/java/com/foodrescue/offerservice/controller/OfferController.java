package com.foodrescue.offerservice.controller;

import com.foodrescue.offerservice.client.ProductClient;
import com.foodrescue.offerservice.dto.OfferDto;
import com.foodrescue.offerservice.dto.ProductResponseDto;
import com.foodrescue.offerservice.entity.Offer;
import com.foodrescue.offerservice.entity.OfferStatus;
import com.foodrescue.offerservice.repository.OfferRepository;
import com.foodrescue.offerservice.security.JwtService;
import com.foodrescue.offerservice.service.OfferStockService; // ⬅️ AJOUT
import com.foodrescue.offerservice.util.InputRules; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication; // ⬅️ AJOUT
import org.springframework.security.core.GrantedAuthority; // ⬅️ AJOUT
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/offers")
@RequiredArgsConstructor // ⬅️ AJOUT
public class OfferController {

    private final OfferRepository offerRepository; // ⬅️ Injection par constructeur
    private final ProductClient productClient;
    private final JwtService jwtService;
    private final OfferStockService offerStockService; // ⬅️ AJOUT : mises à jour de stock atomiques

    private Offer enrichOfferWithProduct(Offer offer) {
        if (offer.getProductId() != null) {
            try {
                ProductResponseDto product = productClient.getProductById(offer.getProductId());
                offer.setProduct(product);
                if (product != null && product.getImageUrl() != null) {
                    offer.setImageUrl(product.getImageUrl());
                }
            } catch (Exception e) {
                // Gérer le cas échéant
            }
        }
        return offer;
    }

    // ==========================================
    // LECTURE
    // ==========================================

    @GetMapping
    public List<OfferDto> getAllOffers() {
        return offerRepository.findAll().stream()
                .map(this::enrichOfferWithProduct)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/available")
    public List<OfferDto> getAvailableOffers() {
        return offerRepository.findByStatusAndRemainingQuantityGreaterThan(
                        OfferStatus.AVAILABLE, 0).stream()
                .map(this::enrichOfferWithProduct)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/status/{status}")
    public List<OfferDto> getOffersByStatus(@PathVariable OfferStatus status) {
        return offerRepository.findByStatus(status).stream()
                .map(this::enrichOfferWithProduct)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/merchant/{merchantId}")
    public List<OfferDto> getOffersByMerchant(@PathVariable String merchantId) {
        return offerRepository.findByMerchantId(merchantId).stream()
                .map(this::enrichOfferWithProduct)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/my-offers")
    public List<OfferDto> getMyOffers(@RequestHeader("Authorization") String authHeader) {
        try {
            String token = authHeader.substring(7);
            String merchantUuid = jwtService.extractUserId(token);
            if (merchantUuid == null) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "UUID introuvable dans le token.");
            }
            return offerRepository.findByMerchantId(merchantUuid).stream()
                    .map(this::enrichOfferWithProduct)
                    .map(this::mapToDto)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Impossible d'identifier le marchand connecté : " + e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public OfferDto getOfferById(@PathVariable Long id) {
        Offer offer = offerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));
        return mapToDto(enrichOfferWithProduct(offer));
    }

    // ==========================================
    // CRÉATION & MODIFICATION
    // ==========================================

    @PostMapping
    public OfferDto createOffer(
            @RequestBody OfferDto offerDto,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : un marchand ne peut créer des offres que pour son propre compte (l'identifiant du corps de requête n'est pas fiable)
        if (!hasAuthority(authentication, "ROLE_ADMIN")) {
            String callerId = extractCallerId(authHeader);
            if (callerId == null) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Impossible d'identifier le marchand connecté.");
            }
            if (offerDto.getMerchantId() != null && !offerDto.getMerchantId().isBlank()
                    && !callerId.equals(offerDto.getMerchantId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez créer des offres que pour votre propre compte.");
            }
            offerDto.setMerchantId(callerId);
        }
        // ⬇️ AJOUT : une création ne doit jamais écraser une offre existante (id envoyé dans le corps de requête)
        offerDto.setId(null);
        // ----------------------------------

        if (offerDto.getMerchantId() == null || offerDto.getMerchantId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le merchantId (UUID) est obligatoire.");
        }
        if (offerDto.getQuantity() == null || offerDto.getQuantity() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La quantité doit être > 0.");
        }
        validateFields(offerDto); // ⬅️ AJOUT : saisies contrôlées (titre, description, prix, quantité, date)
        if (offerDto.getOriginalPrice() != null && offerDto.getDiscountedPrice() != null
                && offerDto.getDiscountedPrice().compareTo(offerDto.getOriginalPrice()) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le prix remisé doit être inférieur au prix original.");
        }

        Offer offer = mapToEntity(offerDto);

        if (offer.getRemainingQuantity() == null) offer.setRemainingQuantity(offer.getQuantity());
        if (offer.getAvailableFrom() == null) offer.setAvailableFrom(LocalDateTime.now());
        if (offer.getStatus() == null) offer.setStatus(OfferStatus.AVAILABLE);

        Offer savedOffer = offerRepository.save(offer);
        return mapToDto(enrichOfferWithProduct(savedOffer));
    }

    @PutMapping("/{id}")
    public OfferDto updateOffer(
            @PathVariable Long id,
            @RequestBody OfferDto offerDetails,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        Offer offer = offerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));

        assertOwnerOrAdmin(offer, authentication, authHeader); // ⬅️ AJOUT : seul le marchand propriétaire peut modifier
        validateFields(offerDetails); // ⬅️ AJOUT : saisies contrôlées

        if (offerDetails.getProductId() != null) offer.setProductId(offerDetails.getProductId());
        if (offerDetails.getTitle() != null) offer.setTitle(offerDetails.getTitle());
        if (offerDetails.getDescription() != null) offer.setDescription(offerDetails.getDescription());
        if (offerDetails.getOriginalPrice() != null) offer.setOriginalPrice(offerDetails.getOriginalPrice());
        if (offerDetails.getDiscountedPrice() != null) offer.setDiscountedPrice(offerDetails.getDiscountedPrice());

        if (offerDetails.getQuantity() != null) {
            int oldQuantity = offer.getQuantity() != null ? offer.getQuantity() : 0;
            int newQuantity = offerDetails.getQuantity();
            int diff = newQuantity - oldQuantity;
            int currentRemaining = offer.getRemainingQuantity() != null ? offer.getRemainingQuantity() : oldQuantity;
            int newRemaining = currentRemaining + diff;

            if (newRemaining > newQuantity) newRemaining = newQuantity;
            if (newRemaining < 0) newRemaining = 0;

            offer.setQuantity(newQuantity);
            offer.setRemainingQuantity(newRemaining);
        }
        if (offerDetails.getExpiresAt() != null) offer.setExpiresAt(offerDetails.getExpiresAt());

        // ⬇️ AJOUT : cohérence des prix après modification (le prix remisé reste inférieur au prix original)
        if (offer.getOriginalPrice() != null && offer.getDiscountedPrice() != null
                && offer.getDiscountedPrice().compareTo(offer.getOriginalPrice()) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le prix remisé doit être inférieur au prix original.");
        }
        Offer updatedOffer = offerRepository.save(offer);
        return mapToDto(enrichOfferWithProduct(updatedOffer));
    }

    // ==========================================
    // PUBLICATION, ANNULATION, STOCK, DELETE
    // ==========================================

    @PutMapping("/{id}/publish")
    public OfferDto publishOffer(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        Offer offer = offerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));

        assertOwnerOrAdmin(offer, authentication, authHeader); // ⬅️ AJOUT

        if (offer.getStatus() != OfferStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seules les offres en DRAFT peuvent être publiées.");
        }

        offer.setStatus(OfferStatus.AVAILABLE);
        return mapToDto(enrichOfferWithProduct(offerRepository.save(offer)));
    }

    @PutMapping("/{id}/cancel")
    public OfferDto cancelOffer(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        Offer offer = offerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));

        assertOwnerOrAdmin(offer, authentication, authHeader); // ⬅️ AJOUT

        offer.setStatus(OfferStatus.CANCELLED);
        return mapToDto(enrichOfferWithProduct(offerRepository.save(offer)));
    }

    @DeleteMapping("/{id}")
    public void deleteOffer(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : on vérifie que l'offre existe et appartient au marchand avant de la supprimer
        Offer offer = offerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offre introuvable"));

        assertOwnerOrAdmin(offer, authentication, authHeader);

        offerRepository.deleteById(id);
    }

    @PutMapping("/{id}/decrement")
    public OfferDto decrementStock(@PathVariable Long id, @RequestParam Integer quantity) {
        // ⬇️ MODIFIÉ : mise à jour atomique (verrou sur la ligne) pour éviter la survente quand deux clients réservent en même temps
        return mapToDto(offerStockService.decrement(id, quantity));
    }

    @PutMapping("/{id}/increment")
    public OfferDto incrementStock(@PathVariable Long id, @RequestParam Integer quantity) {
        // ⬇️ MODIFIÉ : même mécanisme atomique que decrement
        return mapToDto(offerStockService.increment(id, quantity));
    }

    // ==========================================
    // SÉCURITÉ (⬇️ AJOUT : contrôle de propriété)
    // ==========================================

    // ⬇️ AJOUT : contrôle et nettoyage des saisies d'une offre. Les champs absents (null) sont ignorés (mise à jour partielle).
    private static final BigDecimal MAX_PRICE = new BigDecimal("100000");

    private void validateFields(OfferDto dto) {
        dto.setTitle(InputRules.label("Titre", dto.getTitle(), 120, false));
        dto.setDescription(InputRules.text("Description", dto.getDescription(), 1000, false));
        InputRules.money("Prix original", dto.getOriginalPrice(), MAX_PRICE);
        InputRules.money("Prix remisé", dto.getDiscountedPrice(), MAX_PRICE);
        InputRules.intInRange("Quantité", dto.getQuantity(), 1, 10000);
        if (dto.getExpiresAt() != null && dto.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La date d'expiration doit être dans le futur.");
        }
    }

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

    // Identifiant (UUID) de l'utilisateur stocké dans le JWT, comme pour /my-offers
    private String extractCallerId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtService.extractUserId(authHeader.substring(7));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private void assertOwnerOrAdmin(Offer offer, Authentication authentication, String authHeader) {
        if (hasAuthority(authentication, "ROLE_ADMIN")) {
            return;
        }
        String callerId = extractCallerId(authHeader);
        if (callerId == null || !callerId.equals(offer.getMerchantId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette offre ne vous appartient pas.");
        }
    }

    // ==========================================
    // MAPPING
    // ==========================================
    private OfferDto mapToDto(Offer offer) {
        return OfferDto.builder()
                .id(offer.getId())
                .productId(offer.getProductId())
                .product(offer.getProduct())
                .merchantId(offer.getMerchantId())
                .title(offer.getTitle())
                .description(offer.getDescription())
                .imageUrl(offer.getImageUrl())
                .originalPrice(offer.getOriginalPrice())
                .discountedPrice(offer.getDiscountedPrice())
                .quantity(offer.getQuantity())
                .remainingQuantity(offer.getRemainingQuantity())
                .availableFrom(offer.getAvailableFrom())
                .expiresAt(offer.getExpiresAt())
                .status(offer.getStatus())
                .build();
    }

    private Offer mapToEntity(OfferDto dto) {
        return Offer.builder()
                .id(dto.getId())
                .productId(dto.getProductId())
                .merchantId(dto.getMerchantId())
                .title(dto.getTitle())
                .description(dto.getDescription())
                .imageUrl(dto.getImageUrl())
                .originalPrice(dto.getOriginalPrice())
                .discountedPrice(dto.getDiscountedPrice())
                .quantity(dto.getQuantity())
                .remainingQuantity(dto.getRemainingQuantity())
                .availableFrom(dto.getAvailableFrom())
                .expiresAt(dto.getExpiresAt())
                .status(dto.getStatus())
                .build();
    }
}