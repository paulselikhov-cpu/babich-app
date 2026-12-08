package com.platform.chat.features.systemLocation.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.systemLocation.dto.AssignSystemLocationDirectorRequest;
import com.platform.chat.features.systemLocation.dto.DistrictSystemLocationOverview;
import com.platform.chat.features.systemLocation.dto.SystemLocationDirectorCandidate;
import com.platform.chat.features.systemLocation.service.DistrictSystemLocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/districts/{districtId}/system-locations/management")
@RequiredArgsConstructor
public class DistrictSystemLocationController {

    private final DistrictSystemLocationService systemLocationService;
    private final ChatUserService chatUserService;

    @GetMapping
    public DistrictSystemLocationOverview getOverview(@PathVariable Long districtId, Principal principal) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return systemLocationService.getOverview(districtId, actor.getId());
    }

    @PostMapping("/{locationCode}/open")
    public DistrictSystemLocationOverview open(
            @PathVariable Long districtId,
            @PathVariable String locationCode,
            Principal principal
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return systemLocationService.open(districtId, actor.getId(), locationCode);
    }

    @PutMapping("/{locationCode}/director")
    public DistrictSystemLocationOverview assignDirector(
            @PathVariable Long districtId,
            @PathVariable String locationCode,
            @Valid @RequestBody AssignSystemLocationDirectorRequest request,
            Principal principal
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return systemLocationService.assignDirector(
                districtId, actor.getId(), locationCode, request.characterId());
    }

    @GetMapping("/{locationCode}/director-candidates")
    public List<SystemLocationDirectorCandidate> getDirectorCandidates(
            @PathVariable Long districtId,
            @PathVariable String locationCode,
            @RequestParam(defaultValue = "") String namePrefix,
            Principal principal
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return systemLocationService.getDirectorCandidates(
                districtId, actor.getId(), locationCode, namePrefix);
    }

    private ChatUser requireDistrictCharacter(Long districtId, Principal principal) {
        if (principal == null) {
            throw new AccessDeniedException("Персонаж не принадлежит этому району");
        }
        return chatUserService.getChatUserByUserNameAndDistrict(principal.getName(), districtId);
    }
}
