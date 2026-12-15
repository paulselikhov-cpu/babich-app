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
import com.platform.chat.features.shop.dto.WarehouseRestockQuote;
import com.platform.chat.features.shop.dto.WarehouseProductResponse;
import com.platform.chat.features.shop.service.ShopService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/shops")
@RequiredArgsConstructor
public class ShopController {
    private final ShopService shopService;
    private final ChatUserService chatUserService;
    private final LocationVisitPolicy visits;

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

    @GetMapping("/{locationId}/warehouse-restock-quote")
    public WarehouseRestockQuote getWarehouseRestockQuote(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.getWarehouseRestockQuote(locationId, characterId);
    }

    @PostMapping("/{locationId}/warehouse-restock")
    public WarehouseRestockQuote restockFromWarehouse(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.restockFromWarehouse(locationId, characterId);
    }

    @GetMapping("/warehouses/{locationId}/catalog")
    public List<WarehouseProductResponse> getWarehouseCatalog(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal
    ) {
        assertOwnCharacter(principal, characterId);
        visits.requireLocation(characterId, locationId);
        return shopService.getWarehouseCatalog(locationId, characterId);
    }

    private void assertOwnCharacter(Principal principal, Long characterId) {
        if (principal == null) {
            throw new AccessDeniedException("Требуется авторизация");
        }
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
    }
}
