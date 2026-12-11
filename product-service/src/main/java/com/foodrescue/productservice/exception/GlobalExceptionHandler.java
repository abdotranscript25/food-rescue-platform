package com.foodrescue.productservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

// ⬇️ AJOUT : renvoie le message métier (champ "message") au frontend, sans exposer les erreurs techniques inattendues
// (celles-ci gardent le comportement par défaut de Spring). Couvre aussi les saisies invalides (400).
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String message) {
        return body(status.value(), status, message);
    }

    private static ResponseEntity<Map<String, Object>> body(int code, org.springframework.http.HttpStatusCode status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", code);
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
        return body(ex.getStatusCode().value(), ex.getStatusCode(), ex.getReason() != null ? ex.getReason() : "Erreur.");
    }

    // Validation @Valid : on renvoie le premier champ en erreur
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        FieldError first = ex.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = first == null
                ? "Les données envoyées sont invalides."
                : "Le champ « " + first.getField() + " » est invalide" + (first.getDefaultMessage() != null ? " : " + first.getDefaultMessage() : ".");
        return body(HttpStatus.BAD_REQUEST, message);
    }

    // JSON mal formé, type incorrect (texte à la place d'un nombre...), valeur d'énumération inconnue
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadable(HttpMessageNotReadableException ex) {
        return body(HttpStatus.BAD_REQUEST, "Requête invalide : le format des données envoyées est incorrect.");
    }

    // Paramètre d'URL du mauvais type (ex : /api/offers/abc)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return body(HttpStatus.BAD_REQUEST, "Paramètre « " + ex.getName() + " » invalide.");
    }

    // Fichier plus gros que la limite autorisée par le serveur
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleTooLarge(MaxUploadSizeExceededException ex) {
        return body(HttpStatus.PAYLOAD_TOO_LARGE, "Fichier trop volumineux.");
    }

}