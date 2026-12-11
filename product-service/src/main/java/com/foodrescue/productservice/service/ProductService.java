package com.foodrescue.productservice.service;

import com.foodrescue.productservice.dto.ProductRequest;
import com.foodrescue.productservice.dto.ProductResponse;
import com.foodrescue.productservice.entity.Product;
import com.foodrescue.productservice.repository.ProductRepository;
import com.foodrescue.productservice.util.InputRules; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus; // ⬅️ AJOUT
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    // ⬇️ AJOUT : contrôle et nettoyage des saisies (liste blanche de caractères, longueurs, URL d'image en https ou fichier envoyé)
    private void validate(ProductRequest request, boolean creating) {
        request.setName(InputRules.label("Nom du produit", request.getName(), 100, creating));
        request.setCategory(InputRules.label("Catégorie", request.getCategory(), 50, false));
        request.setDescription(InputRules.text("Description", request.getDescription(), 1000, false));
        request.setImageUrl(InputRules.imageUrl(request.getImageUrl()));
        request.setAllergens(InputRules.label("Allergènes", request.getAllergens(), 200, false));
        request.setMerchantId(InputRules.identifier("Identifiant du marchand", request.getMerchantId(), false));
    }

    public ProductResponse createProduct(ProductRequest request) {
        validate(request, true);
        Product product = Product.builder()
                .name(request.getName())
                .category(request.getCategory())
                .description(request.getDescription())
                .imageUrl(request.getImageUrl())
                .allergens(request.getAllergens())
                .isPerishable(request.getIsPerishable())
                .merchantId(request.getMerchantId())
                .build();

        Product saved = productRepository.save(product);
        return mapToResponse(saved);
    }

    public List<ProductResponse> getAllProducts() {
        return productRepository.findAll().stream()
                .map(this::mapToResponse)
                .toList();
    }

    public List<ProductResponse> getProductsByMerchant(String merchantId) { // 💡 String (UUID)
        return productRepository.findByMerchantId(merchantId).stream()
                .map(this::mapToResponse)
                .toList();
    }

    public ProductResponse getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Produit introuvable avec l'ID: " + id)); // ⬅️ MODIFIÉ : 404 au lieu de 500
        return mapToResponse(product);
    }

    public List<ProductResponse> getProductsByCategory(String category) {
        return productRepository.findByCategory(category).stream()
                .map(this::mapToResponse)
                .toList();
    }

    // ⬇️ MODIFIÉ : callerId / admin permettent de vérifier que le produit appartient bien au marchand connecté
    public ProductResponse updateProduct(Long id, ProductRequest request, String callerId, boolean admin) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Produit introuvable avec l'ID: " + id));

        assertOwnerOrAdmin(product, callerId, admin);
        validate(request, false); // ⬅️ AJOUT

        if (request.getName() != null) product.setName(request.getName());
        if (request.getCategory() != null) product.setCategory(request.getCategory());
        if (request.getDescription() != null) product.setDescription(request.getDescription());
        if (request.getImageUrl() != null) product.setImageUrl(request.getImageUrl());
        if (request.getAllergens() != null) product.setAllergens(request.getAllergens());
        if (request.getIsPerishable() != null) product.setIsPerishable(request.getIsPerishable());
        // ⬇️ MODIFIÉ : seul un admin peut changer le propriétaire d'un produit
        if (admin && request.getMerchantId() != null) product.setMerchantId(request.getMerchantId());

        Product updated = productRepository.save(product);
        return mapToResponse(updated);
    }

    public void deleteProduct(Long id, String callerId, boolean admin) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Produit introuvable avec l'ID: " + id));

        assertOwnerOrAdmin(product, callerId, admin);

        productRepository.deleteById(id);
    }

    // ⬇️ AJOUT : un marchand ne modifie / supprime que ses propres produits
    private void assertOwnerOrAdmin(Product product, String callerId, boolean admin) {
        if (admin) {
            return;
        }
        if (callerId == null || !callerId.equals(product.getMerchantId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce produit ne vous appartient pas.");
        }
    }

    private ProductResponse mapToResponse(Product product) {
        return ProductResponse.builder()
                .id(product.getId())
                .name(product.getName())
                .category(product.getCategory())
                .description(product.getDescription())
                .imageUrl(product.getImageUrl())
                .allergens(product.getAllergens())
                .isPerishable(product.getIsPerishable())
                .merchantId(product.getMerchantId())
                .createdAt(product.getCreatedAt())
                .build();
    }
}