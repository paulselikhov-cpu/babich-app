package com.platform.chat.features.mayorEngine.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.cityNews.dto.CityNewsItem;
import com.platform.chat.features.mayorEngine.dto.MayorEngineOverview;
import com.platform.chat.features.mayorEngine.dto.PublishCityNewsRequest;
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

@RestController
@RequestMapping("/api/cities/{cityId}/mayor-engine")
@RequiredArgsConstructor
public class MayorEngineController {

    private final LocationRoles roles;
    private final MayorEngineService mayorEngineService;
    private final ChatUserService chatUserService;

    @GetMapping
    public MayorEngineOverview getOverview(@PathVariable Long cityId, Principal principal) {
        requireMayor(cityId, principal);
        return mayorEngineService.getOverview(cityId);
    }

    @PostMapping("/level-up/{targetLevel}")
    public MayorEngineOverview levelUp(
            @PathVariable Long cityId,
            @PathVariable Integer targetLevel,
            Principal principal
    ) {
        requireMayor(cityId, principal);
        return mayorEngineService.levelUp(cityId, targetLevel);
    }

    @PostMapping("/daily-actions/collect-taxes")
    public MayorEngineOverview collectTaxes(@PathVariable Long cityId, Principal principal) {
        ChatUser mayor = requireMayor(cityId, principal);
        return mayorEngineService.collectTaxes(cityId, mayor.getId());
    }

    @PostMapping("/daily-actions/distribute-bread")
    public MayorEngineOverview distributeBread(@PathVariable Long cityId, Principal principal) {
        ChatUser mayor = requireMayor(cityId, principal);
        return mayorEngineService.distributeBread(cityId, mayor.getId());
    }

    @PostMapping("/daily-actions/publish-news")
    public CityNewsItem publishNews(
            @PathVariable Long cityId,
            @Valid @RequestBody PublishCityNewsRequest request,
            Principal principal
    ) {
        ChatUser mayor = requireMayor(cityId, principal);
        return mayorEngineService.publishNews(cityId, mayor.getId(), request.content());
    }

    private ChatUser requireMayor(Long cityId, Principal principal) {
        if (principal == null) {
            throw new AccessDeniedException("Связь с системой доступна только директору мэрии своего города");
        }
        ChatUser actor = chatUserService.getChatUserByUserNameAndCity(
                principal.getName(), cityId);
        if (!roles.managesCity(actor)) {
            throw new AccessDeniedException("Связь с системой доступна только директору мэрии своего города");
        }
        return actor;
    }
}
