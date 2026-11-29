package com.foodrescue.notificationservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// ⬇️ MODIFIÉ : Plus de @SpringBootTest, on utilise Mockito pur
@ExtendWith(MockitoExtension.class)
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
}