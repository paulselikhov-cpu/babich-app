package com.platform.chat.features.tax;

import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.TaxWeek;
import com.platform.chat.engines.economy.repository.WalletMovementRepository;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Map;

@Service
@RequiredArgsConstructor
class TaxAccrual {
    private final LocationRepository locations;
    private final WalletMovementRepository movements;
    private final WalletLedger ledger;
    private final TaxChargeRepository charges;

    @Transactional
    public void closeLocation(Long locationId, Instant now) {
        locations.lockById(locationId).ifPresent(location -> closeDue(location, now));
    }

    void closeDue(Location location, Instant now) {
        if (!location.subjectToTax()) {
            location.setTaxNextAt(null);
            return;
        }
        Instant end = location.getTaxNextAt();
        if (end == null || end.isAfter(now)) return;
        Long walletId = location.getWallet().getId();
        Long cityId = location.getCity().getId();
        ledger.move(cityId, CoinUpdateReason.TAX_PAYMENT, location.getId(), Map.of(walletId, 0L));
        while (!end.isAfter(now)) {
            Instant start = location.getTaxPeriodStart();
            long charge = movements.profit(walletId, start, end).max(BigDecimal.ZERO)
                    .multiply(BigDecimal.valueOf(location.getTaxPeriodRate(), 2))
                    .setScale(0, RoundingMode.DOWN).longValueExact();
            Instant dueAt = TaxWeek.nextStart(end);
            if (charge > 0) charges.save(new TaxCharge(location.getId(), cityId, TaxWeek.periodOf(start), dueAt, charge));
            location.setTaxPeriodRate(location.getTaxRate());
            location.setTaxPeriodStart(end);
            location.setTaxNextAt(dueAt);
            end = dueAt;
        }
    }
}
