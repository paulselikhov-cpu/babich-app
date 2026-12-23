package com.platform.chat.features.mayorElection.scheduledCheck;

import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService.MayorOwnershipChanged;
import com.platform.chat.engines.scheduledCheck.CityCheckType;
import com.platform.chat.engines.scheduledCheck.service.ScheduledCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MayorTermSchedule {
    private final ScheduledCheckService checks;

    @EventListener
    public void update(MayorOwnershipChanged term) {
        String city = City.class.getSimpleName();
        checks.cancelPending(CityCheckType.MAYOR_ACTIVITY_EXPIRED, city, term.cityId());
        if (term.activityCheckAt() != null) {
            checks.schedule(CityCheckType.MAYOR_ACTIVITY_EXPIRED, city, term.cityId(), term.activityCheckAt());
        }
    }
}
