package com.platform.chat.features.work.service;
import com.platform.chat.features.work.dto.WorkResultResponse;

import com.platform.chat.domain.chatUser.service.EnergyService;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.Profession;

import com.platform.chat.engines.economy.service.CoinService;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;

/**
 * Тап-фарм работы. В MVP реализована только профессия дворника.
 * Интервал и результат команды сохраняются в одной транзакции с наградой.
 */
@Service
@RequiredArgsConstructor
public class WorkService {

    private static final long COOLDOWN_SECONDS = 3;
    private static final int ENERGY_COST = 5;
    private static final long COINS_PER_SHIFT = 2;
    private static final long XP_PER_SHIFT = 1;

    private final EconomyCommands commands;
    private final CoinService coinService;
    private final EnergyService energyService;

    public record WorkRules(int energyCost, long coinsEarned, long xpEarned, Instant nextWorkAt) {}

    public WorkRules rules(ChatUser user) {
        return new WorkRules(ENERGY_COST, COINS_PER_SHIFT, XP_PER_SHIFT, nextWorkAt(user));
    }

    @Transactional
    public WorkResultResponse workAsDvornik(Long userId, UUID requestId) {
        return commands.execute(userId, requestId, "work:dvornik", WorkResultResponse.class, this::work);
    }

    private WorkResultResponse work(ChatUser user) {
        if (user.getProfession() != Profession.DVORNIK) {
            throw new IllegalStateException("У персонажа нет профессии дворника");
        }

        Instant now = Instant.now();
        Instant next = nextWorkAt(user);
        if (next != null && now.isBefore(next)) {
            throw new IllegalStateException("Следующая смена ещё недоступна");
        }

        Long userId = user.getId();
        energyService.consumeEnergy(userId, ENERGY_COST);
        coinService.giveCoins(userId, COINS_PER_SHIFT, CoinUpdateReason.WORK_SHIFT, null);
        coinService.giveXp(userId, XP_PER_SHIFT, CoinUpdateReason.WORK_SHIFT);
        user.setLastWorkAt(now);

        return new WorkResultResponse(
                COINS_PER_SHIFT,
                XP_PER_SHIFT,
                user.getWallet().getBalance(),
                user.getXpUser(),
                user.getEnergy(),
                nextWorkAt(user)
        );
    }

    private Instant nextWorkAt(ChatUser user) {
        Instant last = user.getLastWorkAt();
        return last == null ? null : last.plusSeconds(COOLDOWN_SECONDS);
    }
}
