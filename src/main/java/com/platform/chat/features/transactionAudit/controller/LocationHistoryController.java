package com.platform.chat.features.transactionAudit.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.port.LocationAccountDirectory;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.engines.economy.repository.WalletMovementRepository;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/locations/{locationId}/wallet-history")
@RequiredArgsConstructor
public class LocationHistoryController {
    private final ChatUserService characters;
    private final LocationRepository locations;
    private final LocationRoles roles;
    private final LocationVisitPolicy visits;
    private final WalletMovementRepository movements;
    private final LocationAccountDirectory accounts;

    @GetMapping
    @Transactional(readOnly = true)
    public HistoryPage history(@PathVariable Long locationId, @RequestParam Long characterId,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "false") boolean balanceOnly, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        var visit = visits.currentVisit(characterId);
        if (visit == null || !locationId.equals(visit.locationId())) {
            throw new AccessDeniedException("Нужно войти в локацию");
        }
        var location = locations.findById(locationId)
                .orElseThrow(() -> new IllegalArgumentException("Локация не найдена"));
        var character = characters.getChatUserById(characterId);
        if (!Objects.equals(location.getCity().getId(), character.getCityId())
                || (roles.role(location, characterId) != LocationUserRole.OWNER
                    && !roles.isDirector(location, characterId))) {
            throw new AccessDeniedException("История доступна руководству локации");
        }

        if (balanceOnly) return new HistoryPage(List.of(), false, location.getWallet().getBalance());
        long walletId = location.getWallet().getId();
        var wallets = new ArrayList<>(List.of(walletId));
        if (SystemLocationCode.CITY_HALL.equals(location.getCode())) {
            accounts.taxReceiptsWalletId(character.getCityId()).ifPresent(wallets::add);
        }
        var slice = movements.findByWalletIdInOrderByIdDesc(wallets, PageRequest.of(page, 25));
        return new HistoryPage(slice.map(movement -> {
            var operation = movement.getOperation();
            return new Movement(movement.getId(), operation.getId(), operation.getOccurredAt(), operation.getReason(),
                    operation.getObjectId(), movement.getCounterpartyWalletId(), movement.getWalletId() != walletId, movement.getAmount(),
                    movement.getBalanceAfter());
        }).getContent(), slice.hasNext(), location.getWallet().getBalance());
    }

    public record HistoryPage(List<Movement> entries, boolean hasNext, long balance) {}

    public record Movement(Long id, UUID operationId, Instant occurredAt, CoinUpdateReason reason, Long objectId,
                           Long counterpartyWalletId, boolean taxReceipts, long amount, long balanceAfter) {}
}
