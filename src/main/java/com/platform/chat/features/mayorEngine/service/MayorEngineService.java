package com.platform.chat.features.mayorEngine.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.entity.DistrictSettings;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.service.DistrictMayorActivityPolicy;
import com.platform.chat.domain.district.service.DistrictSettingsService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.entity.WalletType;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.domainEvent.events.ApplicationResolvedEvent;
import com.platform.chat.engines.scheduledCheck.DistrictCheckType;
import com.platform.chat.engines.scheduledCheck.service.ScheduledCheckService;
import com.platform.chat.features.mayorEngine.dto.MayorEngineOverview;
import com.platform.chat.features.mayorEngine.dto.MayorLevelView;
import com.platform.chat.features.mayorEngine.dto.MayorTaskStatus;
import com.platform.chat.features.mayorEngine.dto.MayorTaskView;
import com.platform.chat.features.mayorEngine.entity.DistrictLevelTemplate;
import com.platform.chat.features.mayorEngine.entity.DistrictTaskProgress;
import com.platform.chat.features.mayorEngine.entity.DistrictTaskTemplate;
import com.platform.chat.features.mayorEngine.entity.MayorApplicationAction;
import com.platform.chat.features.mayorEngine.enums.DistrictTaskObjective;
import com.platform.chat.features.mayorEngine.repository.DistrictLevelTemplateRepository;
import com.platform.chat.features.mayorEngine.repository.DistrictTaskProgressRepository;
import com.platform.chat.features.mayorEngine.repository.DistrictTaskTemplateRepository;
import com.platform.chat.features.mayorEngine.repository.MayorApplicationActionRepository;
import com.platform.chat.features.districtNews.dto.DistrictNewsItem;
import com.platform.chat.features.districtNews.service.DistrictNewsService;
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

    private static final String DISTRICT_ENTITY_TYPE = District.class.getSimpleName();

    private final DistrictRepository districtRepository;
    private final com.platform.chat.domain.district.service.DistrictMapChanges mapChanges;
    private final DistrictSettingsService districtSettingsService;
    private final ChatUserRepository chatUserRepository;
    private final LocationRepository locationRepository;
    private final WalletRepository walletRepository;
    private final DistrictLevelTemplateRepository levelTemplateRepository;
    private final DistrictNewsService districtNewsService;
    private final DistrictTaskTemplateRepository taskTemplateRepository;
    private final DistrictTaskProgressRepository taskProgressRepository;
    private final MayorApplicationActionRepository applicationActionRepository;
    private final ScheduledCheckService scheduledCheckService;
    private final CatalogItemRepository catalogItemRepository;
    private final UserItemRepository userItemRepository;

    @Transactional
    public MayorEngineOverview getOverview(Long districtId) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        if (district.getMayorActivityUpdatedAt() == null || district.getMayorActivityPercent() == null) {
            resetMayorActivity(district, Instant.now());
        }

        List<DistrictLevelTemplate> levelTemplates = levelTemplateRepository.findAllByOrderByLevelNumberAsc();
        if (levelTemplates.isEmpty()) {
            throw new IllegalStateException("Не настроены шаблоны уровней района");
        }

        ensureCurrentLevelProgress(district);
        List<DistrictTaskProgress> allProgress = taskProgressRepository.findByDistrictId(districtId);
        Map<Long, List<DistrictTaskProgress>> progressByTask = allProgress.stream()
                .collect(Collectors.groupingBy(DistrictTaskProgress::getTaskTemplateId));
        List<DistrictTaskTemplate> taskTemplates = taskTemplateRepository.findAllByOrderByLevelNumberAscIdAsc();
        Map<Integer, List<DistrictTaskTemplate>> tasksByLevel = taskTemplates.stream()
                .collect(Collectors.groupingBy(
                        DistrictTaskTemplate::getLevelNumber,
                        Collectors.collectingAndThen(Collectors.toList(), list -> list.stream()
                                .sorted(Comparator.comparing(DistrictTaskTemplate::getId))
                                .toList())
                ));

        Instant now = Instant.now();
        DistrictLevelTemplate currentTemplate = levelTemplateRepository
                .findByLevelNumber(district.getDistrictLevel())
                .orElseThrow(() -> new IllegalStateException(
                        "Не настроен шаблон текущего уровня района: " + district.getDistrictLevel()));
        DistrictLevelTemplate nextTemplate = levelTemplateRepository
                .findByLevelNumber(district.getDistrictLevel() + 1)
                .orElse(null);
        long mayorOfficeBalance = getMayorOfficeWallet(districtId, false).getBalance();
        boolean mandatoryTasksCompleted = nextTemplate != null
                && allMandatoryTasksCompleted(districtId, district.getDistrictLevel());
        boolean levelUpRequirementsMet = nextTemplate != null
                && district.getDistrictXp() >= nextTemplate.getXpThreshold()
                && mandatoryTasksCompleted;
        Long nextLevelUpgradeCost = nextTemplate == null ? null : requireUpgradeCost(nextTemplate);
        List<MayorLevelView> levels = levelTemplates.stream()
                .map(template -> new MayorLevelView(
                        template.getLevelNumber(),
                        template.getXpThreshold(),
                        template.getMayorFeatures(),
                        template.getLevelNumber() <= district.getDistrictLevel(),
                        tasksByLevel.getOrDefault(template.getLevelNumber(), List.of()).stream()
                                .map(task -> toTaskView(
                                        task,
                                        progressByTask.getOrDefault(task.getId(), List.of()),
                                        template.getLevelNumber() <= district.getDistrictLevel()))
                                .toList()
                ))
                .toList();

        Instant activityExpiresAt = DistrictMayorActivityPolicy.expiresAt(
                district.getMayorActivityPercent(), district.getMayorActivityUpdatedAt());
        DistrictSettings settings = districtSettingsService.getOrCreate(districtId);
        return new MayorEngineOverview(
                district.getId(),
                district.getName(),
                district.getDistrictLevel(),
                district.getMapVersion(),
                district.getDistrictXp(),
                nextTemplate == null ? null : nextTemplate.getLevelNumber(),
                nextTemplate == null ? null : nextTemplate.getXpThreshold(),
                nextLevelUpgradeCost,
                mayorOfficeBalance,
                levelUpRequirementsMet,
                levelUpRequirementsMet && mayorOfficeBalance >= nextLevelUpgradeCost,
                nextTemplate == null ? 100 : progressPercent(
                        district.getDistrictXp() - currentTemplate.getXpThreshold(),
                        nextTemplate.getXpThreshold() - currentTemplate.getXpThreshold()),
                district.getMayorActivityPercent(),
                district.getMayorActivityUpdatedAt(),
                activityExpiresAt,
                nextAvailableAt(district.getMayorTaxesCollectedAt(), settings.getShopTaxCooldownHours()),
                DistrictMayorActivityPolicy.nextAvailableAt(district.getMayorNewsPublishedAt()),
                nextAvailableAt(district.getMayorBreadDistributedAt(), settings.getBreadCooldownHours()),
                settings.getBreadCooldownHours(),
                settings.getBreadRewardQuantity(),
                settings.getBreadRewardXp(),
                settings.getBreadRewardActivityPercent(),
                isShopOpen(districtId),
                settings.getShopTaxPercent(),
                settings.getShopTaxCooldownHours(),
                levels
        );
    }

    @Transactional
    public MayorEngineOverview collectTaxes(Long districtId, Long mayorCharacterId) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        requireCurrentMayor(district, mayorCharacterId);
        DistrictSettings settings = districtSettingsService.getOrCreate(districtId);
        if (!isShopOpen(districtId)) {
            throw new IllegalStateException("Мэр еще не открыл магазин!");
        }
        Instant now = Instant.now();
        Instant availableAt = nextAvailableAt(
                district.getMayorTaxesCollectedAt(), settings.getShopTaxCooldownHours());
        if (availableAt != null && now.isBefore(availableAt)) {
            throw new IllegalStateException("Собирать налоги с магазина можно только по установленному интервалу");
        }

        Long shopWalletId = getShopWallet(districtId, false).getId();
        Long cityHallWalletId = getMayorOfficeWallet(districtId, false).getId();
        transferShopTax(shopWalletId, cityHallWalletId, settings.getShopTaxPercent());

        district.setMayorTaxesCollectedAt(now);
        district.setDistrictXp(Math.addExact(district.getDistrictXp(), 3L));
        addMayorActivity(district, now);
        districtRepository.save(district);
        return getOverview(districtId);
    }

    @Transactional
    public DistrictNewsItem publishNews(Long districtId, Long mayorCharacterId, String content) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser mayor = requireCurrentMayor(district, mayorCharacterId);
        Instant now = Instant.now();
        requireDailyActionAvailable(district.getMayorNewsPublishedAt(), now);

        DistrictNewsItem news = districtNewsService.publishForMayor(
                districtId, mayor.getId(), content);

        district.setMayorNewsPublishedAt(now);
        district.setDistrictXp(Math.addExact(district.getDistrictXp(), 3L));
        addMayorActivity(district, now);
        districtRepository.save(district);
        return news;
    }

    @Transactional
    public MayorEngineOverview distributeBread(Long districtId, Long mayorCharacterId) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        requireCurrentMayor(district, mayorCharacterId);
        DistrictSettings settings = districtSettingsService.getOrCreate(districtId);
        Instant now = Instant.now();
        Instant availableAt = nextAvailableAt(
                district.getMayorBreadDistributedAt(), settings.getBreadCooldownHours());
        if (availableAt != null && now.isBefore(availableAt)) {
            throw new IllegalStateException("Выдавать хлеб можно только один раз за установленный период");
        }

        CatalogItem bread = catalogItemRepository.findByCode("bread")
                .orElseThrow(() -> new IllegalStateException("В каталоге не найден хлеб"));
        if (bread.getType() != CatalogItemType.FOOD) {
            throw new IllegalStateException("Товар «хлеб» в каталоге имеет неверный тип");
        }
        userItemRepository.grantItemToDistrictResidentsExceptMayor(
                districtId, bread.getId(), settings.getBreadRewardQuantity());

        district.setMayorBreadDistributedAt(now);
        district.setDistrictXp(Math.addExact(district.getDistrictXp(), settings.getBreadRewardXp()));
        addMayorActivity(district, now, settings.getBreadRewardActivityPercent());
        districtRepository.save(district);
        return getOverview(districtId);
    }

    @Transactional
    public MayorEngineOverview levelUp(Long districtId, Integer targetLevel) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        DistrictLevelTemplate currentTemplate = levelTemplateRepository
                .findByLevelNumber(district.getDistrictLevel())
                .orElseThrow(() -> new IllegalStateException(
                        "Не настроен шаблон текущего уровня района: " + district.getDistrictLevel()));
        DistrictLevelTemplate nextTemplate = levelTemplateRepository
                .findByLevelNumber(district.getDistrictLevel() + 1)
                .orElseThrow(() -> new IllegalStateException(
                        "Следующий уровень района ещё не настроен"));
        if (!Objects.equals(nextTemplate.getLevelNumber(), targetLevel)) {
            throw new IllegalStateException(
                    "Уровень района уже изменился. Обновите состояние перед повторной попыткой");
        }

        if (district.getDistrictXp() < nextTemplate.getXpThreshold()) {
            throw new IllegalStateException(
                    "Для перехода на следующий уровень району не хватает XP");
        }
        if (!allMandatoryTasksCompleted(districtId, currentTemplate.getLevelNumber())) {
            throw new IllegalStateException(
                    "Для перехода на следующий уровень завершите обязательные поручения");
        }

        long upgradeCost = requireUpgradeCost(nextTemplate);
        Wallet mayorOfficeWallet = getMayorOfficeWallet(districtId, true);
        if (mayorOfficeWallet.getBalance() < upgradeCost) {
            throw new IllegalStateException(
                    "В казне мэрии недостаточно монет: требуется " + upgradeCost
                            + ", доступно " + mayorOfficeWallet.getBalance());
        }

        mayorOfficeWallet.setBalance(Math.subtractExact(mayorOfficeWallet.getBalance(), upgradeCost));
        walletRepository.save(mayorOfficeWallet);
        district.setDistrictLevel(nextTemplate.getLevelNumber());
        mapChanges.changed(district);
        ensureCurrentLevelProgress(district);
        resetMayorActivity(district, Instant.now());
        districtRepository.save(district);
        return getOverview(districtId);
    }

    @Transactional
    public void recordMayorApplicationResolution(ApplicationResolvedEvent event, Application application) {
        if (!application.isProcessedByMayor()
                || event.getApplicationId() == null
                || application.getProcessedByCharacterId() == null
                || application.getProcessedByDistrictId() == null) {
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
                || !Objects.equals(application.getDistrictId(), application.getProcessedByDistrictId())
                || !Objects.equals(applicant.getDistrictId(), application.getProcessedByDistrictId())
                || !Objects.equals(resolver.getDistrictId(), application.getProcessedByDistrictId())) {
            return;
        }

        District district = districtRepository.findByIdForUpdate(application.getProcessedByDistrictId())
                .orElse(null);
        if (district == null || chatUserRepository.findByDistrictIdAndCivicRole(
                        district.getId(), CivicRole.MAYOR).stream()
                .noneMatch(mayor -> mayor.getId().equals(resolver.getId()))) {
            return;
        }

        MayorApplicationAction action = new MayorApplicationAction();
        action.setApplicationId(event.getApplicationId());
        action.setDistrictId(district.getId());
        action.setMayorCharacterId(resolver.getId());
        action.setProcessedAt(Instant.now());
        applicationActionRepository.save(action);

        List<DistrictTaskTemplate> taskTemplates =
                taskTemplateRepository.findByLevelNumberOrderByIdAsc(district.getDistrictLevel());
        Instant now = Instant.now();
        boolean refreshActivity = false;
        for (DistrictTaskTemplate template : taskTemplates) {
            if (template.getObjectiveType() != DistrictTaskObjective.APPLICATIONS_RESOLVED) {
                continue;
            }

            DistrictTaskProgress progress = currentProgressForUpdate(district.getId(), template);
            if (progress.getCompletedAt() != null) {
                continue;
            }

            progress.setProgress(Math.min(
                    template.getTargetCount(),
                    Math.addExact(progress.getProgress(), 1L)));
            if (progress.getProgress() >= template.getTargetCount()) {
                progress.setCompletedAt(now);
                district.setDistrictXp(Math.addExact(district.getDistrictXp(), template.getRewardXp()));
                if (template.isMandatory()) {
                    refreshActivity = true;
                }
                if (template.isRepeatable()) {
                    createProgress(district.getId(), template.getId(), progress.getCycleNumber() + 1);
                }
            }
            taskProgressRepository.save(progress);
        }

        if (refreshActivity) {
            resetMayorActivity(district, now);
        }
        districtRepository.save(district);
    }

    private void ensureCurrentLevelProgress(District district) {
        List<DistrictTaskTemplate> currentTasks =
                taskTemplateRepository.findByLevelNumberOrderByIdAsc(district.getDistrictLevel());
        for (DistrictTaskTemplate task : currentTasks) {
            currentProgressForUpdate(district.getId(), task);
        }
    }

    private DistrictTaskProgress currentProgressForUpdate(Long districtId, DistrictTaskTemplate template) {
        List<DistrictTaskProgress> cycles = taskProgressRepository
                .findByDistrictAndTemplateForUpdate(districtId, template.getId());
        if (cycles.isEmpty()) {
            return createProgress(districtId, template.getId(), 1);
        }

        DistrictTaskProgress current = cycles.get(0);
        if (current.getCompletedAt() != null && template.isRepeatable()) {
            return createProgress(districtId, template.getId(), current.getCycleNumber() + 1);
        }
        return current;
    }

    private DistrictTaskProgress createProgress(Long districtId, Long templateId, int cycleNumber) {
        DistrictTaskProgress progress = new DistrictTaskProgress();
        progress.setDistrictId(districtId);
        progress.setTaskTemplateId(templateId);
        progress.setCycleNumber(cycleNumber);
        progress.setProgress(0L);
        return taskProgressRepository.save(progress);
    }

    private boolean allMandatoryTasksCompleted(Long districtId, Integer levelNumber) {
        for (DistrictTaskTemplate template : taskTemplateRepository.findByLevelNumberOrderByIdAsc(levelNumber)) {
            if (!template.isMandatory()) {
                continue;
            }
            List<DistrictTaskProgress> cycles = taskProgressRepository
                    .findByDistrictAndTemplateForUpdate(districtId, template.getId());
            if (cycles.isEmpty() || cycles.get(0).getCompletedAt() == null) {
                return false;
            }
        }
        return true;
    }

    private Wallet getMayorOfficeWallet(Long districtId, boolean forUpdate) {
        Location cityHall = locationRepository
                .findByDistrictIdAndCode(districtId, SystemLocationCode.CITY_HALL)
                .orElseThrow(() -> new IllegalStateException(
                        "В районе не найдена системная локация «Мэрия»"));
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

    private Wallet getShopWallet(Long districtId, boolean forUpdate) {
        Location shop = locationRepository
                .findByDistrictIdAndCode(districtId, SystemLocationCode.GENERAL_MARKET)
                .orElseThrow(() -> new IllegalStateException("В районе не найден системный магазин"));
        if (shop.getType() != LocationType.SYSTEM || shop.getWallet() == null) {
            throw new IllegalStateException("У магазина не настроен кошелёк");
        }
        if (!forUpdate) {
            return shop.getWallet();
        }
        return walletRepository.findByIdForUpdate(shop.getWallet().getId())
                .orElseThrow(() -> new IllegalStateException("Кошелёк магазина не найден"));
    }

    private boolean isShopOpen(Long districtId) {
        return locationRepository.findByDistrictIdAndCode(districtId, SystemLocationCode.GENERAL_MARKET)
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

    private long requireUpgradeCost(DistrictLevelTemplate template) {
        Long cost = template.getUpgradeCost();
        if (cost == null || cost <= 0) {
            throw new IllegalStateException(
                    "Для уровня " + template.getLevelNumber() + " не настроена стоимость повышения");
        }
        return cost;
    }

    private MayorTaskView toTaskView(
            DistrictTaskTemplate template,
            List<DistrictTaskProgress> cycles,
            boolean unlocked
    ) {
        DistrictTaskProgress current = cycles.stream()
                .max(Comparator.comparing(DistrictTaskProgress::getCycleNumber))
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

    private void resetMayorActivity(District district, Instant now) {
        district.setMayorActivityPercent(DistrictMayorActivityPolicy.MAX_ACTIVITY_PERCENT);
        district.setMayorActivityUpdatedAt(now);
        scheduleMayorActivityExpiry(district);
    }

    private void scheduleMayorActivityExpiry(District district) {
        scheduledCheckService.cancelPending(
                DistrictCheckType.MAYOR_ACTIVITY_EXPIRED, DISTRICT_ENTITY_TYPE, district.getId());
        scheduledCheckService.schedule(
                DistrictCheckType.MAYOR_ACTIVITY_EXPIRED,
                DISTRICT_ENTITY_TYPE,
                district.getId(),
                DistrictMayorActivityPolicy.expiresAt(
                        district.getMayorActivityPercent(), district.getMayorActivityUpdatedAt())
        );
    }

    private void addMayorActivity(District district, Instant now) {
        addMayorActivity(district, now, 2.0);
    }

    private void addMayorActivity(District district, Instant now, double activityReward) {
        if (district.getMayorActivityUpdatedAt() == null || district.getMayorActivityPercent() == null) {
            resetMayorActivity(district, now);
        }
        if (activityReward <= 0.0) {
            return;
        }

        double currentPercent = DistrictMayorActivityPolicy.remainingPercent(
                district.getMayorActivityPercent(), district.getMayorActivityUpdatedAt(), now);
        double updatedPercent = Math.min(
                DistrictMayorActivityPolicy.MAX_ACTIVITY_PERCENT, currentPercent + activityReward);
        if (updatedPercent <= currentPercent) {
            return;
        }

        district.setMayorActivityPercent(updatedPercent);
        district.setMayorActivityUpdatedAt(now);
        scheduleMayorActivityExpiry(district);
    }

    private Instant nextAvailableAt(Instant lastUsedAt, int cooldownHours) {
        return lastUsedAt == null ? null : lastUsedAt.plus(Duration.ofHours(cooldownHours));
    }

    private ChatUser requireCurrentMayor(District district, Long mayorCharacterId) {
        ChatUser mayor = chatUserRepository.findById(mayorCharacterId).orElse(null);
        if (mayor == null
                || !Objects.equals(mayor.getDistrictId(), district.getId())
                || mayor.getCivicRole() != CivicRole.MAYOR) {
            throw new IllegalStateException("Действие доступно только действующему мэру района");
        }
        return mayor;
    }

    private void requireDailyActionAvailable(Instant lastUsedAt, Instant now) {
        if (!DistrictMayorActivityPolicy.isDailyActionAvailable(lastUsedAt, now)) {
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
