package com.platform.chat.features.mayorEngine.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.districtNews.dto.DistrictNewsItem;
import com.platform.chat.features.mayorEngine.dto.MayorEngineOverview;
import com.platform.chat.features.mayorEngine.dto.PublishDistrictNewsRequest;
import com.platform.chat.features.mayorEngine.service.MayorEngineService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.Objects;

@RestController
@RequestMapping("/api/districts/{districtId}/mayor-engine")
@RequiredArgsConstructor
public class MayorEngineController {

    private final MayorEngineService mayorEngineService;
    private final ChatUserService chatUserService;

    @GetMapping
    public MayorEngineOverview getOverview(@PathVariable Long districtId, Principal principal) {
        requireMayor(districtId, principal);
        return mayorEngineService.getOverview(districtId);
    }

    @PostMapping("/level-up/{targetLevel}")
    public MayorEngineOverview levelUp(
            @PathVariable Long districtId,
            @PathVariable Integer targetLevel,
            Principal principal
    ) {
        requireMayor(districtId, principal);
        return mayorEngineService.levelUp(districtId, targetLevel);
    }

    @PostMapping("/daily-actions/collect-taxes")
    public MayorEngineOverview collectTaxes(@PathVariable Long districtId, Principal principal) {
        ChatUser mayor = requireMayor(districtId, principal);
        return mayorEngineService.collectTaxes(districtId, mayor.getId());
    }

    @PostMapping("/daily-actions/distribute-bread")
    public MayorEngineOverview distributeBread(@PathVariable Long districtId, Principal principal) {
        ChatUser mayor = requireMayor(districtId, principal);
        return mayorEngineService.distributeBread(districtId, mayor.getId());
    }

    @PostMapping("/daily-actions/publish-news")
    public DistrictNewsItem publishNews(
            @PathVariable Long districtId,
            @Valid @RequestBody PublishDistrictNewsRequest request,
            Principal principal
    ) {
        ChatUser mayor = requireMayor(districtId, principal);
        return mayorEngineService.publishNews(districtId, mayor.getId(), request.content());
    }

    private ChatUser requireMayor(Long districtId, Principal principal) {
        ChatUser actor = principal == null
                ? null
                : chatUserService.getChatUserByUserName(principal.getName());
        if (actor == null
                || actor.getCivicRole() != CivicRole.MAYOR
                || !Objects.equals(actor.getDistrictId(), districtId)) {
            throw new AccessDeniedException("Связь с системой доступна только мэру своего района");
        }
        return actor;
    }
}
