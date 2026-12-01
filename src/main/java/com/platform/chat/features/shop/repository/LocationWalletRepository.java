package com.platform.chat.features.shop.repository;

import com.platform.chat.features.shop.entity.LocationWallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LocationWalletRepository extends JpaRepository<LocationWallet, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT wallet FROM LocationWallet wallet WHERE wallet.location.id = :locationId")
    Optional<LocationWallet> findByLocationIdForUpdate(@Param("locationId") Long locationId);
}
