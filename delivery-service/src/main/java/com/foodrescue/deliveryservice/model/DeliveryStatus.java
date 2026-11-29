package com.foodrescue.deliveryservice.model;

public enum DeliveryStatus {
    PENDING,       // En attente d'un livreur
    ASSIGNED,      // Un livreur a accepté
    PICKED_UP,     // Le livreur a récupéré le colis
    DELIVERED,     // Livré au consommateur
    CANCELLED      // Annulé
}