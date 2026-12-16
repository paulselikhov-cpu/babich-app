package com.platform.chat.features.mayorElection.scheduledCheck;

import com.platform.chat.domain.city.entity.City;
import com.platform.chat.engines.scheduledCheck.CityCheckType;
import com.platform.chat.engines.scheduledCheck.entity.ScheduledCheck;
import com.platform.chat.engines.scheduledCheck.models.ScheduledCheckHandler;
import com.platform.chat.features.mayorElection.service.ElectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MayorActivityExpired implements ScheduledCheckHandler {

    private final ElectionService electionService;

    @Override
    public String checkType() {
        return CityCheckType.MAYOR_ACTIVITY_EXPIRED;
    }

    @Override
    public void handle(ScheduledCheck check) {
        if (!City.class.getSimpleName().equals(check.getEntityType())) {
            throw new IllegalArgumentException("Проверка активности ожидает город");
        }
        electionService.startInactivityElection(check.getEntityId(), check.getDueAt());
    }
}
