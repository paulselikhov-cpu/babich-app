package com.platform.chat.features.work;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.features.application.service.ApplicationModerationService;
import com.platform.chat.features.mayorEngine.service.MayorEngineService;
import com.platform.chat.engines.economy.service.CoinService;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import com.platform.chat.features.work.service.WorkService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class WorkEconomyIntegrationTest {
    @Autowired private WorkService work;
    @Autowired private CoinService coins;
    @Autowired private ChatUserRepository characters;
    @Autowired private CityRepository cities;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;

    @Autowired private LocationRepository locations;
    @Autowired private LocationRoles roles;
    @Autowired private MayorEngineService mayor;
    @Autowired private ApplicationModerationService applications;

    @Test
    void mayorCanOpenOfficeOutsideTheCharacterLoadingTransaction() {
        ChatUser actor = character();
        actor.setCivicRole(CivicRole.MAYOR);
        characters.save(actor);
        Long city = actor.getCityId();
        var previous = transactions.execute(status -> {
            var hall = locations.findByCityIdAndCode(city, SystemLocationCode.CITY_HALL).orElseThrow();
            var owner = hall.getOwner();
            hall.setOwner(actor);
            return owner;
        });
        try {
            assertThat(roles.managesCity(actor)).isTrue();
            assertThat(mayor.getOverview(city).activity().contributions()).hasSize(4);
            assertThat(applications.getApplicationsByCityId(city, null, 0)).isNotNull();
        } finally {
            transactions.executeWithoutResult(status -> locations.findByCityIdAndCode(city, SystemLocationCode.CITY_HALL)
                    .orElseThrow().setOwner(previous));
            actor.setCivicRole(CivicRole.CITIZEN);
            characters.save(actor);
        }
    }

    @Test
    void simultaneousRetriesReturnOneReceiptAndIssueCoinsOnce() throws Exception {
        ChatUser actor = character();
        UUID key = UUID.randomUUID();
        var begin = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> {
                begin.await();
                return work.workAsDvornik(actor.getId(), key);
            });
            var second = workers.submit(() -> {
                begin.await();
                return work.workAsDvornik(actor.getId(), key);
            });
            begin.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
        }
        var saved = characters.findById(actor.getId()).orElseThrow();
        assertThat(saved.getWallet().getBalance()).isEqualTo(2);
        assertThat(saved.getEnergy()).isEqualTo(95);
        assertThat(saved.getXpUser()).isEqualTo(1);
        assertThat(movementCount(saved)).isEqualTo(1);
    }

    @Test
    void walletMovementAndBalanceRollBackTogether() {
        ChatUser actor = character();
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            coins.giveCoins(actor.getId(), 5, CoinUpdateReason.WORK_SHIFT, null);
            throw new IllegalStateException("rollback");
        })).hasMessage("rollback");
        assertThat(characters.findById(actor.getId()).orElseThrow().getWallet().getBalance()).isZero();
        assertThat(movementCount(actor)).isZero();
    }

    private long movementCount(ChatUser actor) {
        return jdbc.queryForObject("select count(*) from economy_wallet_movements where wallet_id = ?",
                Long.class, actor.getWallet().getId());
    }

    private ChatUser character() {
        var actor = new ChatUser();
        String name = "work-" + UUID.randomUUID();
        actor.setUserId(System.nanoTime());
        actor.setUsername(name);
        actor.setCharacterName(name);
        actor.setCityId(cities.findByCode("CENTRAL").orElseThrow().getId());
        actor.setWallet(Wallet.userWallet());
        return characters.save(actor);
    }
}
