package com.platform.chat.features.worldPurchase;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.engines.application.dto.ApplicationSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class MapPurchaseController {
    private final ChatUserService characters;
    private final MapPurchaseService service;

    record Purchase(@Positive long placeId, @Positive Long unitId, @NotBlank @Size(max = 80) String offerId,
                    @NotBlank @Size(max = 30) String priceVersion, @NotNull UUID requestId,
                    @Size(max = 50) String code, @Size(max = 100) String name,
                    @Size(max = 500) String description, Boolean isPublic, java.util.Map<Long, String> roomCodes,
                    @Positive Long permitId) {}

    record BusinessApplication(@Positive long placeId, @Positive Long unitId, @NotBlank @Size(max = 80) String offerId,
                               @NotBlank @Size(max = 30) String priceVersion, @NotNull UUID requestId) {}

    record Listing(@NotNull Boolean listed) {}

    @GetMapping("/api/places/{placeId}/offers")
    public MapPurchaseService.Offers offers(@PathVariable Long placeId, @RequestParam Long characterId,
                                             @RequestParam(required = false) Long unitId, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return service.offers(characterId, placeId, unitId);
    }

    @PostMapping("/api/purchases")
    public MapPurchaseService.Result purchase(@RequestParam Long characterId,
                                               @Valid @RequestBody Purchase request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return service.purchase(characterId, request);
    }

    @PostMapping("/api/purchases/business-applications")
    public ApplicationSummary submit(@RequestParam Long characterId, @Valid @RequestBody BusinessApplication request,
                                     Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return service.submitBusinessApplication(characterId, request);
    }

    @GetMapping("/api/places/{placeId}/building")
    public MapPurchaseService.Management building(@PathVariable Long placeId, @RequestParam Long characterId, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return service.building(characterId, placeId);
    }

    @PutMapping("/api/places/{placeId}/units/{unitId}")
    public MapPurchaseService.Management list(@PathVariable Long placeId, @PathVariable Long unitId,
                                               @RequestParam Long characterId, @Valid @RequestBody Listing request,
                                               Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return service.listUnit(characterId, placeId, unitId, request.listed());
    }
}
