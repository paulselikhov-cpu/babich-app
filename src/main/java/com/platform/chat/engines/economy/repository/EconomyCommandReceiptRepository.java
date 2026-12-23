package com.platform.chat.engines.economy.repository;

import com.platform.chat.engines.economy.entity.EconomyCommandReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EconomyCommandReceiptRepository extends JpaRepository<EconomyCommandReceipt, Long> {
    Optional<EconomyCommandReceipt> findByCharacterIdAndRequestId(Long characterId, UUID requestId);
}
