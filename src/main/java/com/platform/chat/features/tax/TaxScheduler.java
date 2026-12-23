package com.platform.chat.features.tax;

import com.platform.chat.domain.location.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;

@Component
@RequiredArgsConstructor
class TaxScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(TaxScheduler.class);
    private final LocationRepository locations;
    private final TaxAccrual accrual;

    @Scheduled(fixedDelayString = "${babich.tax.check-delay-ms:15000}")
    public void closeWeeks() {
        Instant now = Instant.now();
        for (Long locationId : locations.taxDue(now, PageRequest.of(0, 100))) {
            try {
                accrual.closeLocation(locationId, now);
            } catch (RuntimeException failure) {
                LOG.warn("Could not close tax period for location {}", locationId, failure);
            }
        }
    }
}
