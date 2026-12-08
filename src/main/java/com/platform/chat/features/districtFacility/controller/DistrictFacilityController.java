package com.platform.chat.features.districtFacility.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.district.entity.DistrictFacilityType;
import com.platform.chat.features.districtFacility.dto.AssignShopDirectorRequest;
import com.platform.chat.features.districtFacility.dto.DistrictExpansionOverview;
import com.platform.chat.features.districtFacility.dto.ShopDirectorCandidate;
import com.platform.chat.features.districtFacility.service.DistrictFacilityService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Objects;
import java.util.List;

@RestController
@RequestMapping("/api/districts/{districtId}/facilities")
@RequiredArgsConstructor
public class DistrictFacilityController {

    private final DistrictFacilityService facilityService;
    private final ChatUserService chatUserService;

    @GetMapping
    public DistrictExpansionOverview getOverview(@PathVariable Long districtId, Principal principal) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return facilityService.getOverview(districtId, actor.getId());
    }

    @PostMapping("/{facilityType}/purchase")
    public DistrictExpansionOverview purchase(
            @PathVariable Long districtId,
            @PathVariable DistrictFacilityType facilityType,
            Principal principal
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return facilityService.purchase(districtId, actor.getId(), facilityType);
    }

    @PutMapping("/{facilityType}/director")
    public DistrictExpansionOverview assignDirector(
            @PathVariable Long districtId,
            @PathVariable DistrictFacilityType facilityType,
            @Valid @RequestBody AssignShopDirectorRequest request,
            Principal principal
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return facilityService.assignDirector(
                districtId, actor.getId(), facilityType, request.characterId());
    }

    @GetMapping("/{facilityType}/director-candidates")
    public List<ShopDirectorCandidate> getDirectorCandidates(
            @PathVariable Long districtId,
            @PathVariable DistrictFacilityType facilityType,
            @RequestParam(defaultValue = "") String namePrefix,
            Principal principal
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, principal);
        return facilityService.getDirectorCandidates(
                districtId, actor.getId(), facilityType, namePrefix);
    }

    private ChatUser requireDistrictCharacter(Long districtId, Principal principal) {
        ChatUser actor = principal == null
                ? null
                : chatUserService.getChatUserByUserName(principal.getName());
        if (actor == null || !Objects.equals(actor.getDistrictId(), districtId)) {
            throw new AccessDeniedException("Персонаж не принадлежит этому району");
        }
        return actor;
    }
}
