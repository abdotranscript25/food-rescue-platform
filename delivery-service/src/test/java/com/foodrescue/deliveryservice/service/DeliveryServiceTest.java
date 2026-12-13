package com.foodrescue.deliveryservice.service;

import com.foodrescue.deliveryservice.client.ReservationClient;
import com.foodrescue.deliveryservice.dto.DeliveryEvent;
import com.foodrescue.deliveryservice.dto.ReservationDto;
import com.foodrescue.deliveryservice.model.Delivery;
import com.foodrescue.deliveryservice.model.DeliveryStatus;
import com.foodrescue.deliveryservice.model.Driver;
import com.foodrescue.deliveryservice.repository.DeliveryRepository;
import com.foodrescue.deliveryservice.repository.DriverRepository;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    @Mock
    private DeliveryRepository deliveryRepository;

    @Mock
    private DriverRepository driverRepository;

    @Mock
    private ReservationClient reservationClient;

    @InjectMocks
    private DeliveryService deliveryService;

    private Delivery delivery;
    private Driver driver;

    @BeforeEach
    void setUp() {
        delivery = Delivery.builder()
                .id(1L)
                .reservationId(100L)
                .status(DeliveryStatus.PENDING)
                .build();

        driver = Driver.builder()
                .id("driver-123")
                .isAvailable(true)
                .build();
    }

    private ReservationDto reservationWithStatus(String status) {
        ReservationDto reservation = new ReservationDto();
        reservation.setId(100L);
        reservation.setStatus(status);
        return reservation;
    }

    private FeignException feignWithStatus(int status) {
        return FeignException.errorStatus(
                "methodKey",
                feign.Response.builder()
                        .status(status)
                        .reason("Simulated Feign Error")
                        .request(feign.Request.create(
                                feign.Request.HttpMethod.GET,
                                "/test",
                                java.util.Map.of(),
                                null,
                                null,
                                null
                        ))
                        .build()
        );
    }

    private int statusCodeOf(ResponseStatusException ex) {
        return ex.getStatusCode().value();
    }

    // ==========================================
    // 1. TESTS DE CRÉATION (createDelivery)
    // ==========================================

    @Test
    @DisplayName("createDelivery : doit calculer les frais avec coordonnées (Formule Haversine)")
    void createDelivery_ShouldCalculateFee_WhenCoordinatesProvided() {
        DeliveryEvent event = new DeliveryEvent();
        event.setReservationId(100L);
        event.setPickupLatitude(33.5731); event.setPickupLongitude(-7.5898); // Casablanca
        event.setDeliveryLatitude(33.5731); event.setDeliveryLongitude(-7.5898); // Même point

        when(deliveryRepository.findByReservationId(100L)).thenReturn(Optional.empty());

        deliveryService.createDelivery(event);

        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepository).save(captor.capture());

        // Distance 0 km -> Base 5 + 0 = 5 MAD, mais minimum 10 MAD
        assertEquals(new BigDecimal("10.00"), captor.getValue().getDeliveryFee());
        assertEquals(DeliveryStatus.PENDING, captor.getValue().getStatus());
    }

    @Test
    @DisplayName("createDelivery : tarif proportionnel à la distance")
    void createDelivery_ShouldScaleFeeWithDistance() {
        DeliveryEvent event = new DeliveryEvent();
        event.setReservationId(100L);
        event.setPickupLatitude(33.0); event.setPickupLongitude(-7.5);
        event.setDeliveryLatitude(34.0); event.setDeliveryLongitude(-7.5); // ≈ 111 km

        when(deliveryRepository.findByReservationId(100L)).thenReturn(Optional.empty());

        deliveryService.createDelivery(event);

        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepository).save(captor.capture());
        assertTrue(captor.getValue().getDeliveryFee().compareTo(new BigDecimal("250")) > 0);
    }

    @Test
    @DisplayName("createDelivery : doit utiliser le tarif par défaut (15 MAD) si coordonnées manquantes")
    void createDelivery_ShouldUseDefaultFee_WhenCoordinatesMissing() {
        DeliveryEvent event = new DeliveryEvent();
        event.setReservationId(100L); // Pas de coordonnées

        when(deliveryRepository.findByReservationId(100L)).thenReturn(Optional.empty());

        deliveryService.createDelivery(event);

        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepository).save(captor.capture());
        assertEquals(new BigDecimal("15.00"), captor.getValue().getDeliveryFee());
    }

    @Test
    @DisplayName("createDelivery : ne doit rien faire si la livraison existe déjà")
    void createDelivery_ShouldDoNothing_WhenAlreadyExists() {
        DeliveryEvent event = new DeliveryEvent();
        event.setReservationId(100L);
        when(deliveryRepository.findByReservationId(100L)).thenReturn(Optional.of(delivery));

        deliveryService.createDelivery(event);

        verify(deliveryRepository, never()).save(any(Delivery.class));
    }

    // ==========================================
    // 2. TESTS D'ACCEPTATION (acceptDelivery)
    // ==========================================

    @Test
    @DisplayName("acceptDelivery : doit assigner le livreur et le rendre indisponible")
    void acceptDelivery_ShouldAssignDriver() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenReturn(reservationWithStatus("CONFIRMED"));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.acceptDelivery(1L, "driver-123");

        assertEquals(DeliveryStatus.ASSIGNED, result.getStatus());
        assertEquals("driver-123", result.getDriverId());
        assertFalse(driver.isAvailable());
        assertNotNull(result.getAssignedAt());
        verify(driverRepository, times(1)).save(driver);
    }

    @Test
    @DisplayName("acceptDelivery : la course reste acceptable si le statut de la réservation est inconnu (null)")
    void acceptDelivery_ShouldAccept_WhenReservationStatusUnknown() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenReturn(null);
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.acceptDelivery(1L, "driver-123");

        assertEquals(DeliveryStatus.ASSIGNED, result.getStatus());
    }

    @Test
    @DisplayName("acceptDelivery : la course est annulée si la réservation ne l'est plus (CANCELLED)")
    void acceptDelivery_ShouldCancelDelivery_WhenReservationCancelled() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenReturn(reservationWithStatus("CANCELLED"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.acceptDelivery(1L, "driver-123"));

        assertEquals(409, statusCodeOf(ex));
        assertEquals(DeliveryStatus.CANCELLED, delivery.getStatus());
        verify(deliveryRepository, times(1)).save(delivery);
        verify(driverRepository, never()).save(any(Driver.class));
    }

    @Test
    @DisplayName("acceptDelivery : la course est annulée si la réservation n'existe plus (404)")
    void acceptDelivery_ShouldCancelDelivery_WhenReservationNotFound() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenThrow(feignWithStatus(404));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.acceptDelivery(1L, "driver-123"));

        assertEquals(409, statusCodeOf(ex));
        assertEquals(DeliveryStatus.CANCELLED, delivery.getStatus());
    }

    @Test
    @DisplayName("acceptDelivery : le livreur n'est pas bloqué si le reservation-service répond en erreur (500)")
    void acceptDelivery_ShouldContinue_WhenReservationServiceFails() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenThrow(feignWithStatus(500));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.acceptDelivery(1L, "driver-123");

        assertEquals(DeliveryStatus.ASSIGNED, result.getStatus());
    }

    @Test
    @DisplayName("acceptDelivery : le livreur n'est pas bloqué si la vérification échoue (erreur quelconque)")
    void acceptDelivery_ShouldContinue_WhenReservationCheckThrows() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenThrow(new RuntimeException("timeout"));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.acceptDelivery(1L, "driver-123");

        assertEquals(DeliveryStatus.ASSIGNED, result.getStatus());
    }

    @Test
    @DisplayName("acceptDelivery : doit échouer (404) si livraison introuvable")
    void acceptDelivery_ShouldThrow_WhenDeliveryNotFound() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.acceptDelivery(1L, "driver-123"));

        assertEquals(404, statusCodeOf(ex));
    }

    @Test
    @DisplayName("acceptDelivery : doit échouer (409) si statut n'est pas PENDING")
    void acceptDelivery_ShouldThrow_WhenNotPending() {
        delivery.setStatus(DeliveryStatus.DELIVERED);
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.acceptDelivery(1L, "driver-123"));

        assertEquals(409, statusCodeOf(ex));
        assertEquals("Cette livraison a déjà été prise en charge.", ex.getReason());
    }

    @Test
    @DisplayName("acceptDelivery : doit échouer (404) si livreur introuvable")
    void acceptDelivery_ShouldThrow_WhenDriverNotFound() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenReturn(reservationWithStatus("CONFIRMED"));
        when(driverRepository.findById("unknown")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.acceptDelivery(1L, "unknown"));

        assertEquals(404, statusCodeOf(ex));
    }

    @Test
    @DisplayName("acceptDelivery : doit échouer (409) si livreur déjà occupé")
    void acceptDelivery_ShouldThrow_WhenDriverNotAvailable() {
        driver.setAvailable(false);
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(reservationClient.getReservationById(100L)).thenReturn(reservationWithStatus("CONFIRMED"));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.acceptDelivery(1L, "driver-123"));

        assertEquals(409, statusCodeOf(ex));
        assertEquals("Vous avez déjà une course en cours.", ex.getReason());
    }

    // ==========================================
    // 3. TESTS DE MISE À JOUR (updateStatus)
    // ==========================================

    @Test
    @DisplayName("updateStatus : le livreur assigné passe la course en PICKED_UP")
    void updateStatus_ShouldSetPickedUp() {
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setDriverId("driver-123");
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.updateStatus(1L, DeliveryStatus.PICKED_UP, "driver-123");

        assertEquals(DeliveryStatus.PICKED_UP, result.getStatus());
        assertNotNull(result.getPickedUpAt());
    }

    @Test
    @DisplayName("updateStatus : DELIVERED doit libérer le livreur et clôturer la réservation")
    void updateStatus_ShouldSetDeliveredAndFreeDriver() {
        delivery.setStatus(DeliveryStatus.PICKED_UP);
        delivery.setDriverId("driver-123");
        driver.setAvailable(false);
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.updateStatus(1L, DeliveryStatus.DELIVERED, "driver-123");

        assertEquals(DeliveryStatus.DELIVERED, result.getStatus());
        assertNotNull(result.getDeliveredAt());
        assertTrue(driver.isAvailable());
        verify(reservationClient, times(1)).completeReservation(100L);
    }

    @Test
    @DisplayName("updateStatus : DELIVERED reste possible si le livreur n'existe plus en base")
    void updateStatus_ShouldDeliverEvenIfDriverRowMissing() {
        delivery.setStatus(DeliveryStatus.PICKED_UP);
        delivery.setDriverId("driver-123");
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.empty());
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));

        Delivery result = deliveryService.updateStatus(1L, DeliveryStatus.DELIVERED, "driver-123");

        assertEquals(DeliveryStatus.DELIVERED, result.getStatus());
        verify(driverRepository, never()).save(any(Driver.class));
    }

    @Test
    @DisplayName("updateStatus : doit gérer l'erreur Feign sans crasher")
    void updateStatus_ShouldCatchFeignException() {
        delivery.setStatus(DeliveryStatus.PICKED_UP);
        delivery.setDriverId("driver-123");
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));
        when(driverRepository.findById("driver-123")).thenReturn(Optional.of(driver));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(i -> i.getArgument(0));
        doThrow(new RuntimeException("Feign down")).when(reservationClient).completeReservation(anyLong());

        assertDoesNotThrow(() -> deliveryService.updateStatus(1L, DeliveryStatus.DELIVERED, "driver-123"));
    }

    @Test
    @DisplayName("updateStatus : 404 si la livraison n'existe pas")
    void updateStatus_ShouldThrow_WhenNotFound() {
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> deliveryService.updateStatus(1L, DeliveryStatus.PICKED_UP, "driver-123"));

        assertEquals(404, statusCodeOf(ex));
    }

    @Test
    @DisplayName("updateStatus : 403 si la course est assignée à un autre livreur (ou à personne)")
    void updateStatus_ShouldThrow_WhenNotTheAssignedDriver() {
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setDriverId("driver-123");
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));

        ResponseStatusException other = assertThrows(ResponseStatusException.class,
                () -> deliveryService.updateStatus(1L, DeliveryStatus.PICKED_UP, "intrus"));
        assertEquals(403, statusCodeOf(other));

        delivery.setDriverId(null);
        ResponseStatusException unassigned = assertThrows(ResponseStatusException.class,
                () -> deliveryService.updateStatus(1L, DeliveryStatus.PICKED_UP, "driver-123"));
        assertEquals(403, statusCodeOf(unassigned));

        verify(deliveryRepository, never()).save(any(Delivery.class));
    }

    @Test
    @DisplayName("updateStatus : 409 pour une transition interdite (on ne saute pas d'étape, on ne revient pas en arrière)")
    void updateStatus_ShouldThrow_WhenInvalidTransition() {
        delivery.setDriverId("driver-123");
        when(deliveryRepository.findWithLockById(1L)).thenReturn(Optional.of(delivery));

        delivery.setStatus(DeliveryStatus.PENDING);
        assertEquals(409, statusCodeOf(assertThrows(ResponseStatusException.class,
                () -> deliveryService.updateStatus(1L, DeliveryStatus.PICKED_UP, "driver-123"))));

        delivery.setStatus(DeliveryStatus.ASSIGNED);
        assertEquals(409, statusCodeOf(assertThrows(ResponseStatusException.class,
                () -> deliveryService.updateStatus(1L, DeliveryStatus.DELIVERED, "driver-123"))));

        delivery.setStatus(DeliveryStatus.DELIVERED);
        assertEquals(409, statusCodeOf(assertThrows(ResponseStatusException.class,
                () -> deliveryService.updateStatus(1L, DeliveryStatus.DELIVERED, "driver-123"))));

        verify(deliveryRepository, never()).save(any(Delivery.class));
    }

    // ==========================================
    // 4. TESTS DE LECTURE (Getters)
    // ==========================================

    @Test
    @DisplayName("Getters : doivent retourner les listes appropriées")
    void getters_ShouldReturnData() {
        when(deliveryRepository.findByStatus(DeliveryStatus.PENDING)).thenReturn(Collections.singletonList(delivery));
        assertEquals(1, deliveryService.getAvailableDeliveries().size());

        when(deliveryRepository.findByDriverId("driver-123")).thenReturn(Collections.singletonList(delivery));
        assertEquals(1, deliveryService.getDriverDeliveries("driver-123").size());

        when(deliveryRepository.findByReservationId(100L)).thenReturn(Optional.of(delivery));
        assertTrue(deliveryService.getDeliveryByReservationId(100L).isPresent());
    }
}
