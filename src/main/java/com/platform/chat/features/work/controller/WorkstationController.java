package com.platform.chat.features.work.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.work.service.WorkstationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/locations/{locationId}/workstations")
@RequiredArgsConstructor
public class WorkstationController {
    private final WorkstationService workstations;
    private final ChatUserService characters;

    public record Tap(@NotNull UUID requestId, int station) {}
    public record Purchase(@NotNull UUID requestId, int target, long expectedCost) {}
    public record Assignment(@NotNull UUID requestId, int station, Long workerId, int percent) {}

    @GetMapping
    public WorkstationService.Overview overview(@PathVariable Long locationId, @RequestParam Long characterId,
                                                Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return workstations.overview(locationId, characterId);
    }

    @PostMapping("/tap")
    public WorkstationService.Tap tap(@PathVariable Long locationId, @RequestParam Long characterId,
                                     @Valid @RequestBody Tap request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return workstations.tap(locationId, characterId, request.station(), request.requestId());
    }

    @PostMapping("/install")
    public WorkstationService.Overview install(@PathVariable Long locationId, @RequestParam Long characterId,
                                                @Valid @RequestBody Purchase request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return workstations.install(locationId, characterId, request.target(), request.expectedCost(), request.requestId());
    }

    @PostMapping("/level")
    public WorkstationService.Overview level(@PathVariable Long locationId, @RequestParam Long characterId,
                                              @Valid @RequestBody Purchase request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return workstations.levelUp(locationId, characterId, request.target(), request.expectedCost(), request.requestId());
    }

    @PostMapping("/appearance")
    public WorkstationService.Overview appearance(@PathVariable Long locationId, @RequestParam Long characterId,
                                                  @Valid @RequestBody Purchase request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return workstations.changeAppearance(locationId, characterId, request.target(), request.expectedCost(), request.requestId());
    }

    @PostMapping("/assignment")
    public WorkstationService.Overview assignment(@PathVariable Long locationId, @RequestParam Long characterId,
                                                   @Valid @RequestBody Assignment request, Principal principal) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return workstations.assign(locationId, characterId, request.station(), request.workerId(), request.percent(),
                request.requestId());
    }
}
