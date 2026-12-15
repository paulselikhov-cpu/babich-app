package com.platform.chat.features.worldPurchase;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface PurchaseReceiptRepository extends JpaRepository<PurchaseReceipt, Long> {
    Optional<PurchaseReceipt> findByCharacterIdAndRequestId(Long characterId, UUID requestId);
}
