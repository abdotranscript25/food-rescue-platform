package com.foodrescue.productservice.util; // ⚠️ Adaptez le package (userservice, offerservice, productservice)

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.URI;
import java.text.Normalizer;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Règles de validation des saisies (défense en profondeur contre les injections : XSS, en-têtes, journaux, données aberrantes).
 * Principe : liste blanche de caractères + longueurs bornées + normalisation Unicode. Les requêtes SQL, elles, restent
 * paramétrées par JPA (jamais de concaténation). Chaque méthode renvoie la valeur nettoyée ou lève une erreur 400 lisible.
 */
public final class InputRules {

    private InputRules() {
    }

    // ⬇️ AJOUT // NOSONAR pour ignorer les faux positifs liés au ReDoS
    private static final Pattern NAME = Pattern.compile("^\\p{L}[\\p{L}\\p{M}'’ .-]{0,59}$"); // NOSONAR
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,24}$"); // NOSONAR
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9][0-9 ().-]{5,19}$"); // NOSONAR
    private static final Pattern LABEL = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M} .,'’°#/()&+%!:_-]*$"); // NOSONAR
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9._-]{1,64}$"); // NOSONAR
    private static final Pattern FORBIDDEN_IN_TEXT = Pattern.compile("[<>\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]"); // NOSONAR
    private static final Pattern LOCAL_IMAGE = Pattern.compile(
            "^/api/products/images/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)$"); // NOSONAR

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    // Texte nettoyé : espaces de début/fin retirés, forme Unicode canonique (NFC) ; null si vide
    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = Normalizer.normalize(value.trim(), Normalizer.Form.NFC);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String missing(String field, boolean required) {
        if (required) {
            throw bad("Le champ « " + field + " » est obligatoire.");
        }
        return null;
    }

    public static String name(String field, String value, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        if (v.length() > 60 || !NAME.matcher(v).matches()) {
            throw bad("Le champ « " + field + " » n'est pas valide (lettres, espaces, apostrophes et tirets, 60 caractères maximum).");
        }
        return v;
    }

    public static String email(String field, String value, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        if (v.length() > 254 || !EMAIL.matcher(v).matches()) {
            throw bad("Le champ « " + field + " » doit être une adresse e-mail valide.");
        }
        return v;
    }

    public static String phone(String field, String value, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        if (!PHONE.matcher(v).matches()) {
            throw bad("Le champ « " + field + " » n'est pas un numéro de téléphone valide.");
        }
        return v;
    }

    // Libellé court : titre, nom de produit, adresse, ville, allergènes...
    public static String label(String field, String value, int maxLength, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        if (v.length() > maxLength || !LABEL.matcher(v).matches()) {
            throw bad("Le champ « " + field + " » contient des caractères non autorisés ou dépasse " + maxLength + " caractères.");
        }
        return v;
    }

    // Texte libre (descriptions, commentaires) : tout est permis sauf < > et les caractères de contrôle
    public static String text(String field, String value, int maxLength, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        if (v.length() > maxLength) {
            throw bad("Le champ « " + field + " » ne doit pas dépasser " + maxLength + " caractères.");
        }
        if (FORBIDDEN_IN_TEXT.matcher(v).find()) {
            throw bad("Le champ « " + field + " » contient des caractères non autorisés (< > ou caractères de contrôle).");
        }
        return v;
    }

    public static String identifier(String field, String value, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        if (!IDENTIFIER.matcher(v).matches()) {
            throw bad("Le champ « " + field + " » n'est pas un identifiant valide.");
        }
        return v;
    }

    public static Double latitude(String field, Double value) {
        if (value != null && (value.isNaN() || value.isInfinite() || value < -90 || value > 90)) {
            throw bad("Le champ « " + field + " » doit être compris entre -90 et 90.");
        }
        return value;
    }

    public static Double longitude(String field, Double value) {
        if (value != null && (value.isNaN() || value.isInfinite() || value < -180 || value > 180)) {
            throw bad("Le champ « " + field + " » doit être compris entre -180 et 180.");
        }
        return value;
    }

    public static Integer intInRange(String field, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw bad("Le champ « " + field + " » doit être compris entre " + min + " et " + max + ".");
        }
        return value;
    }

    public static BigDecimal money(String field, BigDecimal value, BigDecimal max) {
        if (value != null && (value.signum() <= 0 || value.compareTo(max) > 0)) {
            throw bad("Le champ « " + field + " » doit être un montant positif (maximum " + max.toPlainString() + ").");
        }
        return value;
    }

    public static String oneOf(String field, String value, Set<String> allowed, boolean required) {
        String v = clean(value);
        if (v == null) {
            return missing(field, required);
        }
        for (String candidate : allowed) {
            if (candidate.equalsIgnoreCase(v)) {
                return candidate;
            }
        }
        throw bad("Le champ « " + field + " » doit valoir l'une des valeurs suivantes : " + String.join(", ", allowed) + ".");
    }

    // Image d'un produit : soit un fichier envoyé à notre serveur, soit une adresse https:// (jamais javascript:, data:, http:)
    public static String imageUrl(String value) {
        String v = clean(value);
        if (v == null) {
            return null;
        }
        if (v.length() > 500) {
            throw bad("L'adresse de l'image est trop longue (500 caractères maximum).");
        }
        if (LOCAL_IMAGE.matcher(v).matches()) {
            return v;
        }
        try {
            URI uri = URI.create(v);
            boolean https = "https".equalsIgnoreCase(uri.getScheme());
            boolean hasHost = uri.getHost() != null && !uri.getHost().isBlank();
            if (https && hasHost && uri.getUserInfo() == null) {
                return v;
            }
        } catch (IllegalArgumentException ignored) {
            // adresse mal formée : refusée ci-dessous
        }
        throw bad("L'adresse de l'image doit commencer par https:// (ou provenir d'un fichier envoyé).");
    }
}