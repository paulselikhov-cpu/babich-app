package com.platform.chat.features.work.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.EnergyService;
import com.platform.chat.domain.city.entity.MayorActivityEntry;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.MayorActivity;
import com.platform.chat.domain.city.service.CityMapChanges;
import com.platform.chat.domain.worldMap.Building;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationLevel;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.engines.economy.service.CoinService;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class LocationWorkService {
    private static final int ENERGY_COST = 5;
    private static final int COINS = 20;
    private static final int COOLDOWN_SECONDS = 3;
    private static final long EXTERIOR_COST = 50;

    private final LocationRepository locations;
    private final LocationUserRepository members;
    private final LocationRoles roles;
    private final LocationVisitPolicy visits;
    private final ChatUserRepository characters;
    private final EnergyService energy;
    private final CoinService coins;
    private final EconomyCommands commands;
    private final WalletLedger ledger;
    private final MayorActivity activity;
    private final CityMapChanges mapChanges;
    private final BuildingRepository buildings;
    private final MapLayoutCatalog mapLayout;
    private final CityRepository cities;

    public record Worker(Long characterId, String name, int percent) {}

    public record Overview(boolean director, int level, Long nextLevelCost, int employeeCount,
                           Long walletBalance, int energyCost, boolean canTap, Instant nextTapAt, int coinsPerTap, int myPercent,
                           List<Worker> workers, Integer appearanceLevel, long exteriorCost, List<Integer> ownedExteriors) {}
    public record Tap(long wages, long proceeds, int energy, Instant nextTapAt) {}

    @Transactional(readOnly = true)
    public Overview overview(Long locationId, Long characterId) {
        var visit = visits.currentVisit(characterId);
        if (visit == null || !locationId.equals(visit.locationId())) {
            throw new AccessDeniedException("Нужно войти в локацию");
        }
        var actor = characters.findById(characterId).orElseThrow();
        return overview(requireLocation(locationId, actor, false), actor);
    }

    @Transactional
    public Tap tap(Long locationId, Long characterId, UUID requestId) {
        return commands.execute(characterId, requestId, "location-work:tap:" + locationId,
                Tap.class, actor -> {
            var location = requireLocation(locationId, actor, true);
            visits.requireLocation(characterId, locationId);
            var member = members.findByLocationIdAndCharacterId(locationId, characterId).orElseThrow(
                    () -> new AccessDeniedException("Работа доступна сотрудникам и руководителю"));
            boolean director = roles.isDirector(location, characterId);
            if (!canTap(member, director)) {
                throw new AccessDeniedException("Работа доступна сотрудникам и руководителю");
            }

            Instant now = Instant.now();
            Instant next = nextTap(actor);
            if (next != null && now.isBefore(next)) {
                throw new IllegalStateException("Подождите до следующего нажатия");
            }
            energy.consumeEnergy(characterId, ENERGY_COST);
            actor.setLastLocationTapAt(now);
            long wages = COINS * wagePercent(location, member, director) / 100;
            long proceeds = COINS - wages;
            coins.issueAtLocation(actor, location.getWallet().getId(), locationId, wages, proceeds);
            if (isHall(location)) {
                activity.record(location.getCity(), director ? MayorActivityEntry.Kind.MAYOR_TAP
                        : MayorActivityEntry.Kind.EMPLOYEE_TAP, now);
            }
            return new Tap(wages, proceeds, actor.getEnergy(), nextTap(actor));
        });
    }

    @Transactional
    public Overview levelUp(Long locationId, Long actorId, int target, long expectedCost, UUID requestId) {
        return commands.execute(actorId, requestId, "location:level:" + locationId + ":" + target + ":" + expectedCost,
                Overview.class, director -> {
            var location = requireManaged(locationId, director);
            if (isHall(location)) {
                throw new IllegalArgumentException("Уровень мэрии повышается в развитии города");
            }
            Long cost = nextPrice(location);
            if (cost == null || cost != expectedCost || target != location.getLocationLevel() + 1) throw stale();
            debit(location, cost, CoinUpdateReason.LOCATION_LEVEL);
            location.setLocationLevel(target);
            return overview(location, director);
        });
    }

    @Transactional
    public Overview changeAppearance(Long locationId, Long actorId, int appearanceLevel, long expectedCost, UUID requestId) {
        return commands.execute(actorId, requestId, "appearance:" + locationId + ":" + appearanceLevel + ":" + expectedCost,
                Overview.class, director -> {
            var city = cities.findByIdForUpdate(director.getCityId()).orElseThrow();
            var location = requireManaged(locationId, director);
            if (!hasOwnExterior(location) || appearanceLevel < 1 || appearanceLevel > 3
                    || appearanceLevel > location.getLocationLevel()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Облик недоступен для этой локации");
            }
            long cost = ownsExterior(location, appearanceLevel) ? 0 : EXTERIOR_COST;
            if (cost != expectedCost) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Стоимость облика изменилась");
            }
            if (cost > 0) debit(location, cost, CoinUpdateReason.LOCATION_IMPROVEMENT);
            if (location.getAppearanceLevel() != appearanceLevel) {
                location.getUpgrades().add("exterior:" + location.getAppearanceLevel());
                location.getUpgrades().add("exterior:" + appearanceLevel);
                location.setAppearanceLevel(appearanceLevel);
                mapChanges.changed(city);
            }
            return overview(location, director);
        });
    }

    private boolean ownsExterior(Location location, int level) {
        return level == 1 || location.getAppearanceLevel() == level || location.getUpgrades().contains("exterior:" + level);
    }

    private boolean hasOwnExterior(Location location) {
        if (location.getType() == LocationType.SYSTEM && !SystemLocationCode.MINT.equals(location.getCode())) {
            var plot = mapLayout.plot(location.getPlace().getLayoutKey());
            if (plot == null || plot.building() == null) return false;
        }
        return buildings.findByPlaceId(location.getPlace().getId())
                .map(building -> building.getMode() != Building.Mode.DIRECTORY)
                .orElse(true);
    }

    @Transactional
    public Overview setSalary(Long locationId, Long actorId, Long workerId, int percent, UUID requestId) {
        return commands.execute(actorId, requestId,
                "location-work:salary:" + locationId + ":" + workerId + ":" + percent,
                Overview.class, director -> {
            var location = requireManaged(locationId, director);
            if (percent < 5 || percent > 50 || percent % 5 != 0) {
                throw new IllegalArgumentException("Ставка должна быть от 5 до 50% с шагом 5 п. п.");
            }
            var worker = members.findByLocationIdAndCharacterId(locationId, workerId)
                    .filter(member -> member.getRole() == LocationUserRole.EMPLOYEE
                            || (isHall(location) && director.getId().equals(workerId)))
                    .orElseThrow(() -> new IllegalArgumentException("Работник локации не найден"));
            worker.setSalaryPercent(percent);
            return overview(location, director);
        });
    }

    private void debit(Location location, long cost, CoinUpdateReason reason) {
        ledger.move(location.getCity().getId(), reason, location.getId(), Map.of(location.getWallet().getId(), -cost));
    }

    private Overview overview(Location location, ChatUser actor) {
        Long id = actor.getId();
        boolean director = roles.isDirector(location, id);
        LocationUser membership = members.findByLocationIdAndCharacterId(location.getId(), id)
                .orElseThrow(() -> new AccessDeniedException("Работа доступна участникам локации"));
        var employees = director
                ? members.findByLocationIdAndRoleIn(location.getId(), List.of(LocationUserRole.EMPLOYEE))
                : List.<LocationUser>of();
        var workers = new ArrayList<Worker>();
        if (director && isHall(location)) workers.add(worker(membership));
        employees.forEach(employee -> workers.add(worker(employee)));
        boolean hasExterior = director && hasOwnExterior(location);
        return new Overview(director, location.getLocationLevel(), director && !isHall(location) ? nextPrice(location) : null,
                employees.size(),
                director ? location.getWallet().getBalance() : null, ENERGY_COST,
                canTap(membership, director), nextTap(actor), COINS,
                wagePercent(location, membership, director), workers,
                hasExterior ? location.getAppearanceLevel() : null,
                EXTERIOR_COST,
                hasExterior ? List.of(1, 2, 3).stream()
                        .filter(level -> ownsExterior(location, level)).toList() : List.of());
    }

    private Worker worker(LocationUser row) {
        var character = row.getCharacter();
        return new Worker(character.getId(), character.getCharacterName(), row.getSalaryPercent());
    }

    private boolean canTap(LocationUser member, boolean director) {
        return director || member.getRole() == LocationUserRole.EMPLOYEE;
    }

    private int wagePercent(Location location, LocationUser member, boolean director) {
        return director && !isHall(location) ? 0 : member.getSalaryPercent();
    }

    private Long nextPrice(Location location) {
        return LocationLevel.nextPurchaseCost(location.getLocationLevel());
    }

    private Instant nextTap(ChatUser actor) {
        return actor.getLastLocationTapAt() == null ? null : actor.getLastLocationTapAt().plusSeconds(COOLDOWN_SECONDS);
    }

    private Location requireManaged(Long locationId, ChatUser actor) {
        var location = requireLocation(locationId, actor, true);
        visits.requireLocation(actor.getId(), locationId);
        if (!roles.isDirector(location, actor.getId())) {
            throw new AccessDeniedException("Действие доступно директору");
        }
        return location;
    }

    private Location requireLocation(Long id, ChatUser actor, boolean lock) {
        Location location = (lock ? locations.lockById(id) : locations.findById(id)).orElseThrow();
        if (!actor.getCityId().equals(location.getCity().getId()) || !location.isOpen()
                || location.getType() == LocationType.DEFAULT) {
            throw new AccessDeniedException("Работа в этой локации недоступна");
        }
        return location;
    }

    private boolean isHall(Location location) {
        return SystemLocationCode.CITY_HALL.equals(location.getCode());
    }

    private ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Обновите сведения об уровне локации");
    }
}
