package com.foodrescue.authservice.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

// ⬇️ AJOUT : renvoie le message métier (champ "message") des ResponseStatusException au frontend
// (ex : « Un utilisateur avec cet email existe déjà. », « Trop de tentatives échouées... »),
// sans exposer les erreurs techniques inattendues (celles-ci gardent le comportement par défaut de Spring).
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", ex.getStatusCode().value());
        body.put("message", ex.getReason() != null ? ex.getReason() : "Erreur.");
        return ResponseEntity.status(ex.getStatusCode()).body(body);
    }
}