package com.platform.chat.features.application.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.service.ChatUserService;

import com.platform.chat.engines.application.dto.ApplicationSummary;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.application.service.ApplicationQueryService;

import com.platform.chat.features.application.dto.ApplicationView;
import com.platform.chat.features.application.dto.ApplicationViewAssembler;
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


    private final LocationRoles roles;
    private final ApplicationModerationService moderationService;
    private final ApplicationQueryService queryService;
    private final ApplicationViewAssembler viewAssembler;
    private final ChatUserService chatUserService;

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
            @RequestParam String reason,
            Principal principal) {
        ChatUser resolver = requireResolver(principal, id);
        return ResponseEntity.ok(ApplicationSummary.from(moderationService.reject(id, reason, resolver)));
    }

    @GetMapping("/my")
    public ResponseEntity<List<ApplicationView>> getMyApplications(
            @RequestParam Long characterId, Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        return ResponseEntity.ok(viewAssembler.assemble(character.getCityId(), queryService.getMyApplications(
                character.getUserId(), character.getCityId())));
    }

    /**
     * Мэр видит заявки своего города; ADMIN/MODERATOR — заявки всех городов.
     */
    @GetMapping("/city")
    public ResponseEntity<ApplicationPage> getAllApplications(
            @RequestParam Long characterId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) ApplicationStatus status, Principal principal) {
        ChatUser actor = requireCharacter(principal, characterId);
        if (!roles.managesCity(actor)) {
            throw new AccessDeniedException("Доступно только мэру");
        }
        var slice = moderationService.getApplicationsByCityId(actor.getCityId(), status, page);
        return ResponseEntity.ok(new ApplicationPage(viewAssembler.assemble(actor.getCityId(), slice.getContent()), slice.hasNext()));
    }

    public record ApplicationPage(List<ApplicationView> entries, boolean hasNext) {}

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
        Long cityId = moderationService.getApplicationCityId(applicationId);
        ChatUser actor = chatUserService.getChatUserByUserNameAndCity(
                principal.getName(), cityId);
        if (!roles.managesCity(actor)) {
            throw new AccessDeniedException("Нет прав сотрудника мэрии");
        }
        return actor;
    }
}
