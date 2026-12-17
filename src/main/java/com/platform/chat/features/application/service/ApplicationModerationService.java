package com.platform.chat.features.application.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.repository.ApplicationRepository;
import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.engines.application.service.ApplicationQueryService;
import com.platform.chat.engines.application.service.ApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ApplicationModerationService {

    private final LocationRoles roles;
    private final ApplicationRepository applicationRepository;
    private final ChatUserRepository chatUserRepository;
    private final ApplicationService applicationService;
    private final ApplicationQueryService applicationQueryService;

    public List<ApplicationSummary> getApplicationsByCityId(Long cityId) {
        return applicationQueryService.getAllApplicationsByCityId(cityId);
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
        ResolutionScope scope = authorize(application, resolver);
        return applicationService.approveApplication(
                applicationId, resolver.getId(), scope.cityId(), scope.mayorAction());
    }

    @Transactional
    public Application reject(Long applicationId, String reason, ChatUser resolver) {
        Application application = requireApplication(applicationId);
        ResolutionScope scope = authorize(application, resolver);
        return applicationService.rejectApplication(
                applicationId, reason, resolver.getId(), scope.cityId(), scope.mayorAction());
    }

    private Application requireApplication(Long applicationId) {
        return applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Заявка не найдена: " + applicationId));
    }

    private ResolutionScope authorize(Application application, ChatUser resolver) {
        boolean platformStaff = resolver.getRole() == ChatRole.ADMIN
                || resolver.getRole() == ChatRole.MODERATOR;
        Long applicantId = application.getCharacterId();
        ChatUser applicant = applicantId == null
                ? null
                : chatUserRepository.findById(applicantId).orElse(null);
        boolean sameCity = applicant != null
                && resolver.getCityId().equals(applicant.getCityId());
        boolean mayorAction = roles.managesCity(resolver) && sameCity;

        if (!platformStaff && !mayorAction) {
            throw new AccessDeniedException(
                    "Модерация доступна директору мэрии своего города и сотрудникам платформы");
        }

        return new ResolutionScope(
                resolver.getCityId(),
                mayorAction
        );
    }

    private record ResolutionScope(Long cityId, boolean mayorAction) {
    }
}
