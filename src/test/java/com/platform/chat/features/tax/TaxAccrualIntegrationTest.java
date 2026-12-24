package com.platform.chat.features.tax;

import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.TaxWeek;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class TaxAccrualIntegrationTest {
    @Autowired private CityRepository cities;
    @Autowired private LocationRepository locations;
    @Autowired private TaxChargeRepository charges;
    @Autowired private TaxAccrual accrual;
    @Autowired private WalletLedger ledger;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void excludesHallEvenWithLegacyChargesAndSupportsOptionalFilters() {
        Long city = cities.findByCode("CENTRAL").orElseThrow().getId();
        var hall = locations.findByCityIdAndCode(city, SystemLocationCode.CITY_HALL).orElseThrow();
        var market = locations.findByCityIdAndCode(city, SystemLocationCode.GENERAL_MARKET).orElseThrow();
        var week = TaxWeek.periodOf(Instant.now());
        var page = PageRequest.of(0, 25);
        hall.setTaxNextAt(week);
        accrual.closeLocation(hall.getId(), week);
        assertThat(hall.getTaxNextAt()).isNull();
        assertThat(locations.taxableLocations(city, "", page).getContent()).doesNotContain(hall);
        charges.save(new TaxCharge(hall.getId(), city, week, week, 5));
        var due = charges.save(new TaxCharge(market.getId(), city, week, week, 8));
        assertThat(charges.list(city, null, null, false, week, page).getContent()).containsExactly(due);
        assertThat(charges.list(city, market.getId(), week, true, week, page).getContent()).containsExactly(due);
    }

    @Test
    void closesTheWeekOnceAndExcludesTransfersFromProfit() {
        Long cityId = cities.findByCode("CENTRAL").orElseThrow().getId();
        var shop = locations.findByCityIdAndCode(cityId, SystemLocationCode.GENERAL_MARKET).orElseThrow();
        Instant end = TaxWeek.periodOf(Instant.now());
        Instant start = end.minus(7, ChronoUnit.DAYS);
        shop.setTaxPeriodStart(start);
        shop.setTaxNextAt(end);
        shop.setTaxPeriodRate(10);
        shop.setTaxRate(25);
        Long walletId = shop.getWallet().getId();
        ledger.move(cityId, CoinUpdateReason.SHOP_PURCHASE, shop.getId(), Map.of(walletId, 100L), Map.of(walletId, 50L));
        ledger.move(cityId, CoinUpdateReason.LOCATION_WORK_TAP, shop.getId(), Map.of(walletId, 150L), Map.of(walletId, 150L));
        ledger.move(cityId, CoinUpdateReason.ADMIN_CORRECTION, shop.getId(), Map.of(walletId, 500L));
        jdbc.update("update economy_wallet_movements set occurred_at = ? where wallet_id = ?",
                java.sql.Timestamp.from(start.plusSeconds(60)), walletId);

        accrual.closeLocation(shop.getId(), end);
        var first = charges.findByLocationIdOrderByPeriodDesc(shop.getId(), PageRequest.of(0, 25));
        assertThat(first.getContent()).singleElement().satisfies(charge -> {
            assertThat(charge.getAmount()).isEqualTo(20);
            assertThat(charge.getDueAt()).isEqualTo(TaxWeek.nextStart(end));
        });
        assertThat(shop.getTaxPeriodRate()).isEqualTo(25);
        charges.deleteAll(first.getContent());
        accrual.closeLocation(shop.getId(), end);
        assertThat(charges.findByLocationIdOrderByPeriodDesc(shop.getId(), PageRequest.of(0, 25)).getContent()).isEmpty();
    }
}
