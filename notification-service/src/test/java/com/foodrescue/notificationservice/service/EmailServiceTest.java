package com.foodrescue.notificationservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// ⬇️ MODIFIÉ : Plus de @SpringBootTest, on utilise Mockito pur
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private EmailService emailService;

    // ==========================================
    // Test 1 : Envoi d'un email réussi
    // ==========================================
    @Test
    void sendEmail_shouldSendViaMailSender() {
        String to = "alice@test.com";
        String subject = "Test Subject";
        String body = "Test Body";

        emailService.sendEmail(to, subject, body);

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(1)).send(messageCaptor.capture());

        SimpleMailMessage capturedMessage = messageCaptor.getValue();
        assertNotNull(capturedMessage);
        assertNotNull(capturedMessage.getTo());
        assertEquals(to, capturedMessage.getTo()[0]);
        assertEquals(subject, capturedMessage.getSubject());
        assertEquals(body, capturedMessage.getText());
    }

    // ==========================================
    // Test 2 : Fallback si l'envoi échoue
    // ==========================================
    @Test
    void sendEmail_shouldFallbackOnSmtpFailure() {
        doThrow(new RuntimeException("SMTP connection refused"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        assertDoesNotThrow(() ->
                emailService.sendEmail("bob@test.com", "Test", "Content")
        );

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    // ==========================================
    // Test 3 : Envoi avec email null (cas limite)
    // ==========================================
    @Test
    void sendEmail_shouldHandleEmptyBody() {
        emailService.sendEmail("test@test.com", "Subject", "");

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    // ==========================================
    // Tests 4 et 5 : aucune donnée personnelle dans les journaux (SCRUM-63)
    // ==========================================
    @Test
    void sendEmail_shouldNotLogPersonalDataOnSuccess(CapturedOutput journaux) {
        emailService.sendEmail("alice@test.com", "Sujet privé", "Contenu privé");

        assertTrue(journaux.getAll().contains("E-mail envoyé avec succès"));
        assertNoPersonalData(journaux);
    }

    @Test
    void sendEmail_shouldNotLogPersonalDataOnFailure(CapturedOutput journaux) {
        // Les serveurs SMTP recopient souvent l'adresse refusée dans leur message d'erreur
        doThrow(new MailSendException("Échec", new IllegalStateException("550 <alice@test.com> refusé")))
                .when(mailSender).send(any(SimpleMailMessage.class));

        emailService.sendEmail("alice@test.com", "Sujet privé", "Contenu privé");

        // Le type de l'erreur reste visible pour le dépannage
        assertTrue(journaux.getAll().contains("MailSendException"));
        assertTrue(journaux.getAll().contains("IllegalStateException"));
        assertNoPersonalData(journaux);
    }

    private static void assertNoPersonalData(CapturedOutput journaux) {
        assertFalse(journaux.getAll().contains("alice@test.com"));
        assertFalse(journaux.getAll().contains("Sujet privé"));
        assertFalse(journaux.getAll().contains("Contenu privé"));
    }
}
