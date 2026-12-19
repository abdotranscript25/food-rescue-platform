package com.foodrescue.authservice.repository;

import com.foodrescue.authservice.entity.User;
import com.foodrescue.authservice.entity.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, String> { // ⬅️ Changé de Long à String (UUID)
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);

    List<User> findByStatus(UserStatus status);

    /**
     * Réserve un code MFA : réussit (1) seulement si sa fenêtre est plus récente que celle du dernier code accepté.
     * Vérification et écriture en une seule requête : deux envois simultanés du même code ne passent pas tous les deux.
     */
    @Modifying
    @Transactional
    @Query("update User u set u.lastUsedOtpWindow = :window where u.id = :id "
            + "and (u.lastUsedOtpWindow is null or u.lastUsedOtpWindow < :window)")
    int claimOtpWindow(@Param("id") String id, @Param("window") long window);
}