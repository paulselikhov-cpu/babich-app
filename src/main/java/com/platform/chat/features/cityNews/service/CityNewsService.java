package com.platform.chat.features.cityNews.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.features.cityNews.dto.CityNewsItem;
import com.platform.chat.features.cityNews.entity.CityNews;
import com.platform.chat.features.cityNews.repository.CityNewsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CityNewsService {

    private final LocationRoles roles;
    private final CityNewsRepository cityNewsRepository;
    private final ChatUserRepository chatUserRepository;

    @Transactional
    public CityNewsItem publishForMayor(
            Long cityId,
            Long authorCharacterId,
            String content
    ) {
        ChatUser mayor = chatUserRepository.findById(authorCharacterId)
                .orElseThrow(() -> new IllegalStateException("Персонаж не найден"));
        if (!roles.managesCity(mayor)
                || !cityId.equals(mayor.getCityId())) {
            throw new IllegalStateException("Публиковать новости может только директор мэрии своего города");
        }

        String normalizedContent = content == null ? "" : content.trim();
        if (normalizedContent.isEmpty() || normalizedContent.length() > 1000) {
            throw new IllegalArgumentException("Новость должна содержать от 1 до 1000 символов");
        }

        CityNews news = new CityNews();
        news.setCityId(cityId);
        news.setAuthorCharacterId(authorCharacterId);
        news.setAuthorName(mayor.getCharacterName());
        news.setAuthorCivicRole(mayor.getCivicRole());
        news.setContent(normalizedContent);
        news.setCreatedAt(Instant.now());
        return toItem(cityNewsRepository.save(news));
    }

    @Transactional(readOnly = true)
    public List<CityNewsItem> getCityNews(Long cityId) {
        return cityNewsRepository.findTop50ByCityIdOrderByCreatedAtDescIdDesc(cityId)
                .stream()
                .map(this::toItem)
                .toList();
    }

    private CityNewsItem toItem(CityNews news) {
        return new CityNewsItem(
                news.getId(),
                news.getCityId(),
                news.getAuthorCharacterId(),
                news.getAuthorName(),
                news.getAuthorCivicRole(),
                news.getContent(),
                news.getCreatedAt()
        );
    }
}
