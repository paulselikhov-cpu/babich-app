package com.platform.chat.engines.economy.repository;

import com.platform.chat.engines.economy.entity.WalletMovement;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.Collection;

public interface WalletMovementRepository extends JpaRepository<WalletMovement, Long> {
    @EntityGraph(attributePaths = "operation")
    Slice<WalletMovement> findByWalletIdInOrderByIdDesc(Collection<Long> walletIds, Pageable pageable);

    @Query(value = """
            select coalesce(sum(taxable_profit), 0) from economy_wallet_movements
            where wallet_id = :walletId and occurred_at >= :start and occurred_at < :end
            """, nativeQuery = true)
    BigDecimal profit(Long walletId, Instant start, Instant end);
}
