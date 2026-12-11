package com.foodrescue.userservice.controller;

import com.foodrescue.userservice.config.RabbitMQConfig; // ⬅️ AJOUT
import com.foodrescue.userservice.dto.UserProfileDto;
import com.foodrescue.userservice.entity.UserProfile;
import com.foodrescue.userservice.repository.UserProfileRepository;
import com.foodrescue.userservice.util.InputRules; // ⬅️ AJOUT
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate; // ⬅️ AJOUT
import org.springframework.http.HttpStatus; // ⬅️ AJOUT
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority; // ⬅️ AJOUT
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException; // ⬅️ AJOUT

import java.util.HashMap; // ⬅️ AJOUT
import java.util.List;
import java.util.Map; // ⬅️ AJOUT
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users/profiles")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileRepository userProfileRepository;
    private final RabbitTemplate rabbitTemplate; // ⬅️ AJOUT

    // ==========================================
    // LECTURE (GET)
    // ==========================================

    @GetMapping
    public List<UserProfileDto> getAllProfiles(Authentication authentication) {
        // ⬇️ AJOUT : la liste complète (e-mails, téléphones, positions) est réservée à l'administration et aux services internes
        if (!isPrivileged(authentication)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé.");
        }
        return userProfileRepository.findAll().stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/merchants")
    public List<UserProfileDto> getMerchantProfiles(Authentication authentication) {
        boolean privileged = isPrivileged(authentication);
        return userProfileRepository.findByRole("MERCHANT").stream()
                .map(profile -> privileged ? mapToDto(profile) : mapToPublicDto(profile)) // ⬅️ MODIFIÉ : vue publique pour les autres utilisateurs
                .collect(Collectors.toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserProfileDto> getProfileById(@PathVariable String id, Authentication authentication) {
        return userProfileRepository.findById(id)
                // ⬇️ MODIFIÉ : profil complet pour le propriétaire / l'administration / les services internes, vue publique pour les autres
                .map(profile -> (isPrivileged(authentication) || isSelf(profile, authentication))
                        ? mapToDto(profile)
                        : mapToPublicDto(profile))
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/email/{email}")
    public ResponseEntity<UserProfileDto> getProfileByEmail(@PathVariable String email, Authentication authentication) {
        return userProfileRepository.findByEmail(email)
                .map(profile -> {
                    // ⬇️ AJOUT : la recherche par e-mail est réservée au propriétaire, à l'administration et aux services internes
                    if (!isPrivileged(authentication) && !isSelf(profile, authentication)) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé.");
                    }
                    return mapToDto(profile);
                })
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // ==========================================
    // ÉCRITURE (POST / PUT)
    // ==========================================

    @PostMapping
    public ResponseEntity<UserProfileDto> createProfile(@RequestBody UserProfileDto profileDto) {
        validateInput(profileDto); // ⬅️ AJOUT : saisies contrôlées
        UserProfile existing = null;

        if (profileDto.getId() != null) {
            existing = userProfileRepository.findById(profileDto.getId()).orElse(null);
        }

        if (existing == null && profileDto.getEmail() != null) {
            existing = userProfileRepository.findByEmail(profileDto.getEmail()).orElse(null);
        }

        if (existing != null) {
            updateEntityFromDto(existing, profileDto);
            UserProfile saved = userProfileRepository.save(existing);
            syncDriverToDeliveryService(saved); // ⬅️ AJOUT
            return ResponseEntity.ok(mapToDto(saved));
        } else {
            UserProfile newProfile = mapToEntity(profileDto);
            UserProfile saved = userProfileRepository.save(newProfile);
            syncDriverToDeliveryService(saved); // ⬅️ AJOUT
            return ResponseEntity.ok(mapToDto(saved));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<UserProfileDto> updateProfile(
            @PathVariable String id,
            @RequestBody UserProfileDto updatedData,
            Authentication authentication // ⬅️ AJOUT
    ) {
        validateInput(updatedData); // ⬅️ AJOUT : saisies contrôlées
        return userProfileRepository.findById(id)
                .map(existingProfile -> {
                    // ⬇️ AJOUT : on ne modifie que son propre profil (sauf administration / services internes)
                    if (!isPrivileged(authentication) && !isSelf(existingProfile, authentication)) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez modifier que votre propre profil.");
                    }
                    // ⬇️ AJOUT : le rôle ne peut pas être modifié par l'utilisateur lui-même
                    if (!isPrivileged(authentication)) {
                        updatedData.setRole(null);
                    }
                    updateEntityFromDto(existingProfile, updatedData);
                    UserProfile saved = userProfileRepository.save(existingProfile);
                    syncDriverToDeliveryService(saved); // ⬅️ AJOUT
                    return ResponseEntity.ok(mapToDto(saved));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/profile")
    public ResponseEntity<UserProfileDto> updateMyProfile(
            Authentication authentication,
            @RequestBody UserProfileDto updatedData
    ) {
        validateInput(updatedData); // ⬅️ AJOUT : saisies contrôlées
        String currentEmail = authentication.getName();

        UserProfile profile = userProfileRepository.findByEmail(currentEmail)
                .orElseGet(() -> {
                    UserProfile newProfile = new UserProfile();
                    newProfile.setEmail(currentEmail);
                    return newProfile;
                });

        // ⬇️ AJOUT : le rôle ne peut pas être modifié par l'utilisateur lui-même
        if (!isPrivileged(authentication)) {
            updatedData.setRole(null);
        }

        updateEntityFromDto(profile, updatedData);
        UserProfile saved = userProfileRepository.save(profile);
        syncDriverToDeliveryService(saved); // ⬅️ AJOUT
        return ResponseEntity.ok(mapToDto(saved));
    }

    // ==========================================
    // SÉCURITÉ (⬇️ AJOUT)
    // ==========================================

    // Administration et services internes (reservation-service, payment-service, auth-service...)
    private boolean isPrivileged(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            String authority = granted.getAuthority();
            if ("ROLE_ADMIN".equals(authority) || "ROLE_SYSTEM".equals(authority)) {
                return true;
            }
        }
        return false;
    }

    // Le profil appartient-il à l'utilisateur connecté ? (l'identité du JWT est l'e-mail)
    private boolean isSelf(UserProfile profile, Authentication authentication) {
        return authentication != null
                && profile.getEmail() != null
                && profile.getEmail().equalsIgnoreCase(authentication.getName());
    }

    // ==========================================
    // MÉTHODE DE SYNCHRONISATION (AJOUT)
    // ==========================================
    private void syncDriverToDeliveryService(UserProfile profile) {
        if ("DRIVER".equalsIgnoreCase(profile.getRole())) {
            try {
                Map<String, Object> driverEvent = new HashMap<>();
                driverEvent.put("driverId", profile.getId());
                driverEvent.put("firstName", profile.getFirstName());
                driverEvent.put("lastName", profile.getLastName());
                driverEvent.put("phone", profile.getPhone());
                driverEvent.put("vehicleType", profile.getVehicleType());
                driverEvent.put("isAvailable", profile.getIsAvailable() != null ? profile.getIsAvailable() : false);

                rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.ROUTING_KEY, driverEvent);
                System.out.println("🛵 Profil Livreur synchronisé avec delivery-service : " + profile.getId());
            } catch (Exception e) {
                System.err.println("❌ Erreur de synchronisation RabbitMQ (Driver) : " + e.getMessage());
            }
        }
    }

    // ⬇️ AJOUT : contrôle et nettoyage des saisies (noms, e-mail, téléphone, adresse, GPS, rôle, véhicule).
    // Les champs absents (null) sont laissés tels quels : une mise à jour partielle reste possible.
    private static final java.util.Set<String> ROLES = java.util.Set.of("CONSUMER", "MERCHANT", "DRIVER", "ADMIN");
    private static final java.util.Set<String> VEHICLES = java.util.Set.of("MOTO", "VELO", "VOITURE");

    private void validateInput(UserProfileDto dto) {
        dto.setId(InputRules.identifier("Identifiant", dto.getId(), false));
        dto.setFirstName(InputRules.name("Prénom", dto.getFirstName(), false));
        dto.setLastName(InputRules.name("Nom", dto.getLastName(), false));
        dto.setEmail(InputRules.email("E-mail", dto.getEmail(), false));
        dto.setPhone(InputRules.phone("Téléphone", dto.getPhone(), false));
        dto.setAddress(InputRules.label("Adresse", dto.getAddress(), 200, false));
        dto.setCity(InputRules.label("Ville", dto.getCity(), 100, false));
        dto.setLatitude(InputRules.latitude("Latitude", dto.getLatitude()));
        dto.setLongitude(InputRules.longitude("Longitude", dto.getLongitude()));
        dto.setVehicleType(InputRules.oneOf("Type de véhicule", dto.getVehicleType(), VEHICLES, false));
        dto.setRole(InputRules.oneOf("Rôle", dto.getRole(), ROLES, false));
    }

    // ==========================================
    // MÉTHODES UTILITAIRES (MAPPING)
    // ==========================================

    private UserProfileDto mapToDto(UserProfile entity) {
        return UserProfileDto.builder()
                .id(entity.getId())
                .firstName(entity.getFirstName())
                .lastName(entity.getLastName())
                .email(entity.getEmail())
                .phone(entity.getPhone())
                .address(entity.getAddress())
                .city(entity.getCity())
                // ⬇️ AJOUT POUR LA GÉOLOCALISATION
                .latitude(entity.getLatitude())
                .longitude(entity.getLongitude())
                // ------------------------------
                .role(entity.getRole())
                .vehicleType(entity.getVehicleType())
                .isAvailable(entity.getIsAvailable())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    // ⬇️ AJOUT : vue « publique » d'un profil (ce que peut voir un autre utilisateur connecté).
    // Jamais d'e-mail. Pour un commerçant : coordonnées de la boutique (téléphone, adresse, position) car elles sont publiques par nature.
    // Pour les autres rôles : seulement nom, ville et rôle (pas d'adresse ni de position du domicile).
    private UserProfileDto mapToPublicDto(UserProfile entity) {
        UserProfileDto.UserProfileDtoBuilder builder = UserProfileDto.builder()
                .id(entity.getId())
                .firstName(entity.getFirstName())
                .lastName(entity.getLastName())
                .city(entity.getCity())
                .role(entity.getRole());

        if ("MERCHANT".equalsIgnoreCase(entity.getRole())) {
            builder.phone(entity.getPhone())
                    .address(entity.getAddress())
                    .latitude(entity.getLatitude())
                    .longitude(entity.getLongitude());
        }
        return builder.build();
    }

    private UserProfile mapToEntity(UserProfileDto dto) {
        return UserProfile.builder()
                .id(dto.getId())
                .firstName(dto.getFirstName())
                .lastName(dto.getLastName())
                .email(dto.getEmail())
                .phone(dto.getPhone())
                .address(dto.getAddress())
                .city(dto.getCity())
                // ⬇️ AJOUT POUR LA GÉOLOCALISATION
                .latitude(dto.getLatitude())
                .longitude(dto.getLongitude())
                // ------------------------------
                .role(dto.getRole())
                .vehicleType(dto.getVehicleType())
                .isAvailable(dto.getIsAvailable() != null ? dto.getIsAvailable() : false)
                .build();
    }

    private void updateEntityFromDto(UserProfile entity, UserProfileDto dto) {
        if (dto.getFirstName() != null) entity.setFirstName(dto.getFirstName());
        if (dto.getLastName() != null) entity.setLastName(dto.getLastName());
        if (dto.getPhone() != null) entity.setPhone(dto.getPhone());
        if (dto.getAddress() != null) entity.setAddress(dto.getAddress());
        if (dto.getCity() != null) entity.setCity(dto.getCity());
        // ⬇️ AJOUT POUR LA GÉOLOCALISATION
        if (dto.getLatitude() != null) entity.setLatitude(dto.getLatitude());
        if (dto.getLongitude() != null) entity.setLongitude(dto.getLongitude());
        // ------------------------------
        if (dto.getRole() != null) entity.setRole(dto.getRole());
        if (dto.getVehicleType() != null) entity.setVehicleType(dto.getVehicleType());
        if (dto.getIsAvailable() != null) entity.setIsAvailable(dto.getIsAvailable());
    }
}
