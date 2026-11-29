package com.foodrescue.authservice.entity;

public enum Role {
    CONSUMER,   // Client qui réserve des offres
    MERCHANT,   // Commerçant qui publie des offres
    DRIVER,     // Livreur qui effectue les livraisons
    ADMIN       // Administrateur de la plateforme
}