package com.platform.chat.features.tax;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.port.LocationDebtPolicy;
import com.platform.chat.domain.location.port.LocationAccountDirectory;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.location.service.LocationService.LocationClosing;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class TaxService implements LocationDebtPolicy, LocationAccountDirectory {
    private final LocationRepository locations;
    private final LocationRoles roles;
    private final CityRepository cities;
    private final ChatUserRepository characters;
    private final TaxChargeRepository charges;
    private final TaxReceiptsRepository receipts;
    private final TaxAccrual accrual;
    private final WalletLedger ledger;
    private final EconomyCommands commands;
    private final EntityManager entityManager;

    record Row(long id, long locationId, String name, Instant period, Instant dueAt, long amount, boolean overdue) {}
    record Page(List<Row> entries, boolean hasNext, long receipts) {}
    record Target(long id, String name, int rate, int periodRate) {}
    record Targets(List<Target> entries, boolean hasNext) {}
    record Transfer(long amount) {}

    @Transactional(readOnly = true)
    public Page cityPage(Long cityId, Long actorId, Long locationId, Instant period, boolean overdue, int page) {
        requireMayor(cityId, characters.findById(actorId).orElseThrow());
        Instant now = Instant.now();
        var result = charges.list(cityId, locationId, period, overdue, now, PageRequest.of(page, 25));
        long balance = receipts.findById(cityId).map(account -> account.getWallet().getBalance()).orElse(0L);
        return page(result, balance, now);
    }

    @Transactional(readOnly = true)
    public Targets targets(Long cityId, Long actorId, String search, int page) {
        requireMayor(cityId, characters.findById(actorId).orElseThrow());
        var result = locations.taxableLocations(cityId, search, PageRequest.of(page, 25));
        return new Targets(result.map(this::target).getContent(), result.hasNext());
    }

    @Transactional(readOnly = true)
    public Page locationPage(Long locationId, Long actorId, int page) {
        Location location = locations.findById(locationId).orElseThrow();
        requireManager(location, characters.findById(actorId).orElseThrow());
        return page(charges.findByLocationIdOrderByPeriodDesc(locationId, PageRequest.of(page, 25)), 0, Instant.now());
    }

    @Transactional
    public Target setRate(Long cityId, Long actorId, Long locationId, int rate) {
        if (rate < 5 || rate > 50) throw new IllegalArgumentException("Ставка должна быть от 5 до 50 %");
        cities.findByIdForUpdate(cityId).orElseThrow();
        requireMayor(cityId, characters.findById(actorId).orElseThrow());
        var location = locations.lockById(locationId).orElseThrow();
        if (!cityId.equals(location.getCity().getId()) || !location.isOpen() || !location.subjectToTax()) {
            throw new AccessDeniedException("Ставка недоступна для этой локации");
        }
        accrual.closeDue(location, Instant.now());
        location.setTaxRate(rate);
        return target(location);
    }

    @Transactional
    public Transfer pay(Long locationId, Long actorId, Long chargeId) {
        ChatUser actor = characters.findById(actorId).orElseThrow();
        Long cityId = actor.getCityId();
        TaxReceipts destination = account(cityId);
        Location location = locations.lockById(locationId).orElseThrow();
        requireManager(location, actor);
        TaxCharge charge = requireCharge(chargeId, cityId);
        if (!charge.getLocationId().equals(locationId)) throw unavailable();
        long amount = charge.getAmount();
        ledger.move(cityId, CoinUpdateReason.TAX_PAYMENT, locationId,
                Map.of(location.getWallet().getId(), -amount, destination.getWallet().getId(), amount));
        charges.delete(charge);
        return new Transfer(amount);
    }

    @Transactional
    public void waive(Long cityId, Long actorId, Long chargeId) {
        cities.findByIdForUpdate(cityId).orElseThrow();
        requireMayor(cityId, characters.findById(actorId).orElseThrow());
        var observed = charges.findById(chargeId).filter(row -> row.getCityId().equals(cityId))
                .orElseThrow(this::unavailable);
        locations.lockById(observed.getLocationId()).filter(Location::subjectToTax).orElseThrow(this::unavailable);
        var charge = requireCharge(chargeId, cityId);
        if (charge.getDueAt().isAfter(Instant.now())) throw unavailable();
        charges.delete(charge);
    }

    @Transactional
    public Transfer sweep(Long cityId, Long actorId, UUID requestId) {
        return commands.execute(actorId, requestId, "tax:sweep:" + cityId, Transfer.class, actor -> {
            cities.findByIdForUpdate(cityId).orElseThrow();
            requireMayor(cityId, actor);
            var source = account(cityId).getWallet().getId();
            var treasury = hall(cityId).getWallet().getId();
            long amount = ledger.move(cityId, CoinUpdateReason.TAX_SWEEP, null, Map.of(source, 0L, treasury, 0L)).get(source);
            if (amount <= 0) throw new IllegalStateException("Нет налоговых поступлений для перевода");
            ledger.move(cityId, CoinUpdateReason.TAX_SWEEP, null, Map.of(source, -amount, treasury, amount));
            return new Transfer(amount);
        });
    }

    @EventListener
    public void closeWallet(LocationClosing event) {
        Location location = event.location();
        Long cityId = location.getCity().getId();
        Long source = location.getWallet().getId();
        if (location.getType() != LocationType.BUSINESS) {
            ledger.setBalance(cityId, source, location.getId(), 0);
            return;
        }
        Long treasury = hall(cityId).getWallet().getId();
        long amount = ledger.move(cityId, CoinUpdateReason.BUSINESS_CLOSED, location.getId(),
                Map.of(source, 0L, treasury, 0L)).get(source);
        ledger.move(cityId, CoinUpdateReason.BUSINESS_CLOSED, location.getId(), Map.of(source, -amount, treasury, amount));
        charges.deleteByLocationId(location.getId());
    }

    @Override
    public boolean hasRemovalDebt(Long locationId) {
        return charges.countByLocationIdAndDueAtLessThanEqual(locationId, Instant.now()) >= 3;
    }

    @Override
    public Set<Long> removableLocations(Long cityId, Collection<Long> locationIds) {
        return locationIds.isEmpty() ? Set.of() : charges.removableLocations(cityId, locationIds, Instant.now());
    }

    @Override
    public java.util.Optional<Long> taxReceiptsWalletId(Long cityId) {
        return receipts.findById(cityId).map(row -> row.getWallet().getId());
    }

    private Page page(Slice<TaxCharge> slice, long balance, Instant now) {
        var names = new java.util.HashMap<Long, String>();
        List<Row> rows = slice.map(row -> new Row(row.getId(), row.getLocationId(),
                names.computeIfAbsent(row.getLocationId(), id -> locations.findById(id).orElseThrow().getName()),
                row.getPeriod(), row.getDueAt(), row.getAmount(), !row.getDueAt().isAfter(now))).getContent();
        return new Page(rows, slice.hasNext(), balance);
    }

    private Target target(Location location) {
        return new Target(location.getId(), location.getName(), location.getTaxRate(), location.getTaxPeriodRate());
    }

    private TaxReceipts account(Long cityId) {
        return receipts.findById(cityId).orElseGet(() -> {
            cities.findByIdForUpdate(cityId).orElseThrow();
            return receipts.findById(cityId).orElseGet(() -> {
                var account = new TaxReceipts(cityId);
                entityManager.persist(account);
                return account;
            });
        });
    }

    private TaxCharge requireCharge(Long chargeId, Long cityId) {
        return charges.lockById(chargeId).filter(row -> row.getCityId().equals(cityId)).orElseThrow(this::unavailable);
    }

    private Location hall(Long cityId) {
        return locations.findByCityIdAndCode(cityId, SystemLocationCode.CITY_HALL).orElseThrow();
    }

    private void requireMayor(Long cityId, ChatUser actor) {
        if (!cityId.equals(actor.getCityId()) || !roles.managesCity(actor)) {
            throw new AccessDeniedException("Действие доступно мэру города");
        }
    }

    private void requireManager(Location location, ChatUser actor) {
        if (!location.subjectToTax() || !actor.getCityId().equals(location.getCity().getId())
                || !(roles.isDirector(location, actor.getId()) || roles.role(location, actor.getId()) == LocationUserRole.OWNER)) {
            throw new AccessDeniedException("Оплата доступна руководству локации");
        }
    }

    private IllegalStateException unavailable() {
        return new IllegalStateException("Начисление уже закрыто или недоступно");
    }
}
