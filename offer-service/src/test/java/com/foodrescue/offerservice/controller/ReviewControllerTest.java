package com.foodrescue.offerservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.offerservice.dto.ReviewDto;
import com.foodrescue.offerservice.model.Review;
import com.foodrescue.offerservice.repository.ReviewRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${jwt.secret}")
    private String jwtSecret;

    // Vrai jeton signé, comme ceux d'auth-service : l'identité et les rôles passent par le vrai filtre JWT
    private String bearer(String userId, String role) {
        return "Bearer " + Jwts.builder().subject(userId + "@test.com")
                .claim("userId", userId).claim("name", "Alice Test").claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret))).compact();
    }

    private String partialBearer(String userId) {
        return "Bearer " + Jwts.builder().subject(userId + "@test.com")
                .claim("userId", userId).claim("mfa_pending", true)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret))).compact();
    }

    @BeforeEach
    void setUp() {
        reviewRepository.deleteAll();
    }

    private Review createTestReview(String merchantId, int rating) {
        return reviewRepository.save(Review.builder()
                .rating(rating)
                .comment("Super !")
                .clientId("client-1")
                .merchantId(merchantId)
                .clientName("Alice")
                .createdAt(LocalDateTime.now())
                .build());
    }

    // ==========================================
    // Test 1 : Créer un avis valide
    // ==========================================
    @Test
    @DisplayName("POST /api/reviews : doit créer un avis")
    void createReview_shouldCreateReview() throws Exception {
        ReviewDto dto = ReviewDto.builder()
                .rating(5)
                .comment("Excellent")
                .merchantId("merchant-1")
                .clientName("Bob")
                .build();

        mockMvc.perform(post("/api/reviews")
                        .header("Authorization", bearer("client-1", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Excellent"));
    }

    // ==========================================
    // Test 2 : Rejeter un avis avec note invalide
    // ==========================================
    @Test
    @DisplayName("POST /api/reviews : doit échouer si note invalide")
    void createReview_shouldFailIfRatingInvalid() throws Exception {
        ReviewDto dto = ReviewDto.builder().rating(6).build(); // Note > 5

        mockMvc.perform(post("/api/reviews")
                        .header("Authorization", bearer("client-1", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    // ==========================================
    // Test 3 : Récupérer les avis d'un marchand
    // ==========================================
    @Test
    @WithMockUser(username = "client@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/reviews/merchant/{merchantId} : doit retourner les avis")
    void getReviewsByMerchant_shouldReturnReviews() throws Exception {
        createTestReview("merchant-A", 4);
        createTestReview("merchant-A", 5);
        createTestReview("merchant-B", 3);

        mockMvc.perform(get("/api/reviews/merchant/merchant-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    // ==========================================
    // Test 4 : Calculer la moyenne (avec résultats)
    // ==========================================
    @Test
    @WithMockUser(username = "client@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/reviews/merchant/{id}/average : doit calculer la moyenne")
    void getAverageRating_shouldReturnAverage() throws Exception {
        createTestReview("merchant-A", 4);
        createTestReview("merchant-A", 2); // Moyenne = 3.0

        mockMvc.perform(get("/api/reviews/merchant/merchant-A/average"))
                .andExpect(status().isOk())
                .andExpect(content().string("3.0"));
    }

    // ==========================================
    // Test 5 : Calculer la moyenne (aucun avis)
    // ==========================================
    @Test
    @WithMockUser(username = "client@test.com", roles = "CONSUMER")
    @DisplayName("GET /api/reviews/merchant/{id}/average : retourne 0.0 si aucun avis")
    void getAverageRating_shouldReturnZeroIfNoReviews() throws Exception {
        mockMvc.perform(get("/api/reviews/merchant/merchant-inconnu/average"))
                .andExpect(status().isOk())
                .andExpect(content().string("0.0"));
    }

    // ==========================================
    // Contrôle d'accès (SCRUM-63)
    // ==========================================
    private ReviewDto validReview() {
        return ReviewDto.builder().rating(1).comment("Bof").merchantId("merchant-A").build();
    }

    @Test
    @DisplayName("POST /api/reviews : auteur, nom, id et date envoyés par le navigateur sont ignorés")
    void createReview_shouldIgnoreForgedFields() throws Exception {
        Review existing = createTestReview("merchant-A", 5);
        ReviewDto forged = validReview();
        forged.setId(existing.getId());
        forged.setClientId("victime");
        forged.setClientName("Victime");
        forged.setCreatedAt(LocalDateTime.now().minusYears(1));

        mockMvc.perform(post("/api/reviews")
                        .header("Authorization", bearer("client-2", "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(forged)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientId").value("client-2"))
                .andExpect(jsonPath("$.clientName").value("Alice Test"));

        assertEquals(2, reviewRepository.count());
        assertEquals(5, reviewRepository.findById(existing.getId()).orElseThrow().getRating());
        assertTrue(reviewRepository.findAll().stream()
                .allMatch(r -> r.getCreatedAt().isAfter(LocalDateTime.now().minusDays(1))));
    }

    @Test
    @DisplayName("POST /api/reviews : livreur, jeton partiel, anonyme, marchand sur lui-même → 403")
    void createReview_shouldRefuseUnauthorizedCallers() throws Exception {
        for (String token : List.of(bearer("driver-1", "ROLE_DRIVER"), partialBearer("client-1"),
                bearer("merchant-A", "ROLE_MERCHANT"), "")) {
            mockMvc.perform(post("/api/reviews")
                            .header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(validReview())))
                    .andExpect(status().isForbidden());
        }
        assertEquals(0, reviewRepository.count());
    }

    @Test
    @WithMockUser(username = "client@test.com", roles = "CONSUMER")
    @DisplayName("POST /api/reviews : auteur non identifiable par un jeton → 401, rien n'est enregistré")
    void createReview_shouldRefuseUnidentifiedAuthor() throws Exception {
        mockMvc.perform(post("/api/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReview())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/reviews")
                        .header("Authorization", "Basic abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReview())))
                .andExpect(status().isUnauthorized());
        assertEquals(0, reviewRepository.count());
    }

    @Test
    @DisplayName("POST /api/reviews : jeton sans nom ou avec un nom vide → « Client », jamais le nom envoyé")
    void createReview_shouldUseDefaultNameWhenTokenHasNone() throws Exception {
        ReviewDto dto = validReview();
        dto.setClientName("Victime");
        for (String name : new String[]{null, " "}) {
            String token = "Bearer " + Jwts.builder().subject("client-1@test.com")
                    .claim("userId", "client-1").claim("name", name).claim("roles", List.of("ROLE_CONSUMER"))
                    .expiration(new Date(System.currentTimeMillis() + 60_000))
                    .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret))).compact();
            mockMvc.perform(post("/api/reviews")
                            .header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(dto)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.clientName").value("Client"));
        }
    }
}
