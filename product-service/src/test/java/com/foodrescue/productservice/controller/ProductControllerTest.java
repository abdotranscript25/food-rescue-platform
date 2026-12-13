package com.foodrescue.productservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrescue.productservice.dto.ProductRequest;
import com.foodrescue.productservice.entity.Product;
import com.foodrescue.productservice.repository.ProductRepository;
import com.foodrescue.productservice.security.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductControllerTest {

    private static final String BEARER = "Bearer fake-jwt";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ObjectMapper objectMapper;

    // L'identité du marchand est lue dans le JWT (claim "userId") : on simule JwtUtils
    @MockitoBean
    private JwtUtils jwtUtils;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();
    }

    private void tokenBelongsTo(String userId) {
        when(jwtUtils.getUserIdFromJwtToken("fake-jwt")).thenReturn(userId);
    }

    // Helper pour créer un produit en base
    private Product createTestProduct(String name, String merchantId) {
        return productRepository.save(Product.builder()
                .name(name)
                .merchantId(merchantId)
                .createdAt(LocalDateTime.now())
                .build());
    }

    // 🆕 Helper pour créer un produit avec catégorie (utile pour les tests de filtre)
    private Product createTestProductWithCategory(String name, String merchantId, String category) {
        return productRepository.save(Product.builder()
                .name(name)
                .merchantId(merchantId)
                .category(category)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private ProductRequest request(String name, String merchantId) {
        ProductRequest request = new ProductRequest();
        request.setName(name);
        request.setCategory("Boulangerie");
        request.setMerchantId(merchantId);
        return request;
    }

    // ==========================================
    // CRÉATION
    // ==========================================
    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : doit créer un produit (MERCHANT)")
    void createProduct_shouldReturn201() throws Exception {
        tokenBelongsTo("merchant-uuid-123");

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain Bio", "merchant-uuid-123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Pain Bio"))
                .andExpect(jsonPath("$.category").value("Boulangerie"))
                .andExpect(jsonPath("$.merchantId").value("merchant-uuid-123"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : le marchand est celui du token si le corps ne le précise pas")
    void createProduct_shouldUseTokenMerchantWhenBodyHasNone() throws Exception {
        tokenBelongsTo("merchant-from-token");

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Croissant", null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.merchantId").value("merchant-from-token"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : refuse de créer un produit pour un autre marchand (403)")
    void createProduct_shouldForbidOtherMerchant() throws Exception {
        tokenBelongsTo("merchant-A");

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", "merchant-B"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Vous ne pouvez créer des produits que pour votre propre compte."));

        assertEquals(0, productRepository.count());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : 401 si le token ne contient pas d'identifiant")
    void createProduct_shouldReturn401IfTokenHasNoUserId() throws Exception {
        tokenBelongsTo(null);

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", "merchant-A"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : 401 sans en-tête Authorization")
    void createProduct_shouldReturn401WithoutHeader() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", "merchant-A"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("POST /api/products : un ADMIN peut créer pour n'importe quel marchand")
    void createProduct_adminCanChooseMerchant() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", "merchant-X"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.merchantId").value("merchant-X"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : nom manquant → 400")
    void createProduct_shouldFailValidation() throws Exception {
        tokenBelongsTo("merchant-A");

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"Boulangerie\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/products : doit échouer sans auth")
    void createProduct_shouldFailWithoutAuth() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", null))))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("POST /api/products : doit échouer avec CONSUMER")
    void createProduct_shouldFailForConsumer() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", null))))
                .andExpect(status().isForbidden());
    }

    // ==========================================
    // LECTURE (public)
    // ==========================================
    @Test
    @DisplayName("GET /api/products : public, sans auth")
    void getAllProducts_shouldBePublic() throws Exception {
        createTestProduct("Pain", "merchant-1");

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("GET /api/products/merchant/{merchantId} : doit filtrer par marchand")
    void getProductsByMerchant_shouldReturnFilteredList() throws Exception {
        createTestProduct("Pain", "merchant-A");
        createTestProduct("Croissant", "merchant-A");
        createTestProduct("Pomme", "merchant-B");

        mockMvc.perform(get("/api/products/merchant/merchant-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].merchantId").value("merchant-A"));
    }

    @Test
    @DisplayName("GET /api/products/{id} : doit retourner le produit")
    void getProductById_shouldReturnProduct() throws Exception {
        Product product = createTestProduct("Lait", "merchant-1");

        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(product.getId()))
                .andExpect(jsonPath("$.name").value("Lait"));
    }

    @Test
    @DisplayName("GET /api/products/{id} : 404 avec message lisible si introuvable")
    void getProductById_shouldReturn404() throws Exception {
        mockMvc.perform(get("/api/products/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Produit introuvable avec l'ID: 9999"));
    }

    @Test
    @DisplayName("GET /api/products/category/{category} : doit filtrer par catégorie")
    void getProductsByCategory_shouldReturnFilteredList() throws Exception {
        createTestProductWithCategory("Pain", "merchant-1", "Boulangerie");
        createTestProductWithCategory("Baguette", "merchant-1", "Boulangerie");
        createTestProductWithCategory("Pomme", "merchant-2", "Fruits");

        mockMvc.perform(get("/api/products/category/Boulangerie"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    // ==========================================
    // MISE À JOUR
    // ==========================================
    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/products/{id} : le propriétaire met à jour son produit")
    void updateProduct_ownerShouldUpdate() throws Exception {
        Product product = createTestProduct("Ancien nom", "merchant-1");
        tokenBelongsTo("merchant-1");

        ProductRequest updateRequest = new ProductRequest();
        updateRequest.setName("Nouveau nom");
        updateRequest.setCategory("Nouvelle catégorie");
        updateRequest.setDescription("Nouvelle description");
        updateRequest.setMerchantId("merchant-pirate"); // doit être ignoré pour un marchand

        mockMvc.perform(put("/api/products/" + product.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nouveau nom"))
                .andExpect(jsonPath("$.category").value("Nouvelle catégorie"))
                .andExpect(jsonPath("$.description").value("Nouvelle description"))
                .andExpect(jsonPath("$.merchantId").value("merchant-1"));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/products/{id} : un autre marchand reçoit 403")
    void updateProduct_nonOwnerShouldBeForbidden() throws Exception {
        Product product = createTestProduct("Pain", "merchant-1");
        tokenBelongsTo("merchant-2");

        mockMvc.perform(put("/api/products/" + product.getId())
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Volé", null))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Ce produit ne vous appartient pas."));

        assertEquals("Pain", productRepository.findById(product.getId()).orElseThrow().getName());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/products/{id} : sans token exploitable → 403")
    void updateProduct_withoutTokenShouldBeForbidden() throws Exception {
        Product product = createTestProduct("Pain", "merchant-1");

        mockMvc.perform(put("/api/products/" + product.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Autre", null))))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("PUT /api/products/{id} : un ADMIN peut modifier et changer le propriétaire")
    void updateProduct_adminCanUpdateAnything() throws Exception {
        Product product = createTestProduct("Pain", "merchant-1");

        mockMvc.perform(put("/api/products/" + product.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain admin", "merchant-9"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pain admin"))
                .andExpect(jsonPath("$.merchantId").value("merchant-9"));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("PUT /api/products/{id} : 404 si le produit n'existe pas")
    void updateProduct_shouldReturn404() throws Exception {
        tokenBelongsTo("merchant-1");

        mockMvc.perform(put("/api/products/9999")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("Pain", null))))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // SUPPRESSION
    // ==========================================
    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("DELETE /api/products/{id} : le propriétaire supprime son produit")
    void deleteProduct_ownerShouldDelete() throws Exception {
        Product product = createTestProduct("À supprimer", "merchant-1");
        tokenBelongsTo("merchant-1");

        mockMvc.perform(delete("/api/products/" + product.getId())
                        .header("Authorization", BEARER))
                .andExpect(status().isNoContent());

        // Vérifier en base qu'il a bien été supprimé
        assertFalse(productRepository.existsById(product.getId()));
    }

    @Test
    @WithMockUser(username = "pirate@test.com", roles = "MERCHANT")
    @DisplayName("DELETE /api/products/{id} : un autre marchand reçoit 403 et le produit reste")
    void deleteProduct_nonOwnerShouldBeForbidden() throws Exception {
        Product product = createTestProduct("Pain", "merchant-1");
        tokenBelongsTo("merchant-2");

        mockMvc.perform(delete("/api/products/" + product.getId())
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden());

        assertTrue(productRepository.existsById(product.getId()));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("DELETE /api/products/{id} : un ADMIN peut supprimer")
    void deleteProduct_adminCanDelete() throws Exception {
        Product product = createTestProduct("Pain", "merchant-1");

        mockMvc.perform(delete("/api/products/" + product.getId()))
                .andExpect(status().isNoContent());

        assertFalse(productRepository.existsById(product.getId()));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("DELETE /api/products/{id} : 404 si le produit n'existe pas")
    void deleteProduct_shouldReturn404() throws Exception {
        tokenBelongsTo("merchant-1");

        mockMvc.perform(delete("/api/products/9999")
                        .header("Authorization", BEARER))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : nom contenant du HTML → 400 avec message")
    void createProduct_shouldRejectHtmlName() throws Exception {
        tokenBelongsTo("merchant-A");

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("<script>alert(1)</script>", "merchant-A"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Nom du produit")));

        assertEquals(0, productRepository.count());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : adresse d'image javascript: → 400")
    void createProduct_shouldRejectDangerousImageUrl() throws Exception {
        tokenBelongsTo("merchant-A");
        ProductRequest request = request("Pain", "merchant-A");
        request.setImageUrl("javascript:alert(1)");

        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products : JSON mal formé → 400 avec message")
    void createProduct_shouldRejectMalformedJson() throws Exception {
        mockMvc.perform(post("/api/products")
                        .header("Authorization", BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Requête invalide : le format des données envoyées est incorrect."));
    }

    @Test
    @DisplayName("GET /api/products/abc : identifiant non numérique → 400 avec message")
    void getProductById_shouldRejectNonNumericId() throws Exception {
        mockMvc.perform(get("/api/products/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Paramètre « id » invalide."));
    }
}