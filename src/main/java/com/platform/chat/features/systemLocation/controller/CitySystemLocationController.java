package com.platform.chat.features.systemLocation.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.systemLocation.dto.AssignSystemLocationDirectorRequest;
import com.platform.chat.features.systemLocation.dto.CitySystemLocationOverview;
import com.platform.chat.features.systemLocation.dto.SystemLocationDirectorCandidate;
import com.platform.chat.features.systemLocation.service.CitySystemLocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/cities/{cityId}/system-locations/management")
@RequiredArgsConstructor
public class CitySystemLocationController {

    private final CitySystemLocationService systemLocationService;
    private final ChatUserService chatUserService;

    @GetMapping
    public CitySystemLocationOverview getOverview(@PathVariable Long cityId, Principal principal) {
        ChatUser actor = requireCityCharacter(cityId, principal);
        return systemLocationService.getOverview(cityId, actor.getId());
    }

    @GetMapping("/mint/{placeId}/offer")
    public CitySystemLocationService.MintOffer mintOffer(
            @PathVariable Long cityId,
            @PathVariable Long placeId,
            Principal principal
    ) {
        ChatUser actor = requireCityCharacter(cityId, principal);
        return systemLocationService.mintOffer(cityId, actor.getId(), placeId);
    }

    @PostMapping("/mint/{placeId}")
    public CitySystemLocationService.MintOpening openMint(
            @PathVariable Long cityId, @PathVariable Long placeId, @RequestParam long expectedCost,
            @RequestParam UUID requestId, Principal principal
    ) {
        ChatUser actor = requireCityCharacter(cityId, principal);
        return systemLocationService.openMint(cityId, actor.getId(), placeId, expectedCost, requestId);
    }

    @PutMapping("/{locationCode}/director")
    public CitySystemLocationOverview assignDirector(
            @PathVariable Long cityId,
            @PathVariable String locationCode,
            @Valid @RequestBody AssignSystemLocationDirectorRequest request,
            Principal principal
    ) {
        ChatUser actor = requireCityCharacter(cityId, principal);
        return systemLocationService.assignDirector(
                cityId, actor.getId(), locationCode, request.characterId());
    }

    @GetMapping("/{locationCode}/director-candidates")
    public List<SystemLocationDirectorCandidate> getDirectorCandidates(
            @PathVariable Long cityId,
            @PathVariable String locationCode,
            @RequestParam(defaultValue = "") String namePrefix,
            Principal principal
    ) {
        ChatUser actor = requireCityCharacter(cityId, principal);
        return systemLocationService.getDirectorCandidates(
                cityId, actor.getId(), locationCode, namePrefix);
    }

    private ChatUser requireCityCharacter(Long cityId, Principal principal) {
        if (principal == null) {
            throw new AccessDeniedException("Персонаж не принадлежит этому городу");
        }
        return chatUserService.getChatUserByUserNameAndCity(principal.getName(), cityId);
    }
}
