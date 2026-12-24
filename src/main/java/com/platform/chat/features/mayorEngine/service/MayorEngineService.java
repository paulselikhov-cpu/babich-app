package com.platform.chat.features.mayorEngine.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.entity.CitySettings;
import com.platform.chat.domain.city.entity.MayorActivityEntry;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.CityMayorActivityPolicy;
import com.platform.chat.domain.city.service.CitySettingsService;
import com.platform.chat.domain.city.service.MayorActivity;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.domainEvent.events.ApplicationResolvedEvent;
import com.platform.chat.features.mayorEngine.dto.MayorEngineOverview;
import com.platform.chat.features.mayorEngine.entity.CityLevelTemplate;
import com.platform.chat.features.mayorEngine.repository.CityLevelTemplateRepository;
import com.platform.chat.features.mayorEngine.entity.MayorApplicationAction;
import com.platform.chat.features.mayorEngine.repository.MayorApplicationActionRepository;
import com.platform.chat.features.cityNews.dto.CityNewsItem;
import com.platform.chat.features.cityNews.service.CityNewsService;
import com.platform.chat.features.shop.service.BreadDistribution;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import com.platform.chat.domain.city.repository.CitySettingsRepository;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MayorEngineService {


    private final LocationRoles roles;
    private final CityRepository cityRepository;
    private final com.platform.chat.domain.city.service.CityMapChanges mapChanges;
    private final CitySettingsService citySettingsService;
    private final CitySettingsRepository citySettingsRepository;
    private final WalletLedger ledger;
    private final EconomyCommands commands;
    private final MayorActivity activity;
    private final MayorApplicationActionRepository applicationActions;
    private final ChatUserRepository chatUserRepository;
    private final LocationRepository locationRepository;
    private final CityLevelTemplateRepository levelTemplateRepository;
    private final CityNewsService cityNewsService;
    private final BreadDistribution breadDistribution;

    @Transactional(readOnly = true)
    public MayorEngineOverview getOverview(Long cityId) {
        City city = cityRepository.findById(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        Location hall = getCityHall(cityId);
        CityLevelTemplate next = levelTemplateRepository.findByLevelNumber(hall.getLocationLevel() + 1).orElse(null);
        Long cost = next == null ? null : requireUpgradeCost(next);
        long balance = hall.getWallet().getBalance();
        CitySettings settings = citySettingsRepository.findByCityId(cityId).orElseGet(CitySettings::new);
        return new MayorEngineOverview(
                cityId, city.getName(), hall.getLocationLevel(),
                levelTemplateRepository.findFirstByOrderByLevelNumberDesc()
                        .map(CityLevelTemplate::getLevelNumber).orElse(hall.getLocationLevel()),
                city.getMapVersion(),
                next == null ? null : next.getLevelNumber(),
                next == null ? null : next.getMayorFeatures(),
                cost, balance, cost != null && balance >= cost,
                activity.snapshot(city, MayorActivity.dayEnd(Instant.now())),
                CityMayorActivityPolicy.nextAvailableAt(city.getMayorNewsPublishedAt()),
                nextAvailableAt(city.getMayorBreadDistributedAt(), settings.getBreadCooldownHours()),
                settings.getBreadCooldownHours(), settings.getBreadRewardQuantity()
        );
    }

    @Transactional
    public CityNewsItem publishNews(Long cityId, Long mayorCharacterId, String content) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        ChatUser mayor = requireCurrentMayor(city, mayorCharacterId);
        Instant now = Instant.now();
        requireDailyActionAvailable(city.getMayorNewsPublishedAt(), now);

        CityNewsItem news = cityNewsService.publishForMayor(
                cityId, mayor.getId(), content);

        city.setMayorNewsPublishedAt(now);
        cityRepository.save(city);
        return news;
    }

    @Transactional
    public MayorEngineOverview distributeBread(Long cityId, Long mayorCharacterId) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        requireCurrentMayor(city, mayorCharacterId);
        CitySettings settings = citySettingsService.getOrCreate(cityId);
        Instant now = Instant.now();
        Instant availableAt = nextAvailableAt(
                city.getMayorBreadDistributedAt(), settings.getBreadCooldownHours());
        if (availableAt != null && now.isBefore(availableAt)) {
            throw new IllegalStateException("Выдавать хлеб можно только один раз за установленный период");
        }

        breadDistribution.grantToResidents(cityId, settings.getBreadRewardQuantity());

        city.setMayorBreadDistributedAt(now);
        cityRepository.save(city);
        return getOverview(cityId);
    }

    @Transactional
    public MayorEngineOverview levelUp(Long cityId, Long actorId, int targetLevel, long expectedCost, UUID requestId) {
        return commands.execute(actorId, requestId, "city:level:" + cityId + ":" + targetLevel + ":" + expectedCost,
                MayorEngineOverview.class, actor -> {
            City city = cityRepository.findByIdForUpdate(cityId)
                    .orElseThrow(() -> new IllegalArgumentException("Город не найден"));
            Location hall = locationRepository.lockSystemLocation(cityId, SystemLocationCode.CITY_HALL)
                    .orElseThrow(() -> new IllegalStateException("В городе не найдена мэрия"));
            requireCurrentMayor(city, actor.getId());
            CityLevelTemplate next = levelTemplateRepository.findByLevelNumber(hall.getLocationLevel() + 1)
                    .orElseThrow(() -> new IllegalStateException("Следующий уровень города ещё не настроен"));
            long cost = requireUpgradeCost(next);
            if (next.getLevelNumber() != targetLevel || expectedCost != cost) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Уровень или цена изменились");
            }

            ledger.move(cityId, CoinUpdateReason.LOCATION_LEVEL, hall.getId(),
                    Map.of(hall.getWallet().getId(), -cost));
            hall.setLocationLevel(targetLevel);
            activity.record(city, MayorActivityEntry.Kind.DEVELOPMENT, Instant.now());
            mapChanges.changed(city);
            return getOverview(cityId);
        });
    }

    private Location getCityHall(Long cityId) {
        return locationRepository.findByCityIdAndCode(cityId, SystemLocationCode.CITY_HALL)
                .filter(location -> location.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new IllegalStateException("В городе не найдена мэрия"));
    }

    @Transactional
    public void recordMayorApplicationResolution(ApplicationResolvedEvent event, Application application) {
        if (!application.isProcessedByMayor() || event.getApplicationId() == null
                || application.getProcessedByCharacterId() == null || applicationActions.existsById(application.getId())) {
            return;
        }
        City city = cityRepository.findByIdForUpdate(application.getCityId()).orElseThrow();
        requireCurrentMayor(city, application.getProcessedByCharacterId());
        Instant now = Instant.now();
        var action = new MayorApplicationAction();
        action.setApplicationId(application.getId());
        action.setCityId(city.getId());
        action.setMayorCharacterId(application.getProcessedByCharacterId());
        action.setProcessedAt(now);
        applicationActions.save(action);
        activity.record(city, MayorActivityEntry.Kind.APPLICATION_DECISION, now);
    }

    private long requireUpgradeCost(CityLevelTemplate template) {
        Long cost = template.getUpgradeCost();
        if (cost == null || cost <= 0) {
            throw new IllegalStateException(
                    "Для уровня " + template.getLevelNumber() + " не настроена стоимость повышения");
        }
        return cost;
    }

    private Instant nextAvailableAt(Instant lastUsedAt, int cooldownHours) {
        return lastUsedAt == null ? null : lastUsedAt.plus(Duration.ofHours(cooldownHours));
    }

    private ChatUser requireCurrentMayor(City city, Long mayorCharacterId) {
        ChatUser mayor = chatUserRepository.findById(mayorCharacterId).orElse(null);
        if (mayor == null
                || !Objects.equals(mayor.getCityId(), city.getId())
                || !roles.managesCity(mayor)) {
            throw new IllegalStateException("Действие доступно только директору мэрии");
        }
        return mayor;
    }

    private void requireDailyActionAvailable(Instant lastUsedAt, Instant now) {
        if (!CityMayorActivityPolicy.isDailyActionAvailable(lastUsedAt, now)) {
            throw new IllegalStateException("Это действие можно выполнять один раз в 24 часа");
        }
    }

}
