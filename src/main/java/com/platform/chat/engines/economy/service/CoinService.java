package com.platform.chat.engines.economy.service;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.repository.WalletRepository;

import com.platform.chat.engines.domainEvent.service.DomainEventPublisher;

import com.platform.chat.engines.domainEvent.events.CoinsChangedEvent;
import com.platform.chat.engines.domainEvent.events.XpChangedEvent;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final WalletRepository walletRepository;
    private final DomainEventPublisher eventPublisher;

    @Transactional
    public void giveCoins(Long userId, long amount, CoinUpdateReason reason, Long relatedEntityId) {
        ChatUser user = getUser(userId);
        Wallet wallet = getWalletForUpdate(user);
        wallet.setBalance(wallet.getBalance() + amount);
        walletRepository.save(wallet);
        eventPublisher.publish(
                new CoinsChangedEvent(userId, amount, reason, relatedEntityId));
    }

    @Transactional
    public void takeCoins(Long userId, long amount, CoinUpdateReason reason, Long relatedEntityId) {
        ChatUser user = getUser(userId);
        Wallet wallet = getWalletForUpdate(user);
        if (wallet.getBalance() < amount) {
            throw new IllegalStateException(
                    "Недостаточно монет. Нужно: " + amount + ", есть: " + wallet.getBalance());
        }
        wallet.setBalance(wallet.getBalance() - amount);
        walletRepository.save(wallet);
        eventPublisher.publish(
                new CoinsChangedEvent(userId, -amount, reason, relatedEntityId));
    }

    @Transactional
    public void giveXp(Long userId, long amount, CoinUpdateReason reason) {
        ChatUser user = getUser(userId);
        user.setXpUser(user.getXpUser() + amount);
        chatUserRepository.save(user);
        eventPublisher.publish(new XpChangedEvent(userId, amount, reason, null));
    }

    private ChatUser getUser(Long userId) {
        return chatUserRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + userId));
    }

    private Wallet getWalletForUpdate(ChatUser user) {
        return walletRepository.findByIdForUpdate(user.getWallet().getId())
                .orElseThrow(() -> new IllegalStateException(
                        "Кошелёк персонажа не найден: " + user.getId()));
    }
}