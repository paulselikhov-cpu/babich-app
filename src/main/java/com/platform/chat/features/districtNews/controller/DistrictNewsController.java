package com.platform.chat.features.districtNews.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.districtNews.dto.DistrictNewsItem;
import com.platform.chat.features.districtNews.service.DistrictNewsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/districts/{districtId}/news")
@RequiredArgsConstructor
public class DistrictNewsController {

    private final DistrictNewsService districtNewsService;
    private final ChatUserService chatUserService;

    @GetMapping
    public List<DistrictNewsItem> getDistrictNews(@PathVariable Long districtId, Principal principal) {
        ChatUser actor = principal == null
                ? null
                : chatUserService.getChatUserByUserName(principal.getName());
        if (actor == null || !Objects.equals(actor.getDistrictId(), districtId)) {
            throw new AccessDeniedException("Новости доступны жителям своего района");
        }
        return districtNewsService.getDistrictNews(districtId);
    }
}
