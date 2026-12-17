package com.platform.chat.features.application.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.service.ChatUserService;

import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.engines.application.service.ApplicationQueryService;

import com.platform.chat.features.application.dto.ApplicationView;
import com.platform.chat.features.application.dto.ApplicationViewAssembler;
import com.platform.chat.features.application.service.ApplicationSubmissionService;
import com.platform.chat.features.application.service.ApplicationModerationService;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

/**
 * REST мэрии по гражданским заявкам: подача, модерация, списки. Контроллер только
 * транслирует HTTP в команды/запросы: доменные правила живут в сервисах
 * ({@code ApplicationSubmissionService}, ядро процесса), а наружу отдаются DTO,
 * не JPA-entity.
 *
 * <p>Список заявок доступен директору мэрии своего города и сотрудникам платформы.</p>
 */
@RestController
@RequestMapping("/api/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private static final String DEFAULT_REJECT_REASON = "Отклонено по решению сотрудника мэрии";

    private final LocationRoles roles;
    private final ApplicationSubmissionService submissionService;
    private final ApplicationModerationService moderationService;
    private final ApplicationQueryService queryService;
    private final ApplicationViewAssembler viewAssembler;
    private final ChatUserService chatUserService;

    @PostMapping("/register-passport")
    public ResponseEntity<ApplicationSummary> registerPassport(
            @RequestParam Long characterId, Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        return ResponseEntity.ok(submissionService.submitPassport(character));
    }

    /** Одобрить заявку сотрудником мэрии, модератором или администратором. */
    @PostMapping("/{id}/approve")
    public ResponseEntity<ApplicationSummary> approveApplication(
            @PathVariable Long id,
            Principal principal) {
        ChatUser resolver = requireResolver(principal, id);
        return ResponseEntity.ok(ApplicationSummary.from(moderationService.approve(id, resolver)));
    }

    /** Отклонить заявку директору мэрии своего города или сотруднику платформы. */
    @PostMapping("/{id}/reject")
    public ResponseEntity<ApplicationSummary> rejectApplication(
            @PathVariable Long id,
            @RequestParam(defaultValue = DEFAULT_REJECT_REASON) String reason,
            Principal principal) {
        ChatUser resolver = requireResolver(principal, id);
        return ResponseEntity.ok(ApplicationSummary.from(moderationService.reject(id, reason, resolver)));
    }

    @GetMapping("/my")
    public ResponseEntity<List<ApplicationSummary>> getMyApplications(
            @RequestParam Long characterId, Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        return ResponseEntity.ok(queryService.getMyApplications(
                character.getUserId(), character.getCityId()));
    }

    /**
     * Мэр видит заявки своего города; ADMIN/MODERATOR — заявки всех городов.
     */
    @GetMapping("/all")
    public ResponseEntity<List<ApplicationView>> getAllApplications(
            @RequestParam Long characterId, Principal principal) {
        ChatUser actor = requireCharacter(principal, characterId);
        List<ApplicationSummary> applications;
        if (chatUserService.isPlatformStaff(principal.getName())) {
            applications = queryService.getAllApplications();
        } else if (roles.managesCity(actor)) {
            applications = moderationService.getApplicationsByCityId(actor.getCityId());
        } else {
            throw new AccessDeniedException("Доступно только директору мэрии своего города и сотрудникам платформы");
        }
        return ResponseEntity.ok(viewAssembler.assemble(applications));
    }

    /**
     * Персонаж текущего запроса.
     */
    private ChatUser requireCharacter(Principal principal, Long characterId) {
        if (principal == null) {
            throw new AccessDeniedException("Требуется авторизация");
        }
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return chatUserService.getChatUserById(characterId);
    }

    /**
     * Модерация доступна директору мэрии своего города и сотрудникам платформы.
     * AccessDeniedException → 403 (см. GlobalExceptionHandler), фронт по 403
     * показывает «нет доступа».
     */
    private ChatUser requireResolver(Principal principal, Long applicationId) {
        if (principal == null) {
            throw new AccessDeniedException("Требуется авторизация");
        }
        if (chatUserService.isPlatformStaff(principal.getName())) {
            return chatUserService.getPlatformStaffCharacter(principal.getName());
        }

        Long cityId = moderationService.getApplicationCityId(applicationId);
        ChatUser actor = chatUserService.getChatUserByUserNameAndCity(
                principal.getName(), cityId);
        if (!roles.managesCity(actor)) {
            throw new AccessDeniedException("Нет прав сотрудника мэрии");
        }
        return actor;
    }
}
