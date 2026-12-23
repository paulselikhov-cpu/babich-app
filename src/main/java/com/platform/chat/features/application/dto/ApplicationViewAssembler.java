package com.platform.chat.features.application.dto;

import com.platform.auth.service.UserService;
import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.domain.location.dto.BusinessPurchaseOffer;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.repository.LocationRepository;
import tools.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Собирает DTO модерации: заявки + имя заявителя.
 *
 * <p>Имя берётся через публичный API модуля {@code auth}
 * ({@link UserService#getUsernamesByIds}) — одним запросом на всю пачку, без
 * N+1 на {@code /api/applications/all}. Прямой доступ в чужой репозиторий
 * модулю заявок не нужен.</p>
 */
@Component
@RequiredArgsConstructor
public class ApplicationViewAssembler {

    private final UserService userService;
    private final ObjectMapper json;
    private final LocationRepository locations;

    public List<ApplicationView> assemble(Long cityId, List<ApplicationSummary> applications) {
        if (applications.isEmpty()) {
            return List.of();
        }

        Map<Long, String> usernamesById = userService.getUsernamesByIds(
                applications.stream()
                        .map(ApplicationSummary::userId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList());

        long total = locations.countByCityIdAndType(cityId, LocationType.BUSINESS);
        Map<Long, List<String>> stores = new java.util.HashMap<>();
        return applications.stream().map(application -> {
            var offer = json.readValue(application.payload(), BusinessPurchaseOffer.class);
            var owned = stores.computeIfAbsent(application.userId(), userId ->
                    locations.findByCityIdAndOwnerUserIdAndTypeOrderById(cityId, userId, LocationType.BUSINESS)
                            .stream().map(Location::getName).toList());
            return ApplicationView.from(application, usernamesById.get(application.userId()), offer, owned, total + 1);
        }).toList();
    }
}
