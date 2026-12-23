package com.platform.chat.features.application.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.city.repository.CityRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.application.repository.ApplicationRepository;
import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.engines.application.service.ApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;


@Service
@RequiredArgsConstructor
public class ApplicationModerationService {

    private final LocationRoles roles;
    private final ApplicationRepository applicationRepository;
    private final ChatUserRepository chatUserRepository;
    private final ApplicationService applicationService;
    private final CityRepository cities;

    public Slice<ApplicationSummary> getApplicationsByCityId(Long cityId, ApplicationStatus status, int page) {
        return applicationRepository.cityPage(cityId, status, status == ApplicationStatus.EXPIRED, Instant.now(),
                PageRequest.of(page, 25)).map(ApplicationSummary::from);
    }

    public Long getApplicationCityId(Long applicationId) {
        Long cityId = requireApplication(applicationId).getCityId();
        if (cityId == null) {
            throw new IllegalStateException("У заявки не указан город");
        }
        return cityId;
    }

    @Transactional
    public Application approve(Long applicationId, ChatUser resolver) {
        Application application = requireApplication(applicationId);
        authorize(application, resolver);
        return applicationService.approveApplication(
                applicationId, resolver.getId(), resolver.getCityId(), true);
    }

    @Transactional
    public Application reject(Long applicationId, String reason, ChatUser resolver) {
        if (reason.isBlank() || reason.length() > 500) throw new IllegalArgumentException("Укажите причину отказа");
        Application application = requireApplication(applicationId);
        authorize(application, resolver);
        return applicationService.rejectApplication(
                applicationId, reason, resolver.getId(), resolver.getCityId(), true);
    }

    private Application requireApplication(Long applicationId) {
        return applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Заявка не найдена: " + applicationId));
    }

    private void authorize(Application application, ChatUser resolver) {
        cities.findByIdForUpdate(application.getCityId()).orElseThrow();
        ChatUser current = chatUserRepository.findById(resolver.getId()).orElseThrow();
        if (!application.getCityId().equals(current.getCityId()) || !roles.managesCity(current)
                || application.getUserId().equals(current.getUserId())) {
            throw new AccessDeniedException("Решение доступно действующему мэру другого аккаунта");
        }
    }
}
