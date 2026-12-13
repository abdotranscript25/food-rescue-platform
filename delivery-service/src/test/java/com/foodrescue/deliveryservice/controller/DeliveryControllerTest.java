package com.foodrescue.deliveryservice.controller;

import com.foodrescue.deliveryservice.model.Delivery;
import com.foodrescue.deliveryservice.model.DeliveryStatus;
import com.foodrescue.deliveryservice.security.JwtService;
import com.foodrescue.deliveryservice.service.DeliveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeliveryControllerTest {

    private static final String BEARER = "Bearer fake-jwt";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DeliveryService deliveryService;

    @MockitoBean
    private JwtService jwtService;

    private Delivery delivery;

    @BeforeEach
    void setUp() {
        delivery = Delivery.builder()
                .id(1L)
                .reservationId(100L)
                .consumerId("consumer-1")
                .merchantId("merchant-1")
                .status(DeliveryStatus.PENDING)
                .build();
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("GET /available : doit retourner les livraisons (ROLE_DRIVER)")
    void getAvailable_ShouldReturnList() throws Exception {
        when(deliveryService.getAvailableDeliveries()).thenReturn(Collections.singletonList(delivery));

        mockMvc.perform(get("/api/deliveries/available"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("GET /available : doit échouer pour un client (403)")
    void getAvailable_ShouldFailForConsumer() throws Exception {
        mockMvc.perform(get("/api/deliveries/available"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("GET /driver : doit extraire l'ID du token et retourner les livraisons")
    void getDriverDeliveries_ShouldExtractToken() throws Exception {
        when(jwtService.extractUserId("fake-jwt")).thenReturn("driver-123");
        when(deliveryService.getDriverDeliveries("driver-123")).thenReturn(Collections.singletonList(delivery));

        mockMvc.perform(get("/api/deliveries/driver")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("POST /{id}/accept : doit accepter la livraison")
    void acceptDelivery_ShouldReturnOk() throws Exception {
        when(jwtService.extractUserId("fake-jwt")).thenReturn("driver-123");
        when(deliveryService.acceptDelivery(anyLong(), any())).thenReturn(delivery);

        mockMvc.perform(post("/api/deliveries/1/accept")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("POST /{id}/accept : le message du serveur est renvoyé si la course est déjà prise (409)")
    void acceptDelivery_ShouldReturnConflictMessage() throws Exception {
        when(jwtService.extractUserId("fake-jwt")).thenReturn("driver-123");
        when(deliveryService.acceptDelivery(anyLong(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Cette livraison a déjà été prise en charge."));

        mockMvc.perform(post("/api/deliveries/1/accept")
                        .header("Authorization", BEARER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cette livraison a déjà été prise en charge."));
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("POST /{id}/accept : interdit à un client")
    void acceptDelivery_ShouldBeForbiddenForConsumer() throws Exception {
        mockMvc.perform(post("/api/deliveries/1/accept")
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("PUT /{id}/status : le livreur connecté met à jour le statut")
    void updateStatus_ShouldReturnOk() throws Exception {
        when(jwtService.extractUserId("fake-jwt")).thenReturn("driver-123");
        when(deliveryService.updateStatus(anyLong(), any(), any())).thenReturn(delivery);

        mockMvc.perform(put("/api/deliveries/1/status")
                        .param("status", "DELIVERED")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk());

        verify(deliveryService).updateStatus(eq(1L), eq(DeliveryStatus.DELIVERED), eq("driver-123"));
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("PUT /{id}/status : 403 si la course n'est pas assignée à ce livreur")
    void updateStatus_ShouldReturn403ForOtherDriver() throws Exception {
        when(jwtService.extractUserId("fake-jwt")).thenReturn("intrus");
        when(deliveryService.updateStatus(anyLong(), any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette course ne vous est pas assignée."));

        mockMvc.perform(put("/api/deliveries/1/status")
                        .param("status", "DELIVERED")
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Cette course ne vous est pas assignée."));
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("GET /reservation/{id} : le client concerné peut consulter la livraison")
    void getByReservation_ShouldReturnOkForConsumer() throws Exception {
        when(deliveryService.getDeliveryByReservationId(100L)).thenReturn(Optional.of(delivery));
        when(jwtService.extractUserId("fake-jwt")).thenReturn("consumer-1");

        mockMvc.perform(get("/api/deliveries/reservation/100")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value(100));
    }

    @Test
    @WithMockUser(authorities = "ROLE_MERCHANT")
    @DisplayName("GET /reservation/{id} : le commerçant concerné peut consulter la livraison")
    void getByReservation_ShouldReturnOkForMerchant() throws Exception {
        when(deliveryService.getDeliveryByReservationId(100L)).thenReturn(Optional.of(delivery));
        when(jwtService.extractUserId("fake-jwt")).thenReturn("merchant-1");

        mockMvc.perform(get("/api/deliveries/reservation/100")
                        .header("Authorization", BEARER))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("GET /reservation/{id} : un autre utilisateur reçoit 403")
    void getByReservation_ShouldReturn403ForOtherUser() throws Exception {
        when(deliveryService.getDeliveryByReservationId(100L)).thenReturn(Optional.of(delivery));
        when(jwtService.extractUserId("fake-jwt")).thenReturn("quelqu-un-d-autre");

        mockMvc.perform(get("/api/deliveries/reservation/100")
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Accès refusé : cette livraison ne vous concerne pas."));
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("GET /reservation/{id} : 403 sans token exploitable")
    void getByReservation_ShouldReturn403WithoutToken() throws Exception {
        when(deliveryService.getDeliveryByReservationId(100L)).thenReturn(Optional.of(delivery));

        mockMvc.perform(get("/api/deliveries/reservation/100"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("GET /reservation/{id} : 403 si le token est illisible")
    void getByReservation_ShouldReturn403WhenTokenUnreadable() throws Exception {
        when(deliveryService.getDeliveryByReservationId(100L)).thenReturn(Optional.of(delivery));
        when(jwtService.extractUserId("fake-jwt")).thenThrow(new RuntimeException("token invalide"));

        mockMvc.perform(get("/api/deliveries/reservation/100")
                        .header("Authorization", BEARER))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "ROLE_ADMIN")
    @DisplayName("GET /reservation/{id} : un ADMIN peut toujours consulter")
    void getByReservation_ShouldReturnOkForAdmin() throws Exception {
        when(deliveryService.getDeliveryByReservationId(100L)).thenReturn(Optional.of(delivery));

        mockMvc.perform(get("/api/deliveries/reservation/100"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(authorities = "ROLE_CONSUMER")
    @DisplayName("GET /reservation/{id} : doit retourner 404 si absente")
    void getByReservation_ShouldReturn404() throws Exception {
        when(deliveryService.getDeliveryByReservationId(999L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/deliveries/reservation/999"))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // 🆕 VIE PRIVÉE : aperçu d'une course avant acceptation
    // ==========================================

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("GET /available : adresse du client approximative, coordonnées arrondies, pas d'identifiant client")
    void getAvailable_ShouldMaskCustomerDetails() throws Exception {
        Delivery exact = Delivery.builder()
                .id(5L).reservationId(500L)
                .consumerId("consumer-secret").merchantId("merchant-secret")
                .status(DeliveryStatus.PENDING)
                .pickupAddress("Boulangerie Atlas, Gueliz, Marrakech")
                .pickupLatitude(31.63456).pickupLongitude(-8.00912)
                .deliveryAddress("12, Rue Ibn Sina, Gueliz, Marrakech, Maroc")
                .deliveryLatitude(31.63456).deliveryLongitude(-8.00912)
                .build();
        when(deliveryService.getAvailableDeliveries()).thenReturn(Collections.singletonList(exact));

        mockMvc.perform(get("/api/deliveries/available"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(5))
                .andExpect(jsonPath("$[0].deliveryAddress").value("Gueliz, Marrakech, Maroc"))
                .andExpect(jsonPath("$[0].deliveryLatitude").value(31.63))
                .andExpect(jsonPath("$[0].deliveryLongitude").value(-8.01))
                .andExpect(jsonPath("$[0].pickupAddress").value("Boulangerie Atlas, Gueliz, Marrakech"))
                .andExpect(jsonPath("$[0].consumerId").doesNotExist())
                .andExpect(jsonPath("$[0].merchantId").doesNotExist());
    }

    @Test
    @WithMockUser(authorities = "ROLE_DRIVER")
    @DisplayName("GET /available : adresse trop courte ou absente → message générique, coordonnées absentes tolérées")
    void getAvailable_ShouldHandleShortOrMissingAddress() throws Exception {
        Delivery shortAddress = Delivery.builder().id(6L).reservationId(600L).status(DeliveryStatus.PENDING)
                .deliveryAddress("Rue seule").build();
        Delivery noAddress = Delivery.builder().id(7L).reservationId(700L).status(DeliveryStatus.PENDING).build();
        when(deliveryService.getAvailableDeliveries()).thenReturn(java.util.List.of(shortAddress, noAddress));

        mockMvc.perform(get("/api/deliveries/available"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].deliveryAddress").value("Adresse communiquée après acceptation de la course."))
                .andExpect(jsonPath("$[1].deliveryAddress").value("Adresse communiquée après acceptation de la course."))
                .andExpect(jsonPath("$[1].deliveryLatitude").doesNotExist());
    }
}
