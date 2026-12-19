package com.foodrescue.authservice.service;

import com.foodrescue.authservice.util.TestMfaHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.*;

class MfaServiceTest {

    private final TestMfaHelper helper = new TestMfaHelper();
    private MfaService mfaService;
    private String secret;

    @BeforeEach
    void setUp() {
        mfaService = new MfaService();
        ReflectionTestUtils.setField(mfaService, "period", 30);
        secret = mfaService.generateNewSecret();
    }

    @Test
    @DisplayName("Code : fenêtre précédente, actuelle et suivante reconnues, les autres refusées")
    void findCodeWindow_shouldReturnMatchingWindow() {
        long window = helper.currentWindow();
        for (long w = window - 1; w <= window + 1; w++) {
            assertEquals(OptionalLong.of(w), mfaService.findCodeWindow(secret, helper.codeForWindow(secret, w)));
        }
        assertTrue(mfaService.findCodeWindow(secret, helper.codeForWindow(secret, window - 2)).isEmpty());
        assertTrue(mfaService.findCodeWindow(secret, helper.codeForWindow(secret, window + 2)).isEmpty());
    }

    @Test
    @DisplayName("Code : valeurs absentes, vides ou non numériques refusées sans erreur")
    void findCodeWindow_shouldRejectMissingOrMalformedValues() {
        assertTrue(mfaService.findCodeWindow(null, "123456").isEmpty());
        assertTrue(mfaService.findCodeWindow(secret, null).isEmpty());
        assertTrue(mfaService.findCodeWindow(secret, " ").isEmpty());
        assertTrue(mfaService.findCodeWindow(secret, "abcdef").isEmpty());
        assertTrue(mfaService.findCodeWindow("", "123456").isEmpty());
    }
}
