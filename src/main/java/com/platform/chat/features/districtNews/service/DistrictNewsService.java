package com.platform.chat.features.districtNews.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.features.districtNews.dto.DistrictNewsItem;
import com.platform.chat.features.districtNews.entity.DistrictNews;
import com.platform.chat.features.districtNews.repository.DistrictNewsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DistrictNewsService {

    private final DistrictNewsRepository districtNewsRepository;
    private final ChatUserRepository chatUserRepository;

    @Transactional
    public DistrictNewsItem publishForMayor(
            Long districtId,
            Long authorCharacterId,
            String content
    ) {
        ChatUser mayor = chatUserRepository.findById(authorCharacterId)
                .orElseThrow(() -> new IllegalStateException("Персонаж-мэр не найден"));
        if (mayor.getCivicRole() != CivicRole.MAYOR
                || !districtId.equals(mayor.getDistrictId())) {
            throw new IllegalStateException("Публиковать новости может только мэр своего района");
        }

        String normalizedContent = content == null ? "" : content.trim();
        if (normalizedContent.isEmpty() || normalizedContent.length() > 1000) {
            throw new IllegalArgumentException("Новость должна содержать от 1 до 1000 символов");
        }

        DistrictNews news = new DistrictNews();
        news.setDistrictId(districtId);
        news.setAuthorCharacterId(authorCharacterId);
        news.setAuthorName(mayor.getCharacterName());
        news.setAuthorCivicRole(mayor.getCivicRole());
        news.setContent(normalizedContent);
        news.setCreatedAt(Instant.now());
        return toItem(districtNewsRepository.save(news));
    }

    @Transactional(readOnly = true)
    public List<DistrictNewsItem> getDistrictNews(Long districtId) {
        return districtNewsRepository.findTop50ByDistrictIdOrderByCreatedAtDescIdDesc(districtId)
                .stream()
                .map(this::toItem)
                .toList();
    }

    private DistrictNewsItem toItem(DistrictNews news) {
        return new DistrictNewsItem(
                news.getId(),
                news.getDistrictId(),
                news.getAuthorCharacterId(),
                news.getAuthorName(),
                news.getAuthorCivicRole(),
                news.getContent(),
                news.getCreatedAt()
        );
    }
}
