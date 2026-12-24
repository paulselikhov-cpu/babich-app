package com.platform.chat.engines.economy.service;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;

import com.platform.chat.engines.domainEvent.service.DomainEventPublisher;

import com.platform.chat.engines.domainEvent.events.CoinsChangedEvent;
import com.platform.chat.engines.domainEvent.events.XpChangedEvent;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;

/**
 * Единственная точка входа для всех изменений монет и XP.
 * Все начисления/списания ТОЛЬКО через этот сервис — это гарантирует
 * что каждая операция публикует доменное событие (CoinsChangedEvent/
 * XpChangedEvent), а аудит-запись в TransactionLog пишет подписчик
 * (TransactionLogEventListener) после коммита транзакции.
 *
 * <p>Сначала блокируется строка персонажа, затем его кошелёк. Именно блокировка
 * строки {@code Wallet} сериализует проверку и изменение баланса, предотвращая
 * двойное списание и потерянные начисления. Порядок блокировок сохраняет
 * согласованность с операциями над персонажем.</p>
 */
@Service
@RequiredArgsConstructor
public class CoinService {

    private final ChatUserRepository chatUserRepository;
    private final WalletLedger ledger;
    private final DomainEventPublisher eventPublisher;

    @Transactional
    public void giveCoins(Long userId, long amount, CoinUpdateReason reason, Long relatedEntityId) {
        ChatUser user = getUser(userId);
        requireNonNegative(amount);
        ledger.move(user.getCityId(), reason, relatedEntityId, Map.of(user.getWallet().getId(), amount));
        eventPublisher.publish(
                new CoinsChangedEvent(userId, amount, reason, relatedEntityId));
    }

    @Transactional
    public void takeCoins(Long userId, long amount, CoinUpdateReason reason, Long relatedEntityId) {
        ChatUser user = getUser(userId);
        requireNonNegative(amount);
        ledger.move(user.getCityId(), reason, relatedEntityId, Map.of(user.getWallet().getId(), -amount));
        eventPublisher.publish(
                new CoinsChangedEvent(userId, -amount, reason, relatedEntityId));
    }

    @Transactional
    public long payLocation(Long userId, Long recipientWalletId, long amount, long purchaseCost,
                            CoinUpdateReason reason, Long locationId) {
        ChatUser user = getUser(userId);
        requireNonNegative(amount);
        Long payerWalletId = user.getWallet().getId();
        long balance = ledger.move(user.getCityId(), reason, locationId,
                Map.of(payerWalletId, -amount, recipientWalletId, amount),
                Map.of(recipientWalletId, Math.subtractExact(amount, purchaseCost))).get(payerWalletId);
        eventPublisher.publish(new CoinsChangedEvent(userId, -amount, reason, locationId));
        return balance;
    }

    @Transactional
    public void issueAtLocation(ChatUser worker, Long walletId, Long locationId, long wages, long proceeds) {
        requireNonNegative(wages);
        requireNonNegative(proceeds);
        ledger.move(worker.getCityId(), CoinUpdateReason.LOCATION_WORK_TAP, locationId,
                Map.of(worker.getWallet().getId(), wages, walletId, proceeds), Map.of(walletId, proceeds));
        if (wages > 0) {
            eventPublisher.publish(new CoinsChangedEvent(worker.getId(), wages, CoinUpdateReason.LOCATION_WORK_TAP, locationId));
        }
    }

    @Transactional
    public void giveXp(Long userId, long amount, CoinUpdateReason reason) {
        ChatUser user = getUser(userId);
        requireNonNegative(amount);
        user.setXpUser(Math.addExact(user.getXpUser(), amount));
        chatUserRepository.save(user);
        eventPublisher.publish(new XpChangedEvent(userId, amount, reason, null));
    }

    private ChatUser getUser(Long userId) {
        return chatUserRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + userId));
    }

    private void requireNonNegative(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Сумма должна быть неотрицательной");
        }
    }
}
