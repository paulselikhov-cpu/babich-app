package com.platform.chat.features.mayorEngine.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.entity.CitySettings;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.CityMayorActivityPolicy;
import com.platform.chat.domain.city.service.CitySettingsService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.entity.WalletType;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.domainEvent.events.ApplicationResolvedEvent;
import com.platform.chat.engines.scheduledCheck.CityCheckType;
import com.platform.chat.engines.scheduledCheck.service.ScheduledCheckService;
import com.platform.chat.features.mayorEngine.dto.MayorEngineOverview;
import com.platform.chat.features.mayorEngine.dto.MayorLevelView;
import com.platform.chat.features.mayorEngine.dto.MayorTaskStatus;
import com.platform.chat.features.mayorEngine.dto.MayorTaskView;
import com.platform.chat.features.mayorEngine.entity.CityLevelTemplate;
import com.platform.chat.features.mayorEngine.entity.CityTaskProgress;
import com.platform.chat.features.mayorEngine.entity.CityTaskTemplate;
import com.platform.chat.features.mayorEngine.entity.MayorApplicationAction;
import com.platform.chat.features.mayorEngine.enums.CityTaskObjective;
import com.platform.chat.features.mayorEngine.repository.CityLevelTemplateRepository;
import com.platform.chat.features.mayorEngine.repository.CityTaskProgressRepository;
import com.platform.chat.features.mayorEngine.repository.CityTaskTemplateRepository;
import com.platform.chat.features.mayorEngine.repository.MayorApplicationActionRepository;
import com.platform.chat.features.cityNews.dto.CityNewsItem;
import com.platform.chat.features.cityNews.service.CityNewsService;
import com.platform.chat.features.shop.entity.CatalogItem;
import com.platform.chat.features.shop.entity.CatalogItemType;
import com.platform.chat.features.shop.repository.CatalogItemRepository;
import com.platform.chat.features.shop.repository.UserItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MayorEngineService {

    private static final String CITY_ENTITY_TYPE = City.class.getSimpleName();

    private final CityRepository cityRepository;
    private final com.platform.chat.domain.city.service.CityMapChanges mapChanges;
    private final CitySettingsService citySettingsService;
    private final ChatUserRepository chatUserRepository;
    private final LocationRepository locationRepository;
    private final WalletRepository walletRepository;
    private final CityLevelTemplateRepository levelTemplateRepository;
    private final CityNewsService cityNewsService;
    private final CityTaskTemplateRepository taskTemplateRepository;
    private final CityTaskProgressRepository taskProgressRepository;
    private final MayorApplicationActionRepository applicationActionRepository;
    private final ScheduledCheckService scheduledCheckService;
    private final CatalogItemRepository catalogItemRepository;
    private final UserItemRepository userItemRepository;

    @Transactional
    public MayorEngineOverview getOverview(Long cityId) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        if (city.getMayorActivityUpdatedAt() == null || city.getMayorActivityPercent() == null) {
            resetMayorActivity(city, Instant.now());
        }

        List<CityLevelTemplate> levelTemplates = levelTemplateRepository.findAllByOrderByLevelNumberAsc();
        if (levelTemplates.isEmpty()) {
            throw new IllegalStateException("Не настроены шаблоны уровней города");
        }

        ensureCurrentLevelProgress(city);
        List<CityTaskProgress> allProgress = taskProgressRepository.findByCityId(cityId);
        Map<Long, List<CityTaskProgress>> progressByTask = allProgress.stream()
                .collect(Collectors.groupingBy(CityTaskProgress::getTaskTemplateId));
        List<CityTaskTemplate> taskTemplates = taskTemplateRepository.findAllByOrderByLevelNumberAscIdAsc();
        Map<Integer, List<CityTaskTemplate>> tasksByLevel = taskTemplates.stream()
                .collect(Collectors.groupingBy(
                        CityTaskTemplate::getLevelNumber,
                        Collectors.collectingAndThen(Collectors.toList(), list -> list.stream()
                                .sorted(Comparator.comparing(CityTaskTemplate::getId))
                                .toList())
                ));

        Instant now = Instant.now();
        CityLevelTemplate currentTemplate = levelTemplateRepository
                .findByLevelNumber(city.getCityLevel())
                .orElseThrow(() -> new IllegalStateException(
                        "Не настроен шаблон текущего уровня города: " + city.getCityLevel()));
        CityLevelTemplate nextTemplate = levelTemplateRepository
                .findByLevelNumber(city.getCityLevel() + 1)
                .orElse(null);
        long mayorOfficeBalance = getMayorOfficeWallet(cityId, false).getBalance();
        boolean mandatoryTasksCompleted = nextTemplate != null
                && allMandatoryTasksCompleted(cityId, city.getCityLevel());
        boolean levelUpRequirementsMet = nextTemplate != null
                && city.getCityXp() >= nextTemplate.getXpThreshold()
                && mandatoryTasksCompleted;
        Long nextLevelUpgradeCost = nextTemplate == null ? null : requireUpgradeCost(nextTemplate);
        List<MayorLevelView> levels = levelTemplates.stream()
                .map(template -> new MayorLevelView(
                        template.getLevelNumber(),
                        template.getXpThreshold(),
                        template.getMayorFeatures(),
                        template.getLevelNumber() <= city.getCityLevel(),
                        tasksByLevel.getOrDefault(template.getLevelNumber(), List.of()).stream()
                                .map(task -> toTaskView(
                                        task,
                                        progressByTask.getOrDefault(task.getId(), List.of()),
                                        template.getLevelNumber() <= city.getCityLevel()))
                                .toList()
                ))
                .toList();

        Instant activityExpiresAt = CityMayorActivityPolicy.expiresAt(
                city.getMayorActivityPercent(), city.getMayorActivityUpdatedAt());
        CitySettings settings = citySettingsService.getOrCreate(cityId);
        return new MayorEngineOverview(
                city.getId(),
                city.getName(),
                city.getCityLevel(),
                city.getMapVersion(),
                city.getCityXp(),
                nextTemplate == null ? null : nextTemplate.getLevelNumber(),
                nextTemplate == null ? null : nextTemplate.getXpThreshold(),
                nextLevelUpgradeCost,
                mayorOfficeBalance,
                levelUpRequirementsMet,
                levelUpRequirementsMet && mayorOfficeBalance >= nextLevelUpgradeCost,
                nextTemplate == null ? 100 : progressPercent(
                        city.getCityXp() - currentTemplate.getXpThreshold(),
                        nextTemplate.getXpThreshold() - currentTemplate.getXpThreshold()),
                city.getMayorActivityPercent(),
                city.getMayorActivityUpdatedAt(),
                activityExpiresAt,
                nextAvailableAt(city.getMayorTaxesCollectedAt(), settings.getShopTaxCooldownHours()),
                CityMayorActivityPolicy.nextAvailableAt(city.getMayorNewsPublishedAt()),
                nextAvailableAt(city.getMayorBreadDistributedAt(), settings.getBreadCooldownHours()),
                settings.getBreadCooldownHours(),
                settings.getBreadRewardQuantity(),
                settings.getBreadRewardXp(),
                settings.getBreadRewardActivityPercent(),
                isShopOpen(cityId),
                settings.getShopTaxPercent(),
                settings.getShopTaxCooldownHours(),
                levels
        );
    }

    @Transactional
    public MayorEngineOverview collectTaxes(Long cityId, Long mayorCharacterId) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        requireCurrentMayor(city, mayorCharacterId);
        CitySettings settings = citySettingsService.getOrCreate(cityId);
        if (!isShopOpen(cityId)) {
            throw new IllegalStateException("Мэр еще не открыл магазин!");
        }
        Instant now = Instant.now();
        Instant availableAt = nextAvailableAt(
                city.getMayorTaxesCollectedAt(), settings.getShopTaxCooldownHours());
        if (availableAt != null && now.isBefore(availableAt)) {
            throw new IllegalStateException("Собирать налоги с магазина можно только по установленному интервалу");
        }

        Long shopWalletId = getShopWallet(cityId, false).getId();
        Long cityHallWalletId = getMayorOfficeWallet(cityId, false).getId();
        transferShopTax(shopWalletId, cityHallWalletId, settings.getShopTaxPercent());

        city.setMayorTaxesCollectedAt(now);
        city.setCityXp(Math.addExact(city.getCityXp(), 3L));
        addMayorActivity(city, now);
        cityRepository.save(city);
        return getOverview(cityId);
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
        city.setCityXp(Math.addExact(city.getCityXp(), 3L));
        addMayorActivity(city, now);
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

        CatalogItem bread = catalogItemRepository.findByCode("bread")
                .orElseThrow(() -> new IllegalStateException("В каталоге не найден хлеб"));
        if (bread.getType() != CatalogItemType.FOOD) {
            throw new IllegalStateException("Товар «хлеб» в каталоге имеет неверный тип");
        }
        userItemRepository.grantItemToCityResidentsExceptMayor(
                cityId, bread.getId(), settings.getBreadRewardQuantity());

        city.setMayorBreadDistributedAt(now);
        city.setCityXp(Math.addExact(city.getCityXp(), settings.getBreadRewardXp()));
        addMayorActivity(city, now, settings.getBreadRewardActivityPercent());
        cityRepository.save(city);
        return getOverview(cityId);
    }

    @Transactional
    public MayorEngineOverview levelUp(Long cityId, Integer targetLevel) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        CityLevelTemplate currentTemplate = levelTemplateRepository
                .findByLevelNumber(city.getCityLevel())
                .orElseThrow(() -> new IllegalStateException(
                        "Не настроен шаблон текущего уровня города: " + city.getCityLevel()));
        CityLevelTemplate nextTemplate = levelTemplateRepository
                .findByLevelNumber(city.getCityLevel() + 1)
                .orElseThrow(() -> new IllegalStateException(
                        "Следующий уровень города ещё не настроен"));
        if (!Objects.equals(nextTemplate.getLevelNumber(), targetLevel)) {
            throw new IllegalStateException(
                    "Уровень города уже изменился. Обновите состояние перед повторной попыткой");
        }

        if (city.getCityXp() < nextTemplate.getXpThreshold()) {
            throw new IllegalStateException(
                    "Для перехода на следующий уровень городу не хватает XP");
        }
        if (!allMandatoryTasksCompleted(cityId, currentTemplate.getLevelNumber())) {
            throw new IllegalStateException(
                    "Для перехода на следующий уровень завершите обязательные поручения");
        }

        long upgradeCost = requireUpgradeCost(nextTemplate);
        Wallet mayorOfficeWallet = getMayorOfficeWallet(cityId, true);
        if (mayorOfficeWallet.getBalance() < upgradeCost) {
            throw new IllegalStateException(
                    "В казне мэрии недостаточно монет: требуется " + upgradeCost
                            + ", доступно " + mayorOfficeWallet.getBalance());
        }

        mayorOfficeWallet.setBalance(Math.subtractExact(mayorOfficeWallet.getBalance(), upgradeCost));
        walletRepository.save(mayorOfficeWallet);
        city.setCityLevel(nextTemplate.getLevelNumber());
        mapChanges.changed(city);
        ensureCurrentLevelProgress(city);
        resetMayorActivity(city, Instant.now());
        cityRepository.save(city);
        return getOverview(cityId);
    }

    @Transactional
    public void recordMayorApplicationResolution(ApplicationResolvedEvent event, Application application) {
        if (!application.isProcessedByMayor()
                || event.getApplicationId() == null
                || application.getProcessedByCharacterId() == null
                || application.getProcessedByCityId() == null) {
            return;
        }
        if (applicationActionRepository.existsById(event.getApplicationId())) {
            return;
        }

        ChatUser applicant = event.getCharacterId() == null
                ? null
                : chatUserRepository.findById(event.getCharacterId()).orElse(null);
        ChatUser resolver = chatUserRepository.findById(application.getProcessedByCharacterId()).orElse(null);
        if (applicant == null || resolver == null
                || !Objects.equals(application.getCityId(), application.getProcessedByCityId())
                || !Objects.equals(applicant.getCityId(), application.getProcessedByCityId())
                || !Objects.equals(resolver.getCityId(), application.getProcessedByCityId())) {
            return;
        }

        City city = cityRepository.findByIdForUpdate(application.getProcessedByCityId())
                .orElse(null);
        if (city == null || chatUserRepository.findByCityIdAndCivicRole(
                        city.getId(), CivicRole.MAYOR).stream()
                .noneMatch(mayor -> mayor.getId().equals(resolver.getId()))) {
            return;
        }

        MayorApplicationAction action = new MayorApplicationAction();
        action.setApplicationId(event.getApplicationId());
        action.setCityId(city.getId());
        action.setMayorCharacterId(resolver.getId());
        action.setProcessedAt(Instant.now());
        applicationActionRepository.save(action);

        List<CityTaskTemplate> taskTemplates =
                taskTemplateRepository.findByLevelNumberOrderByIdAsc(city.getCityLevel());
        Instant now = Instant.now();
        boolean refreshActivity = false;
        for (CityTaskTemplate template : taskTemplates) {
            if (template.getObjectiveType() != CityTaskObjective.APPLICATIONS_RESOLVED) {
                continue;
            }

            CityTaskProgress progress = currentProgressForUpdate(city.getId(), template);
            if (progress.getCompletedAt() != null) {
                continue;
            }

            progress.setProgress(Math.min(
                    template.getTargetCount(),
                    Math.addExact(progress.getProgress(), 1L)));
            if (progress.getProgress() >= template.getTargetCount()) {
                progress.setCompletedAt(now);
                city.setCityXp(Math.addExact(city.getCityXp(), template.getRewardXp()));
                if (template.isMandatory()) {
                    refreshActivity = true;
                }
                if (template.isRepeatable()) {
                    createProgress(city.getId(), template.getId(), progress.getCycleNumber() + 1);
                }
            }
            taskProgressRepository.save(progress);
        }

        if (refreshActivity) {
            resetMayorActivity(city, now);
        }
        cityRepository.save(city);
    }

    private void ensureCurrentLevelProgress(City city) {
        List<CityTaskTemplate> currentTasks =
                taskTemplateRepository.findByLevelNumberOrderByIdAsc(city.getCityLevel());
        for (CityTaskTemplate task : currentTasks) {
            currentProgressForUpdate(city.getId(), task);
        }
    }

    private CityTaskProgress currentProgressForUpdate(Long cityId, CityTaskTemplate template) {
        List<CityTaskProgress> cycles = taskProgressRepository
                .findByCityAndTemplateForUpdate(cityId, template.getId());
        if (cycles.isEmpty()) {
            return createProgress(cityId, template.getId(), 1);
        }

        CityTaskProgress current = cycles.get(0);
        if (current.getCompletedAt() != null && template.isRepeatable()) {
            return createProgress(cityId, template.getId(), current.getCycleNumber() + 1);
        }
        return current;
    }

    private CityTaskProgress createProgress(Long cityId, Long templateId, int cycleNumber) {
        CityTaskProgress progress = new CityTaskProgress();
        progress.setCityId(cityId);
        progress.setTaskTemplateId(templateId);
        progress.setCycleNumber(cycleNumber);
        progress.setProgress(0L);
        return taskProgressRepository.save(progress);
    }

    private boolean allMandatoryTasksCompleted(Long cityId, Integer levelNumber) {
        for (CityTaskTemplate template : taskTemplateRepository.findByLevelNumberOrderByIdAsc(levelNumber)) {
            if (!template.isMandatory()) {
                continue;
            }
            List<CityTaskProgress> cycles = taskProgressRepository
                    .findByCityAndTemplateForUpdate(cityId, template.getId());
            if (cycles.isEmpty() || cycles.get(0).getCompletedAt() == null) {
                return false;
            }
        }
        return true;
    }

    private Wallet getMayorOfficeWallet(Long cityId, boolean forUpdate) {
        Location cityHall = locationRepository
                .findByCityIdAndCode(cityId, SystemLocationCode.CITY_HALL)
                .orElseThrow(() -> new IllegalStateException(
                        "В городе не найдена системная локация «Мэрия»"));
        if (cityHall.getType() != LocationType.SYSTEM || cityHall.getWallet() == null) {
            throw new IllegalStateException("У мэрии не настроен кошелёк");
        }
        Long walletId = cityHall.getWallet().getId();
        Wallet wallet = (forUpdate
                ? walletRepository.findByIdForUpdate(walletId)
                : walletRepository.findById(walletId))
                .orElseThrow(() -> new IllegalStateException(
                        "Кошелёк мэрии не найден: " + cityHall.getId()));
        if (wallet.getWalletType() != WalletType.LOCATION_WALLET) {
            throw new IllegalStateException("Для мэрии требуется кошелёк локации");
        }
        return wallet;
    }

    private Wallet getShopWallet(Long cityId, boolean forUpdate) {
        Location shop = locationRepository
                .findByCityIdAndCode(cityId, SystemLocationCode.GENERAL_MARKET)
                .orElseThrow(() -> new IllegalStateException("В городе не найден системный магазин"));
        if (shop.getType() != LocationType.SYSTEM || shop.getWallet() == null) {
            throw new IllegalStateException("У магазина не настроен кошелёк");
        }
        if (!forUpdate) {
            return shop.getWallet();
        }
        return walletRepository.findByIdForUpdate(shop.getWallet().getId())
                .orElseThrow(() -> new IllegalStateException("Кошелёк магазина не найден"));
    }

    private boolean isShopOpen(Long cityId) {
        return locationRepository.findByCityIdAndCode(cityId, SystemLocationCode.GENERAL_MARKET)
                .filter(location -> location.getType() == LocationType.SYSTEM)
                .map(Location::isOpen)
                .orElse(false);
    }

    private long calculateShopTax(long balance, int percent) {
        return (balance / 100) * percent + ((balance % 100) * percent) / 100;
    }

    private void transferShopTax(Long shopWalletId, Long cityHallWalletId, int taxPercent) {
        List<Long> walletIds = List.of(shopWalletId, cityHallWalletId).stream().sorted().toList();
        Map<Long, Wallet> lockedWallets = walletIds.stream()
                .collect(Collectors.toMap(
                        id -> id,
                        id -> walletRepository.findByIdForUpdate(id)
                                .orElseThrow(() -> new IllegalStateException("Кошелёк не найден: " + id))
                ));
        Wallet shopWallet = lockedWallets.get(shopWalletId);
        Wallet cityHallWallet = lockedWallets.get(cityHallWalletId);
        long amount = calculateShopTax(shopWallet.getBalance(), taxPercent);
        if (amount <= 0) {
            throw new IllegalStateException("В кассе магазина пока нет налогов для сбора");
        }
        shopWallet.setBalance(Math.subtractExact(shopWallet.getBalance(), amount));
        cityHallWallet.setBalance(Math.addExact(cityHallWallet.getBalance(), amount));
        walletRepository.saveAll(List.of(shopWallet, cityHallWallet));
    }

    private long requireUpgradeCost(CityLevelTemplate template) {
        Long cost = template.getUpgradeCost();
        if (cost == null || cost <= 0) {
            throw new IllegalStateException(
                    "Для уровня " + template.getLevelNumber() + " не настроена стоимость повышения");
        }
        return cost;
    }

    private MayorTaskView toTaskView(
            CityTaskTemplate template,
            List<CityTaskProgress> cycles,
            boolean unlocked
    ) {
        CityTaskProgress current = cycles.stream()
                .max(Comparator.comparing(CityTaskProgress::getCycleNumber))
                .orElse(null);
        long progress = current == null ? 0L : current.getProgress();
        boolean completed = current != null && current.getCompletedAt() != null;
        long completedCycles = cycles.stream()
                .filter(cycle -> cycle.getCompletedAt() != null)
                .count();
        MayorTaskStatus status = !unlocked
                ? MayorTaskStatus.LOCKED
                : completed && !template.isRepeatable()
                ? MayorTaskStatus.COMPLETED
                : MayorTaskStatus.IN_PROGRESS;
        return new MayorTaskView(
                template.getCode(),
                template.getTitle(),
                template.getDescription(),
                template.isMandatory(),
                template.isRepeatable(),
                progress,
                template.getTargetCount(),
                template.getRewardXp(),
                progressPercent(progress, template.getTargetCount()),
                completedCycles,
                status
        );
    }

    private void resetMayorActivity(City city, Instant now) {
        city.setMayorActivityPercent(CityMayorActivityPolicy.MAX_ACTIVITY_PERCENT);
        city.setMayorActivityUpdatedAt(now);
        scheduleMayorActivityExpiry(city);
    }

    private void scheduleMayorActivityExpiry(City city) {
        scheduledCheckService.cancelPending(
                CityCheckType.MAYOR_ACTIVITY_EXPIRED, CITY_ENTITY_TYPE, city.getId());
        scheduledCheckService.schedule(
                CityCheckType.MAYOR_ACTIVITY_EXPIRED,
                CITY_ENTITY_TYPE,
                city.getId(),
                CityMayorActivityPolicy.expiresAt(
                        city.getMayorActivityPercent(), city.getMayorActivityUpdatedAt())
        );
    }

    private void addMayorActivity(City city, Instant now) {
        addMayorActivity(city, now, 2.0);
    }

    private void addMayorActivity(City city, Instant now, double activityReward) {
        if (city.getMayorActivityUpdatedAt() == null || city.getMayorActivityPercent() == null) {
            resetMayorActivity(city, now);
        }
        if (activityReward <= 0.0) {
            return;
        }

        double currentPercent = CityMayorActivityPolicy.remainingPercent(
                city.getMayorActivityPercent(), city.getMayorActivityUpdatedAt(), now);
        double updatedPercent = Math.min(
                CityMayorActivityPolicy.MAX_ACTIVITY_PERCENT, currentPercent + activityReward);
        if (updatedPercent <= currentPercent) {
            return;
        }

        city.setMayorActivityPercent(updatedPercent);
        city.setMayorActivityUpdatedAt(now);
        scheduleMayorActivityExpiry(city);
    }

    private Instant nextAvailableAt(Instant lastUsedAt, int cooldownHours) {
        return lastUsedAt == null ? null : lastUsedAt.plus(Duration.ofHours(cooldownHours));
    }

    private ChatUser requireCurrentMayor(City city, Long mayorCharacterId) {
        ChatUser mayor = chatUserRepository.findById(mayorCharacterId).orElse(null);
        if (mayor == null
                || !Objects.equals(mayor.getCityId(), city.getId())
                || mayor.getCivicRole() != CivicRole.MAYOR) {
            throw new IllegalStateException("Действие доступно только действующему мэру города");
        }
        return mayor;
    }

    private void requireDailyActionAvailable(Instant lastUsedAt, Instant now) {
        if (!CityMayorActivityPolicy.isDailyActionAvailable(lastUsedAt, now)) {
            throw new IllegalStateException("Это действие можно выполнять один раз в 24 часа");
        }
    }

    private int progressPercent(long progress, long target) {
        if (target <= 0) {
            return 0;
        }
        return (int) Math.min(100, Math.max(0, progress * 100.0 / target));
    }
}
