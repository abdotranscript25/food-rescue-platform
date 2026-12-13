package com.foodrescue.productservice.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class InputRulesTest {

    private static void assertBadRequest(Runnable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(400, ex.getStatusCode().value());
        assertNotNull(ex.getReason());
    }

    @Test
    @DisplayName("name : accepte lettres accentuées, apostrophes et tirets ; nettoie les espaces")
    void name_shouldAcceptValidNames() {
        assertEquals("Jean-Pierre", InputRules.name("Prénom", "  Jean-Pierre ", true));
        assertEquals("O'Brien", InputRules.name("Nom", "O'Brien", true));
        assertEquals("Hélène", InputRules.name("Prénom", "Hélène", true));
        assertEquals("Amine", InputRules.name("Prénom", "Amine", false));
    }

    @Test
    @DisplayName("name : refuse chiffres, balises, symboles et valeurs trop longues")
    void name_shouldRejectInvalidNames() {
        assertBadRequest(() -> InputRules.name("Prénom", "Bob123", true));
        assertBadRequest(() -> InputRules.name("Prénom", "<script>alert(1)</script>", true));
        assertBadRequest(() -> InputRules.name("Prénom", "Robert'); DROP TABLE users;--", true));
        assertBadRequest(() -> InputRules.name("Prénom", "A".repeat(61), true));
    }

    @Test
    @DisplayName("name : champ vide → obligatoire ou null")
    void name_shouldHandleEmpty() {
        assertBadRequest(() -> InputRules.name("Prénom", "   ", true));
        assertBadRequest(() -> InputRules.name("Prénom", null, true));
        assertNull(InputRules.name("Prénom", "  ", false));
        assertNull(InputRules.name("Prénom", null, false));
    }

    @Test
    @DisplayName("email : format valide et longueur bornée")
    void email_shouldValidate() {
        assertEquals("alice@test.com", InputRules.email("E-mail", " alice@test.com ", true));
        assertEquals("a.b+c@mail.example.co", InputRules.email("E-mail", "a.b+c@mail.example.co", true));
        assertBadRequest(() -> InputRules.email("E-mail", "alice", true));
        assertBadRequest(() -> InputRules.email("E-mail", "alice@test", true));
        assertBadRequest(() -> InputRules.email("E-mail", "a b@test.com", true));
        assertBadRequest(() -> InputRules.email("E-mail", "<a@test.com>", true));
        assertBadRequest(() -> InputRules.email("E-mail", "a".repeat(250) + "@test.com", true));
        assertBadRequest(() -> InputRules.email("E-mail", null, true));
        assertNull(InputRules.email("E-mail", "", false));
    }

    @Test
    @DisplayName("phone : chiffres, +, espaces, points, tirets, parenthèses")
    void phone_shouldValidate() {
        assertEquals("+212 6 12 34 56 78", InputRules.phone("Téléphone", "+212 6 12 34 56 78", false));
        assertEquals("0612345678", InputRules.phone("Téléphone", "0612345678", true));
        assertBadRequest(() -> InputRules.phone("Téléphone", "abc", true));
        assertBadRequest(() -> InputRules.phone("Téléphone", "12", true));
        assertBadRequest(() -> InputRules.phone("Téléphone", "0612345678; rm -rf", true));
        assertNull(InputRules.phone("Téléphone", null, false));
        assertBadRequest(() -> InputRules.phone("Téléphone", null, true));
    }

    @Test
    @DisplayName("label : accepte la ponctuation courante, refuse < > { } et les dépassements")
    void label_shouldValidate() {
        assertEquals("12 rue d'Agadir, N°3 (Gueliz)", InputRules.label("Adresse", "12 rue d'Agadir, N°3 (Gueliz)", 200, true));
        assertEquals("Pain & viennoiseries 50%", InputRules.label("Titre", "Pain & viennoiseries 50%", 100, true));
        assertBadRequest(() -> InputRules.label("Titre", "<b>gras</b>", 100, true));
        assertBadRequest(() -> InputRules.label("Titre", "a{{7*7}}", 100, true));
        assertBadRequest(() -> InputRules.label("Titre", "-commence mal", 100, true));
        assertBadRequest(() -> InputRules.label("Titre", "a".repeat(101), 100, true));
        assertBadRequest(() -> InputRules.label("Titre", "", 100, true));
        assertNull(InputRules.label("Titre", null, 100, false));
    }

    @Test
    @DisplayName("text : texte libre sans < > ni caractères de contrôle")
    void text_shouldValidate() {
        assertEquals("Pain frais, sans conservateur !\nÀ récupérer avant 20h.", InputRules.text("Description", "Pain frais, sans conservateur !\nÀ récupérer avant 20h.", 500, true));
        assertBadRequest(() -> InputRules.text("Description", "<script>alert(1)</script>", 500, true));
        assertBadRequest(() -> InputRules.text("Description", "ligne\u0000nulle", 500, true));
        assertBadRequest(() -> InputRules.text("Description", "a".repeat(501), 500, true));
        assertBadRequest(() -> InputRules.text("Description", null, 500, true));
        assertNull(InputRules.text("Description", "  ", 500, false));
    }

    @Test
    @DisplayName("identifier : UUID ou identifiant simple, rien d'autre")
    void identifier_shouldValidate() {
        assertEquals("merchant-uuid-123", InputRules.identifier("Identifiant", "merchant-uuid-123", true));
        assertEquals("3f2b8c1e-aaaa-bbbb-cccc-0123456789ab", InputRules.identifier("Identifiant", "3f2b8c1e-aaaa-bbbb-cccc-0123456789ab", true));
        assertBadRequest(() -> InputRules.identifier("Identifiant", "../../etc/passwd", true));
        assertBadRequest(() -> InputRules.identifier("Identifiant", "a b", true));
        assertBadRequest(() -> InputRules.identifier("Identifiant", null, true));
        assertNull(InputRules.identifier("Identifiant", null, false));
    }

    @Test
    @DisplayName("latitude / longitude : bornes géographiques")
    void coordinates_shouldBeBounded() {
        assertEquals(31.63, InputRules.latitude("Latitude", 31.63));
        assertNull(InputRules.latitude("Latitude", null));
        assertEquals(-8.0, InputRules.longitude("Longitude", -8.0));
        assertNull(InputRules.longitude("Longitude", null));
        assertBadRequest(() -> InputRules.latitude("Latitude", 91.0));
        assertBadRequest(() -> InputRules.latitude("Latitude", Double.NaN));
        assertBadRequest(() -> InputRules.longitude("Longitude", -181.0));
        assertBadRequest(() -> InputRules.longitude("Longitude", Double.POSITIVE_INFINITY));
    }

    @Test
    @DisplayName("intInRange : bornes incluses")
    void intInRange_shouldBeBounded() {
        assertEquals(5, InputRules.intInRange("Quantité", 5, 1, 10));
        assertEquals(1, InputRules.intInRange("Quantité", 1, 1, 10));
        assertEquals(10, InputRules.intInRange("Quantité", 10, 1, 10));
        assertNull(InputRules.intInRange("Quantité", null, 1, 10));
        assertBadRequest(() -> InputRules.intInRange("Quantité", 0, 1, 10));
        assertBadRequest(() -> InputRules.intInRange("Quantité", 11, 1, 10));
    }

    @Test
    @DisplayName("money : strictement positif et plafonné")
    void money_shouldBePositiveAndCapped() {
        BigDecimal max = new BigDecimal("100000");
        assertEquals(new BigDecimal("12.50"), InputRules.money("Prix", new BigDecimal("12.50"), max));
        assertNull(InputRules.money("Prix", null, max));
        assertBadRequest(() -> InputRules.money("Prix", BigDecimal.ZERO, max));
        assertBadRequest(() -> InputRules.money("Prix", new BigDecimal("-1"), max));
        assertBadRequest(() -> InputRules.money("Prix", new BigDecimal("100001"), max));
    }

    @Test
    @DisplayName("oneOf : liste blanche, insensible à la casse, renvoie la valeur canonique")
    void oneOf_shouldUseWhitelist() {
        Set<String> allowed = Set.of("MOTO", "VELO");
        assertEquals("MOTO", InputRules.oneOf("Véhicule", " moto ", allowed, true));
        assertNull(InputRules.oneOf("Véhicule", null, allowed, false));
        assertBadRequest(() -> InputRules.oneOf("Véhicule", "FUSEE", allowed, true));
        assertBadRequest(() -> InputRules.oneOf("Véhicule", "", allowed, true));
    }

    @Test
    @DisplayName("imageUrl : https:// ou fichier envoyé ; jamais javascript:, data:, http:")
    void imageUrl_shouldValidate() {
        assertNull(InputRules.imageUrl(null));
        assertNull(InputRules.imageUrl("   "));
        assertEquals("https://images.unsplash.com/photo-1.jpg?w=400", InputRules.imageUrl("https://images.unsplash.com/photo-1.jpg?w=400"));
        String local = "/api/products/images/3f2b8c1e-1234-4abc-8def-0123456789ab.png";
        assertEquals(local, InputRules.imageUrl(local));
        assertBadRequest(() -> InputRules.imageUrl("javascript:alert(1)"));
        assertBadRequest(() -> InputRules.imageUrl("data:image/svg+xml;base64,PHN2Zz4="));
        assertBadRequest(() -> InputRules.imageUrl("http://exemple.com/a.png"));
        assertBadRequest(() -> InputRules.imageUrl("https://user:pass@exemple.com/a.png"));
        assertBadRequest(() -> InputRules.imageUrl("https:///sans-hote.png"));
        assertBadRequest(() -> InputRules.imageUrl("https://exemple.com/a b.png"));
        assertBadRequest(() -> InputRules.imageUrl("/api/products/images/../../secret.png"));
        assertBadRequest(() -> InputRules.imageUrl("https://exemple.com/" + "a".repeat(500)));
    }
}