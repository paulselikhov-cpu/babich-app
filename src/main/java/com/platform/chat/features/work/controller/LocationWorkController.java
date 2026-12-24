package com.platform.chat.features.work.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.work.service.LocationWorkService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/locations/{locationId}/work")
@RequiredArgsConstructor
public class LocationWorkController {
    private final LocationWorkService locationWork;
    private final ChatUserService characters;

    public record Tap(@NotNull UUID requestId) {}
    public record Purchase(@NotNull UUID requestId, int target, long expectedCost) {}
    public record Salary(@NotNull UUID requestId, @NotNull Long workerId, int percent) {}

    @GetMapping
    public LocationWorkService.Overview overview(@PathVariable Long locationId, @RequestParam Long characterId,
                                                Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationWork.overview(locationId, characterId);
    }

    @PostMapping("/tap")
    public LocationWorkService.Tap tap(@PathVariable Long locationId, @RequestParam Long characterId,
                                     @Valid @RequestBody Tap request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationWork.tap(locationId, characterId, request.requestId());
    }

    @PostMapping("/level")
    public LocationWorkService.Overview level(@PathVariable Long locationId, @RequestParam Long characterId,
                                              @Valid @RequestBody Purchase request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationWork.levelUp(locationId, characterId, request.target(), request.expectedCost(), request.requestId());
    }

    @PostMapping("/appearance")
    public LocationWorkService.Overview appearance(@PathVariable Long locationId, @RequestParam Long characterId,
                                                  @Valid @RequestBody Purchase request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationWork.changeAppearance(locationId, characterId, request.target(), request.expectedCost(), request.requestId());
    }

    @PostMapping("/salary")
    public LocationWorkService.Overview setSalary(@PathVariable Long locationId, @RequestParam Long characterId,
                                                   @Valid @RequestBody Salary request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationWork.setSalary(locationId, characterId, request.workerId(), request.percent(),
                request.requestId());
    }
}
