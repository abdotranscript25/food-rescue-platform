package com.foodrescue.offerservice.repository;

import com.foodrescue.offerservice.entity.Offer;
import com.foodrescue.offerservice.entity.OfferStatus;
import jakarta.persistence.LockModeType; // ⬅️ AJOUT
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying; // ⬅️ AJOUT
import org.springframework.data.jpa.repository.Query; // ⬅️ AJOUT
import org.springframework.data.repository.query.Param; // ⬅️ AJOUT
import org.springframework.transaction.annotation.Transactional; // ⬅️ AJOUT
import org.springframework.data.jpa.repository.Lock; // ⬅️ AJOUT
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional; // ⬅️ AJOUT

@Repository
public interface OfferRepository extends JpaRepository<Offer, Long> {

    List<Offer> findByStatus(OfferStatus status);

    // 💡 merchantId est maintenant un String (UUID)
    List<Offer> findByMerchantId(String merchantId);

    List<Offer> findByProductId(Long productId);

    List<Offer> findByStatusAndRemainingQuantityGreaterThan(OfferStatus status, Integer minQuantity);

    List<Offer> findByStatusAndExpiresAtBefore(OfferStatus status, LocalDateTime date);

    // ⬇️ AJOUT : lecture avec verrou (SELECT ... FOR UPDATE) pour que deux mises à jour de stock simultanées ne se marchent pas dessus
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Offer> findWithLockById(Long id);

    // ⬇️ AJOUT : passe en EXPIRED toutes les offres encore en ligne dont la date limite est dépassée (une seule requête)
    @Modifying
    @Transactional
    @Query("UPDATE Offer o SET o.status = com.foodrescue.offerservice.entity.OfferStatus.EXPIRED "
            + "WHERE o.expiresAt < :now AND o.status IN (com.foodrescue.offerservice.entity.OfferStatus.AVAILABLE, "
            + "com.foodrescue.offerservice.entity.OfferStatus.PUBLISHED)")
    int expireOffers(@Param("now") LocalDateTime now);
}