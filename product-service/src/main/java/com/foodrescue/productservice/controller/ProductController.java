package com.foodrescue.productservice.controller;

import com.foodrescue.productservice.dto.ProductRequest;
import com.foodrescue.productservice.dto.ProductResponse;
import com.foodrescue.productservice.security.JwtUtils; // ⬅️ AJOUT
import com.foodrescue.productservice.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication; // ⬅️ AJOUT
import org.springframework.security.core.GrantedAuthority; // ⬅️ AJOUT
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.util.List;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;
    private final JwtUtils jwtUtils; // ⬅️ AJOUT

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(
            @Valid @RequestBody ProductRequest request,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : un marchand ne crée des produits que pour son propre compte (l'identifiant du corps de requête n'est pas fiable)
        if (!isAdmin(authentication)) {
            String callerId = extractCallerId(authHeader);
            if (callerId == null) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Impossible d'identifier le marchand connecté.");
            }
            if (request.getMerchantId() != null && !request.getMerchantId().isBlank()
                    && !callerId.equals(request.getMerchantId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez créer des produits que pour votre propre compte.");
            }
            request.setMerchantId(callerId);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.createProduct(request));
    }

    @GetMapping
    public ResponseEntity<List<ProductResponse>> getAllProducts() {
        return ResponseEntity.ok(productService.getAllProducts());
    }

    @GetMapping("/merchant/{merchantId}")
    public ResponseEntity<List<ProductResponse>> getProductsByMerchant(@PathVariable String merchantId) { // 💡 String (UUID)
        return ResponseEntity.ok(productService.getProductsByMerchant(merchantId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getProductById(@PathVariable Long id) {
        return ResponseEntity.ok(productService.getProductById(id));
    }

    @GetMapping("/category/{category}")
    public ResponseEntity<List<ProductResponse>> getProductsByCategory(@PathVariable String category) {
        return ResponseEntity.ok(productService.getProductsByCategory(category));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductResponse> updateProduct(
            @PathVariable Long id,
            @Valid @RequestBody ProductRequest request,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : seul le marchand propriétaire (ou un admin) peut modifier un produit
        return ResponseEntity.ok(productService.updateProduct(id, request, extractCallerId(authHeader), isAdmin(authentication)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(
            @PathVariable Long id,
            Authentication authentication, // ⬅️ AJOUT
            @RequestHeader(value = "Authorization", required = false) String authHeader // ⬅️ AJOUT
    ) {
        // ⬇️ AJOUT : seul le marchand propriétaire (ou un admin) peut supprimer un produit
        productService.deleteProduct(id, extractCallerId(authHeader), isAdmin(authentication));
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // SÉCURITÉ (⬇️ AJOUT)
    // ==========================================
    private boolean isAdmin(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            String authority = granted.getAuthority();
            if ("ROLE_ADMIN".equals(authority) || "ADMIN".equals(authority)) {
                return true;
            }
        }
        return false;
    }

    private String extractCallerId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return jwtUtils.getUserIdFromJwtToken(authHeader.substring(7));
        }
        return null;
    }
}
