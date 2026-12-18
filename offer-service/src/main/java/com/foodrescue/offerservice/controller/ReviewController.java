package com.foodrescue.offerservice.controller;

import com.foodrescue.offerservice.dto.ReviewDto;
import com.foodrescue.offerservice.model.Review;
import com.foodrescue.offerservice.repository.ReviewRepository;
import com.foodrescue.offerservice.security.JwtService;
import com.foodrescue.offerservice.util.InputRules;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/reviews")
@RequiredArgsConstructor // ⬅️ Injection par constructeur
public class ReviewController {

    private final ReviewRepository reviewRepository; // ⬅️ Injection par constructeur
    private final JwtService jwtService;

    @PostMapping
    public ResponseEntity<ReviewDto> createReview(
            @RequestBody ReviewDto reviewDto,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (reviewDto.getRating() == null || reviewDto.getRating() < 1 || reviewDto.getRating() > 5) {
            return ResponseEntity.badRequest().build();
        }
        // L'auteur vient toujours du jeton, jamais du corps de requête (sinon : avis au nom d'un autre) (SCRUM-63)
        String token = authHeader != null && authHeader.startsWith("Bearer ") ? authHeader.substring(7) : null;
        String authorId = token != null ? jwtService.extractUserId(token) : null;
        if (authorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Impossible d'identifier l'auteur de l'avis.");
        }
        String merchantId = InputRules.identifier("Commerçant", reviewDto.getMerchantId(), true);
        if (authorId.equals(merchantId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez pas noter votre propre commerce.");
        }
        String name = jwtService.extractDisplayName(token);
        // Ni id ni date repris de la requête : un avis existant ne peut pas être écrasé ni antidaté
        Review review = Review.builder()
                .rating(reviewDto.getRating())
                .comment(InputRules.text("Commentaire", reviewDto.getComment(), 500, false))
                .clientId(authorId)
                .merchantId(merchantId)
                .clientName(name == null || name.isBlank() ? "Client" : name)
                .build();
        Review savedReview = reviewRepository.save(review);
        return ResponseEntity.ok(mapToDto(savedReview));
    }

    @GetMapping("/merchant/{merchantId}")
    public ResponseEntity<List<ReviewDto>> getReviewsByMerchant(@PathVariable String merchantId) {
        List<ReviewDto> reviews = reviewRepository.findByMerchantId(merchantId).stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(reviews);
    }

    @GetMapping("/merchant/{merchantId}/average")
    public ResponseEntity<Double> getAverageRating(@PathVariable String merchantId) {
        Double avg = reviewRepository.getAverageRatingByMerchantId(merchantId);
        return ResponseEntity.ok(avg != null ? avg : 0.0);
    }

    // ==========================================
    // MAPPING
    // ==========================================
    private ReviewDto mapToDto(Review review) {
        return ReviewDto.builder()
                .id(review.getId())
                .rating(review.getRating())
                .comment(review.getComment())
                .clientId(review.getClientId())
                .merchantId(review.getMerchantId())
                .clientName(review.getClientName())
                .createdAt(review.getCreatedAt())
                .build();
    }
}