package com.foodrescue.authservice.util;

import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.exceptions.CodeGenerationException;
import org.springframework.stereotype.Component;

/**
 * Helper de test pour générer des codes TOTP valides.
 * NE DOIT PAS être utilisé en production.
 *
 * Ce fichier est dans src/test → il n'est PAS inclus dans le JAR final.
 * Il est uniquement utilisé pendant l'exécution des tests unitaires.
 */
@Component
public class TestMfaHelper {

    private final DefaultCodeGenerator generator =
            new DefaultCodeGenerator(HashingAlgorithm.SHA1, 6);

    /**
     * Génère le code TOTP d'une fenêtre de 30 secondes, identique à celui de Google Authenticator.
     *
     * @param secret Le secret TOTP (Base32, ex: "JBSWY3DPEHPK3PXP")
     * @param window Le numéro de la fenêtre (voir currentWindow)
     */
    public String codeForWindow(String secret, long window) {
        try {
            return generator.generate(secret, window);
        } catch (CodeGenerationException e) {
            throw new RuntimeException("Erreur génération code TOTP", e);
        }
    }

    /**
     * Numéro de la fenêtre actuelle. Attend la suivante s'il reste moins de 8 secondes,
     * pour qu'un test ne change pas de fenêtre en cours de route.
     */
    public long currentWindow() {
        long remaining = 30_000 - System.currentTimeMillis() % 30_000;
        if (remaining < 8_000) {
            try {
                Thread.sleep(remaining + 50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return System.currentTimeMillis() / 30_000;
    }
}
