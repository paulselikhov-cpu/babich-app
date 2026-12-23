package com.platform.chat.engines.economy.service;

import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.port.WalletCorrectionPort;
import com.platform.chat.engines.economy.entity.EconomyOperation;
import com.platform.chat.engines.economy.entity.WalletMovement;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class WalletLedger implements WalletCorrectionPort {
    private final EntityManager entityManager;

    @Override
    public void setBalance(Long cityId, Long walletId, Long objectId, long balance) {
        if (balance < 0) {
            throw new IllegalArgumentException("Баланс должен быть неотрицательным");
        }
        long current = move(cityId, CoinUpdateReason.ADMIN_CORRECTION, objectId, Map.of(walletId, 0L)).get(walletId);
        move(cityId, CoinUpdateReason.ADMIN_CORRECTION, objectId, Map.of(walletId, balance - current));
    }

    public Map<Long, Long> move(Long cityId, CoinUpdateReason reason, Long objectId, Map<Long, Long> changes) {
        return move(cityId, reason, objectId, changes, Map.of());
    }

    public Map<Long, Long> move(Long cityId, CoinUpdateReason reason, Long objectId, Map<Long, Long> changes,
                                Map<Long, Long> taxableProfit) {
        // A wallet may already be loaded through its owner. Refresh it only after acquiring its lock.
        entityManager.flush();
        Map<Wallet, Long> balances = new LinkedHashMap<>();
        Map<Long, Long> result = new LinkedHashMap<>();
        for (var entry : new TreeMap<>(changes).entrySet()) {
            Wallet wallet = entityManager.getReference(Wallet.class, entry.getKey());
            entityManager.refresh(wallet, LockModeType.PESSIMISTIC_WRITE);
            long balance;
            try {
                balance = Math.addExact(wallet.getBalance(), entry.getValue());
            } catch (ArithmeticException ex) {
                throw new IllegalArgumentException("Сумма превышает допустимое значение", ex);
            }
            if (balance < 0) {
                throw new IllegalStateException("Недостаточно монет. Доступно: " + wallet.getBalance());
            }
            balances.put(wallet, balance);
            result.put(wallet.getId(), balance);
        }

        if (changes.values().stream().allMatch(amount -> amount == 0)
                && taxableProfit.values().stream().allMatch(profit -> profit == 0)) {
            return Map.copyOf(result);
        }
        EconomyOperation operation = new EconomyOperation(cityId, reason, objectId, Instant.now());
        entityManager.persist(operation);
        balances.forEach((wallet, balance) -> {
            long amount = changes.get(wallet.getId());
            long profit = taxableProfit.getOrDefault(wallet.getId(), 0L);
            if (amount == 0 && profit == 0) {
                return;
            }
            wallet.setBalance(balance);
            Long counterparty = changes.size() == 2
                    ? changes.keySet().stream().filter(id -> !id.equals(wallet.getId())).findFirst().orElseThrow()
                    : null;
            entityManager.persist(new WalletMovement(operation, wallet.getId(), counterparty, amount, balance, profit));
        });
        return Map.copyOf(result);
    }
}
