package com.foodrescue.notificationservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    public void sendEmail(String to, String subject, String body) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);

            mailSender.send(message);
            log.info("E-mail envoyé avec succès.");
        } catch (Exception e) {
            // Ni adresse, ni sujet, ni contenu dans les journaux (SCRUM-63). On n'écrit que le type de l'erreur :
            // le message renvoyé par le serveur SMTP peut contenir l'adresse du destinataire.
            // Le numéro de réservation est déjà écrit juste avant par NotificationListener.
            log.warn("E-mail non envoyé ({}, cause : {}).", e.getClass().getSimpleName(), causePrincipale(e));
        }
    }

    // Type de la première erreur de la chaîne, par exemple ConnectException ou AuthenticationFailedException
    private static String causePrincipale(Throwable erreur) {
        return NestedExceptionUtils.getMostSpecificCause(erreur).getClass().getSimpleName();
    }
}
