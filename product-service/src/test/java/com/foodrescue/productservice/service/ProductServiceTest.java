package com.foodrescue.productservice.service;

import com.foodrescue.productservice.dto.ProductRequest;
import com.foodrescue.productservice.dto.ProductResponse;
import com.foodrescue.productservice.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class ProductServiceTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();
    }

    private ProductResponse createFor(String name, String merchantId) {
        ProductRequest request = new ProductRequest();
        request.setName(name);
        request.setCategory("Boulangerie");
        request.setMerchantId(merchantId);
        return productService.createProduct(request);
    }

    // ==========================================
    // Test 1 : Création d'un produit
    // ==========================================
    @Test
    @DisplayName("createProduct : doit créer un produit avec tous les champs")
    void createProduct_shouldCreateProduct() {
        ProductRequest request = new ProductRequest();
        request.setName("Pain Bio");
        request.setCategory("Boulangerie");
        request.setDescription("Pain frais du jour");
        request.setImageUrl("https://example.com/pain.jpg");
        request.setAllergens("Gluten");
        request.setIsPerishable(true);
        request.setMerchantId("merchant-uuid-123"); // Ajout de l'UUID

        ProductResponse response = productService.createProduct(request);

        assertNotNull(response.getId());
        assertEquals("Pain Bio", response.getName());
        assertEquals("Boulangerie", response.getCategory());
        assertEquals("https://example.com/pain.jpg", response.getImageUrl());
        assertEquals("merchant-uuid-123", response.getMerchantId());
        assertNotNull(response.getCreatedAt());
    }

    // ==========================================
    // Test 2 : Récupération par ID
    // ==========================================
    @Test
    @DisplayName("getProductById : doit retourner le produit")
    void getProductById_shouldReturnProduct() {
        ProductResponse created = createFor("Croissant", "merchant-1");

        ProductResponse found = productService.getProductById(created.getId());

        assertEquals("Croissant", found.getName());
    }

    // ==========================================
    // Test 3 : Produit inexistant → 404
    // ==========================================
    @Test
    @DisplayName("getProductById : doit échouer (404) si le produit n'existe pas")
    void getProductById_shouldThrowIfNotFound() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> productService.getProductById(9999L));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    // ==========================================
    // Test 4 : Liste tous les produits
    // ==========================================
    @Test
    @DisplayName("getAllProducts : doit retourner tous les produits")
    void getAllProducts_shouldReturnList() {
        createFor("Pain", "merchant-1");
        createFor("Pomme", "merchant-1");

        List<ProductResponse> products = productService.getAllProducts();

        assertEquals(2, products.size());
    }

    // ==========================================
    // Test 5 : Filtrer par Merchant
    // ==========================================
    @Test
    @DisplayName("getProductsByMerchant : doit filtrer par marchand")
    void getProductsByMerchant_shouldFilter() {
        createFor("Pain", "merchant-A");
        createFor("Pomme", "merchant-B");

        List<ProductResponse> merchantAProducts = productService.getProductsByMerchant("merchant-A");

        assertEquals(1, merchantAProducts.size());
        assertEquals("Pain", merchantAProducts.get(0).getName());
    }

    // ==========================================
    // Test 6 : Filtrer par catégorie
    // ==========================================
    @Test
    @DisplayName("getProductsByCategory : doit filtrer par catégorie")
    void getProductsByCategory_shouldFilter() {
        ProductRequest r1 = new ProductRequest();
        r1.setName("Pain"); r1.setCategory("Boulangerie");
        productService.createProduct(r1);

        ProductRequest r2 = new ProductRequest();
        r2.setName("Pomme"); r2.setCategory("Fruits");
        productService.createProduct(r2);

        List<ProductResponse> boulangerie = productService.getProductsByCategory("Boulangerie");

        assertEquals(1, boulangerie.size());
        assertEquals("Pain", boulangerie.get(0).getName());
    }

    // ==========================================
    // Test 7 : Mise à jour (propriétaire)
    // ==========================================
    @Test
    @DisplayName("updateProduct : le propriétaire peut modifier, sans changer le propriétaire")
    void updateProduct_ownerShouldUpdate() {
        ProductResponse created = createFor("Ancien nom", "merchant-1");

        ProductRequest updateReq = new ProductRequest();
        updateReq.setName("Nouveau nom");
        updateReq.setCategory("Nouvelle catégorie");
        updateReq.setDescription("Desc");
        updateReq.setImageUrl("https://example.com/img.png");
        updateReq.setAllergens("Lait");
        updateReq.setIsPerishable(false);
        updateReq.setMerchantId("merchant-pirate");

        ProductResponse updated = productService.updateProduct(created.getId(), updateReq, "merchant-1", false);

        assertEquals("Nouveau nom", updated.getName());
        assertEquals("Nouvelle catégorie", updated.getCategory());
        assertEquals("Desc", updated.getDescription());
        assertEquals("https://example.com/img.png", updated.getImageUrl());
        assertEquals("Lait", updated.getAllergens());
        assertEquals(false, updated.getIsPerishable());
        assertEquals("merchant-1", updated.getMerchantId());
    }

    @Test
    @DisplayName("updateProduct : un champ absent n'écrase pas la valeur existante")
    void updateProduct_shouldKeepFieldsNotProvided() {
        ProductResponse created = createFor("Nom", "merchant-1");

        ProductResponse updated = productService.updateProduct(created.getId(), new ProductRequest(), "merchant-1", false);

        assertEquals("Nom", updated.getName());
        assertEquals("Boulangerie", updated.getCategory());
    }

    @Test
    @DisplayName("updateProduct : un autre marchand ou un appelant inconnu reçoit 403")
    void updateProduct_shouldForbidNonOwner() {
        ProductResponse created = createFor("Pain", "merchant-1");
        Long id = created.getId();

        ResponseStatusException other = assertThrows(ResponseStatusException.class,
                () -> productService.updateProduct(id, new ProductRequest(), "merchant-2", false));
        ResponseStatusException unknown = assertThrows(ResponseStatusException.class,
                () -> productService.updateProduct(id, new ProductRequest(), null, false));

        assertEquals(HttpStatus.FORBIDDEN, other.getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, unknown.getStatusCode());
    }

    @Test
    @DisplayName("updateProduct : un admin peut changer le propriétaire")
    void updateProduct_adminCanChangeOwner() {
        ProductResponse created = createFor("Pain", "merchant-1");

        ProductRequest req = new ProductRequest();
        req.setMerchantId("merchant-9");
        ProductResponse updated = productService.updateProduct(created.getId(), req, null, true);

        assertEquals("merchant-9", updated.getMerchantId());
    }

    @Test
    @DisplayName("updateProduct : 404 si le produit n'existe pas")
    void updateProduct_shouldThrowIfNotFound() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> productService.updateProduct(9999L, new ProductRequest(), "merchant-1", false));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    // ==========================================
    // Test 8 : Suppression
    // ==========================================
    @Test
    @DisplayName("deleteProduct : le propriétaire peut supprimer")
    void deleteProduct_ownerShouldDelete() {
        ProductResponse created = createFor("À supprimer", "merchant-1");

        productService.deleteProduct(created.getId(), "merchant-1", false);

        assertFalse(productRepository.existsById(created.getId()));
    }

    @Test
    @DisplayName("deleteProduct : un admin peut supprimer")
    void deleteProduct_adminShouldDelete() {
        ProductResponse created = createFor("À supprimer", "merchant-1");

        productService.deleteProduct(created.getId(), null, true);

        assertFalse(productRepository.existsById(created.getId()));
    }

    @Test
    @DisplayName("deleteProduct : un autre marchand reçoit 403 et le produit reste")
    void deleteProduct_shouldForbidNonOwner() {
        ProductResponse created = createFor("Pain", "merchant-1");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> productService.deleteProduct(created.getId(), "merchant-2", false));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertTrue(productRepository.existsById(created.getId()));
    }

    // ==========================================
    // Test 9 : Suppression d'un produit inexistant
    // ==========================================
    @Test
    @DisplayName("deleteProduct : doit échouer (404) si le produit n'existe pas")
    void deleteProduct_shouldThrowIfNotFound() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> productService.deleteProduct(9999L, "merchant-1", false));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    // ==========================================
    // 🆕 Contrôle des saisies
    // ==========================================
    private ProductRequest requestWith(String name, String description, String imageUrl) {
        ProductRequest request = new ProductRequest();
        request.setName(name);
        request.setCategory("Boulangerie");
        request.setDescription(description);
        request.setImageUrl(imageUrl);
        request.setMerchantId("merchant-1");
        return request;
    }

    @Test
    @DisplayName("createProduct : nom, description ou allergènes contenant des balises → 400, rien n'est enregistré")
    void createProduct_shouldRejectInjection() {
        ProductRequest htmlName = requestWith("<script>alert(1)</script>", "ok", null);
        ProductRequest htmlDescription = requestWith("Pain", "<img src=x onerror=alert(1)>", null);
        ProductRequest htmlAllergens = requestWith("Pain", "ok", null);
        htmlAllergens.setAllergens("{{7*7}}");
        ProductRequest badMerchant = requestWith("Pain", "ok", null);
        badMerchant.setMerchantId("../../etc");

        for (ProductRequest request : new ProductRequest[]{htmlName, htmlDescription, htmlAllergens, badMerchant}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> productService.createProduct(request));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        }
        assertEquals(0, productRepository.count());
    }

    @Test
    @DisplayName("createProduct : adresse d'image dangereuse (javascript:, data:, http:) → 400 ; https et fichier envoyé acceptés")
    void createProduct_shouldValidateImageUrl() {
        for (String bad : new String[]{"javascript:alert(1)", "data:text/html;base64,PHNjcmlwdD4=", "http://exemple.com/a.png", "ftp://exemple.com/a.png"}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> productService.createProduct(requestWith("Pain", "ok", bad)));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        }

        assertEquals("https://images.unsplash.com/photo-1.jpg",
                productService.createProduct(requestWith("Pain", "ok", "https://images.unsplash.com/photo-1.jpg")).getImageUrl());
        String uploaded = "/api/products/images/3f2b8c1e-1234-4abc-8def-0123456789ab.png";
        assertEquals(uploaded, productService.createProduct(requestWith("Pain 2", "ok", uploaded)).getImageUrl());
    }

    @Test
    @DisplayName("createProduct : nom obligatoire, les espaces superflus sont retirés")
    void createProduct_shouldRequireNameAndTrim() {
        assertThrows(ResponseStatusException.class, () -> productService.createProduct(requestWith("   ", "ok", null)));

        assertEquals("Pain Bio", productService.createProduct(requestWith("  Pain Bio  ", "ok", null)).getName());
    }

    @Test
    @DisplayName("updateProduct : les nouvelles valeurs sont contrôlées comme à la création")
    void updateProduct_shouldValidateInput() {
        ProductResponse created = createFor("Pain", "merchant-1");

        ProductRequest bad = new ProductRequest();
        bad.setName("<b>gras</b>");
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> productService.updateProduct(created.getId(), bad, "merchant-1", false));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertEquals("Pain", productService.getProductById(created.getId()).getName());
    }
}