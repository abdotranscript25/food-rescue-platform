package com.foodrescue.offerservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.offerservice.client.ProductClient;
import com.foodrescue.offerservice.dto.ProductResponseDto;
import com.foodrescue.offerservice.entity.Offer;
import com.foodrescue.offerservice.entity.OfferStatus;
import com.foodrescue.offerservice.repository.OfferRepository;
import com.foodrescue.offerservice.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OfferControllerTest {

    private static final String BEARER = "Bearer fake-jwt-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OfferRepository offerRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProductClient productClient;

    @MockitoBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        offerRepository.deleteAll();
        Mockito.reset(productClient, jwtService);
    }

    // L'identité du marchand connecté vient du JWT (claim userId) : on simule JwtService
    private void callerIs(String userId) {
        Mockito.when(jwtService.extractUserId("fake-jwt-token")).thenReturn(userId);
    }

    private Offer createTestOffer(int quantity, String merchantId) {
        Offer offer = Offer.builder()
                .title("Panier surprise")
                .description("Viennoiseries")
                .merchantId(merchantId)
                .productId(1L)
                .originalPrice(new BigDecimal("15.00"))
                .discountedPrice(new BigDecimal("5.00"))
                .quantity(quantity)
                .remainingQuantity(quantity)
                .availableFrom(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(1))
                .status(OfferStatus.AVAILABLE)
                .build();
        return offerRepository.save(offer);
    }

    private Offer newOfferBody(String merchantId) {
        return Offer.builder()
                .title("Panier test")
                .description("Test")
                .merchantId(merchantId)
                .productId(1L)
                .originalPrice(new BigDecimal("10.00"))
                .discountedPrice(new BigDecimal("3.50"))
                .quantity(5)
                .availableFrom(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(1))
                .build();
    }

    // ==========================================
    // LECTURE (publique)
    // ==========================================

    @Test
    @DisplayName("GET /api/offers : public, sans auth")
    void getAllOffers_shouldBePublic() throws Exception {
        createTestOffer(5, "merchant-1");
        createTestOffer(10, "merchant-2");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(get("/api/offers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("GET /api/offers/available : retourne uniquement les disponibles")
    void getAvailableOffers_shouldFilter() throws Exception {
        createTestOffer(5, "merchant-1");
        Offer soldOut = createTestOffer(0, "merchant-1");
        soldOut.setStatus(OfferStatus.SOLD_OUT);
        offerRepository.save(soldOut);
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(get("/api/offers/available"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("GET /api/offers/status/{status} : doit filtrer par statut")
    void getOffersByStatus_shouldReturnFilteredList() throws Exception {
        createTestOffer(5, "m1"); // AVAILABLE
        Offer draft = createTestOffer(5, "m1");
        draft.setStatus(OfferStatus.DRAFT);
        offerRepository.save(draft);
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(get("/api/offers/status/AVAILABLE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"));
    }

    @Test
    @DisplayName("GET /api/offers/merchant/{merchantId} : doit filtrer par marchand")
    void getOffersByMerchant_shouldReturnFilteredList() throws Exception {
        createTestOffer(5, "merchant-A");
        createTestOffer(5, "merchant-A");
        createTestOffer(5, "merchant-B");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(get("/api/offers/merchant/merchant-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("GET /api/offers/{id} : doit retourner l'offre")
    void getOfferById_shouldReturnOffer() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(get("/api/offers/" + offer.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(offer.getId()))
                .andExpect(jsonPath("$.title").value("Panier surprise"));
    }

    @Test
    @DisplayName("GET /api/offers/{id} : doit retourner 404 avec un message si introuvable")
    void getOfferById_shouldReturn404() throws Exception {
        mockMvc.perform(get("/api/offers/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Offre introuvable"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/offers/my-offers : retourne uniquement les offres du marchand connecté")
    void getMyOffers_shouldReturnOnlyMyOffers() throws Exception {
        createTestOffer(5, "merchant-uuid-123");
        createTestOffer(10, "merchant-uuid-123");
        createTestOffer(3, "other-merchant");
        Mockito.when(jwtService.extractUserId("fake-jwt-token")).thenReturn("merchant-uuid-123");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(get("/api/offers/my-offers")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].merchantId").value("merchant-uuid-123"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/offers/my-offers : 401 sans UUID dans le token")
    void getMyOffers_shouldReturn401WithoutUuid() throws Exception {
        callerIs(null);

        mockMvc.perform(get("/api/offers/my-offers")
                        .header("Authorization", BEARER))
                .andExpect(status().isUnauthorized());
    }

    // ==========================================
    // CRÉATION
    // ==========================================

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : créer une offre (MERCHANT)")
    void createOffer_shouldReturnSavedOffer() throws Exception {
        callerIs("merchant-uuid-123");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfferBody("merchant-uuid-123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Panier test"))
                .andExpect(jsonPath("$.merchantId").value("merchant-uuid-123"))
                .andExpect(jsonPath("$.remainingQuantity").value(5));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : le marchand du token est imposé si le corps n'en précise pas")
    void createOffer_shouldForceMerchantFromToken() throws Exception {
        callerIs("merchant-from-token");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfferBody(null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantId").value("merchant-from-token"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : l'id du corps est ignoré (pas d'écrasement d'une offre existante)")
    void createOffer_shouldIgnoreBodyId() throws Exception {
        callerIs("merchant-A");
        Offer existing = createTestOffer(5, "merchant-B");
        Offer body = newOfferBody("merchant-A");
        body.setId(existing.getId());
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());

        assertEquals(2, offerRepository.count());
        assertEquals("Panier surprise", offerRepository.findById(existing.getId()).orElseThrow().getTitle());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : 403 si le merchantId du corps n'est pas celui du token")
    void createOffer_shouldForbidOtherMerchantId() throws Exception {
        callerIs("merchant-A");

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfferBody("merchant-B"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Vous ne pouvez créer des offres que pour votre propre compte."));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : 401 si le token ne permet pas d'identifier le marchand")
    void createOffer_shouldReturn401WithoutCallerId() throws Exception {
        mockMvc.perform(post("/api/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfferBody("merchant-A"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/offers : doit échouer sans auth")
    void createOffer_shouldFailWithoutAuth() throws Exception {
        Offer offer = Offer.builder().title("Test").merchantId("merchant-1").build();
        mockMvc.perform(post("/api/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(offer)))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("POST /api/offers : doit échouer avec CONSUMER")
    void createOffer_shouldFailForConsumer() throws Exception {
        Offer offer = Offer.builder().title("Test").merchantId("merchant-1").build();
        mockMvc.perform(post("/api/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(offer)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("POST /api/offers : un ADMIN doit fournir le merchantId")
    void createOffer_adminShouldFailIfMerchantIdMissing() throws Exception {
        Offer offer = Offer.builder().title("Test").quantity(5).build();

        mockMvc.perform(post("/api/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(offer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le merchantId (UUID) est obligatoire."));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("POST /api/offers : un ADMIN peut créer pour n'importe quel marchand")
    void createOffer_adminCanCreateForAnyMerchant() throws Exception {
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(post("/api/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfferBody("merchant-X"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantId").value("merchant-X"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : doit échouer si quantité invalide")
    void createOffer_shouldFailIfQuantityInvalid() throws Exception {
        callerIs("m1");
        Offer offer = Offer.builder().title("Test").merchantId("m1").quantity(0).build();

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(offer)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : doit gérer l'erreur Feign sans planter")
    void createOffer_shouldHandleFeignException() throws Exception {
        callerIs("m1");
        Offer offer = Offer.builder()
                .title("Test").merchantId("m1").productId(1L).quantity(5)
                .originalPrice(new BigDecimal("10.00")).discountedPrice(new BigDecimal("5.00"))
                .expiresAt(LocalDateTime.now().plusDays(1)).build();

        // On simule un crash de Feign
        Mockito.when(productClient.getProductById(1L)).thenThrow(new RuntimeException("Service down"));

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(offer)))
                .andExpect(status().isOk()); // L'offre est créée, même si le produit n'est pas trouvé
    }

    // ==========================================
    // STOCK (appels internes : ROLE_SYSTEM uniquement)
    // ==========================================

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/offers/{id}/decrement : doit décrémenter le stock")
    void decrementStock_shouldDecrease() throws Exception {
        Offer offer = createTestOffer(10, "merchant-1");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/decrement?quantity=3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingQuantity").value(7));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/offers/{id}/decrement : 409 si stock insuffisant")
    void decrementStock_shouldFailIfInsufficient() throws Exception {
        Offer offer = createTestOffer(2, "merchant-1");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/decrement?quantity=10"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Stock insuffisant. Disponible : 2"));

        assertEquals(2, offerRepository.findById(offer.getId()).orElseThrow().getRemainingQuantity());
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/offers/{id}/increment : doit restaurer le stock")
    void incrementStock_shouldIncrease() throws Exception {
        Offer offer = createTestOffer(5, "merchant-1");
        offer.setRemainingQuantity(3);
        offerRepository.save(offer);
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/increment?quantity=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingQuantity").value(5));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/offers/{id}/decrement : SOLD_OUT si stock atteint 0")
    void decrementStock_shouldSetSoldOut() throws Exception {
        Offer offer = createTestOffer(3, "merchant-1");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/decrement?quantity=3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingQuantity").value(0))
                .andExpect(jsonPath("$.status").value("SOLD_OUT"));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/offers/{id}/decrement : 404 si l'offre n'existe pas")
    void decrementStock_shouldReturn404() throws Exception {
        mockMvc.perform(put("/api/offers/9999/decrement?quantity=1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Offre introuvable"));
    }

    @Test
    @WithMockUser(username = "system", roles = "SYSTEM")
    @DisplayName("PUT /api/offers/{id}/increment : 400 si la quantité est invalide")
    void incrementStock_shouldReturn400IfQuantityInvalid() throws Exception {
        Offer offer = createTestOffer(3, "merchant-1");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/increment?quantity=0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("PUT /api/offers/{id}/decrement : interdit à un client (403)")
    void decrementStock_shouldBeForbiddenForConsumer() throws Exception {
        Offer offer = createTestOffer(10, "merchant-1");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/decrement?quantity=1"))
                .andExpect(status().isForbidden());

        assertEquals(10, offerRepository.findById(offer.getId()).orElseThrow().getRemainingQuantity());
    }

    @Test
    @DisplayName("PUT /api/offers/{id}/increment : interdit sans authentification")
    void incrementStock_shouldBeForbiddenWithoutAuth() throws Exception {
        Offer offer = createTestOffer(10, "merchant-1");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/increment?quantity=1"))
                .andExpect(status().is4xxClientError());
    }

    // ==========================================
    // MISE À JOUR / PUBLICATION / ANNULATION / SUPPRESSION
    // ==========================================

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/cancel : le propriétaire annule l'offre")
    void cancelOffer_shouldWork() throws Exception {
        Offer offer = createTestOffer(5, "merchant-1");
        callerIs("merchant-1");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/cancel")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/cancel : un autre marchand reçoit 403")
    void cancelOffer_shouldBeForbiddenForOtherMerchant() throws Exception {
        Offer offer = createTestOffer(5, "merchant-1");
        callerIs("merchant-2");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/cancel")
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Cette offre ne vous appartient pas."));

        assertEquals(OfferStatus.AVAILABLE, offerRepository.findById(offer.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/cancel : 404 si l'offre n'existe pas")
    void cancelOffer_shouldReturn404() throws Exception {
        callerIs("merchant-1");

        mockMvc.perform(put("/api/offers/9999/cancel")
                        .header("Authorization", BEARER))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : doit mettre à jour les champs")
    void updateOffer_shouldUpdateFields() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        callerIs("m1");
        Offer update = Offer.builder()
                .title("Nouveau Titre").description("Nouvelle Desc")
                .productId(2L)
                .originalPrice(new BigDecimal("20.00")).discountedPrice(new BigDecimal("8.00"))
                .expiresAt(LocalDateTime.now().plusDays(3))
                .build();
        Mockito.when(productClient.getProductById(2L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Nouveau Titre"))
                .andExpect(jsonPath("$.description").value("Nouvelle Desc"))
                .andExpect(jsonPath("$.productId").value(2))
                .andExpect(jsonPath("$.originalPrice").value(20.0))
                .andExpect(jsonPath("$.discountedPrice").value(8.0));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : doit recalculer le stock restant (augmentation)")
    void updateOffer_shouldUpdateQuantityAndRemaining() throws Exception {
        Offer offer = createTestOffer(10, "m1"); // 10 restants
        callerIs("m1");
        Offer update = Offer.builder().quantity(15).build(); // +5
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(15))
                .andExpect(jsonPath("$.remainingQuantity").value(15)); // 10 + 5
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : la quantité restante ne devient jamais négative")
    void updateOffer_shouldNotGoBelowZeroRemaining() throws Exception {
        Offer offer = createTestOffer(10, "m1");
        offer.setRemainingQuantity(2);
        offerRepository.save(offer);
        callerIs("m1");
        Offer update = Offer.builder().quantity(5).build(); // -5 : 2 - 5 -> 0
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(5))
                .andExpect(jsonPath("$.remainingQuantity").value(0));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : doit retourner 404 si introuvable")
    void updateOffer_shouldReturn404() throws Exception {
        Offer update = Offer.builder().title("Test").build();
        mockMvc.perform(put("/api/offers/9999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : un autre marchand reçoit 403 et rien n'est modifié")
    void updateOffer_shouldBeForbiddenForOtherMerchant() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        callerIs("m2");

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Offer.builder().title("Volé").build())))
                .andExpect(status().isForbidden());

        assertEquals("Panier surprise", offerRepository.findById(offer.getId()).orElseThrow().getTitle());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : sans token exploitable → 403")
    void updateOffer_shouldBeForbiddenWithoutToken() throws Exception {
        Offer offer = createTestOffer(5, "m1");

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Offer.builder().title("X").build())))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/offers/{id} : un ADMIN peut modifier n'importe quelle offre")
    void updateOffer_adminCanUpdate() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Offer.builder().title("Admin").build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Admin"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/publish : doit passer en AVAILABLE")
    void publishOffer_shouldChangeStatus() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        offer.setStatus(OfferStatus.DRAFT);
        offerRepository.save(offer);
        callerIs("m1");
        Mockito.when(productClient.getProductById(1L)).thenReturn(new ProductResponseDto());

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/publish")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/publish : échoue si pas DRAFT")
    void publishOffer_shouldFailIfNotDraft() throws Exception {
        Offer offer = createTestOffer(5, "m1"); // Déjà AVAILABLE
        callerIs("m1");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/publish")
                        .header("Authorization", BEARER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Seules les offres en DRAFT peuvent être publiées."));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/publish : un autre marchand reçoit 403")
    void publishOffer_shouldBeForbiddenForOtherMerchant() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        offer.setStatus(OfferStatus.DRAFT);
        offerRepository.save(offer);
        callerIs("m2");

        mockMvc.perform(put("/api/offers/" + offer.getId() + "/publish")
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id}/publish : 404 si l'offre n'existe pas")
    void publishOffer_shouldReturn404() throws Exception {
        callerIs("m1");

        mockMvc.perform(put("/api/offers/9999/publish")
                        .header("Authorization", BEARER))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("DELETE /api/offers/{id} : un ADMIN supprime l'offre")
    void deleteOffer_shouldDelete() throws Exception {
        Offer offer = createTestOffer(5, "m1");

        mockMvc.perform(delete("/api/offers/" + offer.getId()))
                .andExpect(status().isOk());

        assertFalse(offerRepository.existsById(offer.getId()));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("DELETE /api/offers/{id} : le propriétaire supprime son offre")
    void deleteOffer_ownerShouldDelete() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        callerIs("m1");

        mockMvc.perform(delete("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER))
                .andExpect(status().isOk());

        assertFalse(offerRepository.existsById(offer.getId()));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "MERCHANT")
    @DisplayName("DELETE /api/offers/{id} : un autre marchand reçoit 403 et l'offre reste")
    void deleteOffer_shouldBeForbiddenForOtherMerchant() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        callerIs("m2");

        mockMvc.perform(delete("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden());

        assertTrue(offerRepository.existsById(offer.getId()));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("DELETE /api/offers/{id} : 404 si l'offre n'existe pas")
    void deleteOffer_shouldReturn404() throws Exception {
        callerIs("m1");

        mockMvc.perform(delete("/api/offers/9999")
                        .header("Authorization", BEARER))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // 🆕 SAISIES : contrôle côté serveur
    // ==========================================

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : titre ou description contenant du HTML → 400")
    void createOffer_shouldRejectHtml() throws Exception {
        callerIs("m1");
        Offer badTitle = newOfferBody("m1");
        badTitle.setTitle("<script>alert(1)</script>");
        Offer badDescription = newOfferBody("m1");
        badDescription.setDescription("<img src=x onerror=alert(1)>");

        for (Offer body : new Offer[]{badTitle, badDescription}) {
            mockMvc.perform(post("/api/offers")
                            .header("Authorization", BEARER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(0, offerRepository.count());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : le prix remisé doit être inférieur au prix original (400)")
    void createOffer_shouldRejectDiscountedPriceNotLower() throws Exception {
        callerIs("m1");
        Offer body = newOfferBody("m1");
        body.setDiscountedPrice(new BigDecimal("10.00")); // = prix original

        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le prix remisé doit être inférieur au prix original."));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : prix négatif, quantité excessive ou date passée → 400")
    void createOffer_shouldRejectAbsurdValues() throws Exception {
        callerIs("m1");
        Offer negativePrice = newOfferBody("m1");
        negativePrice.setOriginalPrice(new BigDecimal("-5.00"));
        Offer hugeQuantity = newOfferBody("m1");
        hugeQuantity.setQuantity(1_000_000);
        Offer pastDate = newOfferBody("m1");
        pastDate.setExpiresAt(LocalDateTime.now().minusDays(1));

        for (Offer body : new Offer[]{negativePrice, hugeQuantity, pastDate}) {
            mockMvc.perform(post("/api/offers")
                            .header("Authorization", BEARER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : une modification qui rendrait le prix remisé supérieur au prix original est refusée")
    void updateOffer_shouldRejectInconsistentPrices() throws Exception {
        Offer offer = createTestOffer(5, "m1"); // 15.00 / 5.00
        callerIs("m1");

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Offer.builder().discountedPrice(new BigDecimal("20.00")).build())))
                .andExpect(status().isBadRequest());

        assertEquals(0, new BigDecimal("5.00").compareTo(offerRepository.findById(offer.getId()).orElseThrow().getDiscountedPrice()));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/offers/{id} : titre avec HTML → 400, l'offre n'est pas modifiée")
    void updateOffer_shouldRejectHtmlTitle() throws Exception {
        Offer offer = createTestOffer(5, "m1");
        callerIs("m1");

        mockMvc.perform(put("/api/offers/" + offer.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Offer.builder().title("<b>X</b>").build())))
                .andExpect(status().isBadRequest());

        assertEquals("Panier surprise", offerRepository.findById(offer.getId()).orElseThrow().getTitle());
    }

    @Test
    @DisplayName("GET /api/offers/abc : identifiant non numérique → 400 avec message")
    void getOfferById_shouldRejectNonNumericId() throws Exception {
        mockMvc.perform(get("/api/offers/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Paramètre « id » invalide."));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/offers : JSON mal formé → 400 avec message")
    void createOffer_shouldRejectMalformedJson() throws Exception {
        mockMvc.perform(post("/api/offers")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Requête invalide : le format des données envoyées est incorrect."));
    }
}