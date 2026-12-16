package com.platform.chat.features.cityNews.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.cityNews.dto.CityNewsItem;
import com.platform.chat.features.cityNews.service.CityNewsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/cities/{cityId}/news")
@RequiredArgsConstructor
public class CityNewsController {

    private final CityNewsService cityNewsService;
    private final ChatUserService chatUserService;

    @GetMapping
    public List<CityNewsItem> getCityNews(@PathVariable Long cityId, Principal principal) {
        if (principal == null) {
            throw new AccessDeniedException("Новости доступны жителям своего города");
        }
        ChatUser actor = chatUserService.getChatUserByUserNameAndCity(
                principal.getName(), cityId);
        return cityNewsService.getCityNews(cityId);
    }
}
