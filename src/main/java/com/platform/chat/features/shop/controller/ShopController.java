package com.platform.chat.features.shop.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.features.shop.dto.CatalogItemResponse;
import com.platform.chat.features.shop.dto.ShopBalanceResponse;
import com.platform.chat.features.shop.dto.ShopItemResponse;
import com.platform.chat.features.shop.dto.ShopPurchaseRequest;
import com.platform.chat.features.shop.dto.ShopPurchaseResponse;
import com.platform.chat.features.shop.dto.ShopRestockRequest;
import com.platform.chat.features.shop.dto.UseInventoryItemResponse;
import com.platform.chat.features.shop.dto.UserInventoryItemResponse;
import com.platform.chat.features.shop.dto.MarketRestockQuote;
import com.platform.chat.features.shop.dto.MarketRestockRequest;
import com.platform.chat.features.shop.service.ShopService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/shops")
@RequiredArgsConstructor
public class ShopController {
    private final ShopService shopService;
    private final ChatUserService chatUserService;
    private final LocationVisitPolicy visits;

    public record ShelfRequest(@NotNull UUID requestId, @Positive long price, long expectedCost) {}

    @GetMapping("/{locationId}/shelves")
    public ShopService.ShelfOverview shelves(@PathVariable Long locationId, @RequestParam Long characterId,
                                             Principal principal) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.shelves(locationId, characterId);
    }

    public record UpgradeRequest(@NotNull UUID requestId, @NotNull ShopService.Upgrade kind,
                                 @Positive long target, @Positive long expectedCost) {}

    @PostMapping("/{locationId}/shelves/buy")
    public ShopService.ShelfOverview buy(@PathVariable Long locationId, @RequestParam Long characterId,
                                         @RequestBody @Valid UpgradeRequest request, Principal principal) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.buy(locationId, characterId, request.kind(), request.target(),
                request.expectedCost(), request.requestId());
    }

    @PostMapping("/{locationId}/shelves/{catalogItemId}")
    public ShopService.ShelfOverview configureShelf(@PathVariable Long locationId, @PathVariable Long catalogItemId,
                                                     @RequestParam Long characterId, @RequestBody @Valid ShelfRequest request,
                                                     Principal principal) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.configureShelf(locationId, characterId, catalogItemId, request.price(),
                request.expectedCost(), request.requestId());
    }

    @GetMapping("/catalog")
    public List<CatalogItemResponse> getCatalog() {
        return shopService.getCatalog();
    }

    @GetMapping("/{locationId}/items")
    public List<ShopItemResponse> getItems(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.getItems(locationId, characterId);
    }

    @GetMapping("/{locationId}/balance")
    public ShopBalanceResponse getBalance(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.getBalance(locationId, characterId);
    }

    @GetMapping("/inventory")
    public List<UserInventoryItemResponse> getInventory(
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        return shopService.getInventory(characterId);
    }

    @PostMapping("/inventory/{catalogItemId}/use")
    public UseInventoryItemResponse useInventoryItem(
            @PathVariable Long catalogItemId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        return shopService.useInventoryItem(characterId, catalogItemId);
    }

    @PostMapping("/{locationId}/purchase")
    public ShopPurchaseResponse purchase(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            @Valid @RequestBody ShopPurchaseRequest request,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.purchase(locationId, characterId, request);
    }

    @PutMapping("/{locationId}/stock")
    public ShopItemResponse restock(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            @Valid @RequestBody ShopRestockRequest request,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.restock(locationId, characterId, request);
    }

    @GetMapping("/{locationId}/restock")
    public MarketRestockQuote getRestockQuote(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.getRestockQuote(locationId, characterId);
    }

    @PostMapping("/{locationId}/restock")
    public MarketRestockQuote restockMarket(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            @Valid @RequestBody MarketRestockRequest request,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.restockMarket(locationId, characterId, request);
    }

    private void assertOwnCharacter(Principal principal, Long characterId) {
        if (principal == null) {
            throw new AccessDeniedException("Требуется авторизация");
        }
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
    }
}
