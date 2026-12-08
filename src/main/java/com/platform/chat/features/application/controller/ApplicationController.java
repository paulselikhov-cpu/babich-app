package com.platform.chat.features.application.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.CivicRole;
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
 * <p>Список заявок доступен мэру своего района и сотрудникам платформы.</p>
 */
@RestController
@RequestMapping("/api/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private static final String DEFAULT_REJECT_REASON = "Отклонено по решению сотрудника мэрии";

    private final ApplicationSubmissionService submissionService;
    private final ApplicationModerationService moderationService;
    private final ApplicationQueryService queryService;
    private final ApplicationViewAssembler viewAssembler;
    private final ChatUserService chatUserService;

    @PostMapping("/register-passport")
    public ResponseEntity<ApplicationSummary> registerPassport(Principal principal) {
        ChatUser character = requireCharacter(principal);
        return ResponseEntity.ok(submissionService.submitPassport(character));
    }

    /** Одобрить заявку сотрудником мэрии, модератором или администратором. */
    @PostMapping("/{id}/approve")
    public ResponseEntity<ApplicationSummary> approveApplication(
            @PathVariable Long id,
            Principal principal) {
        ChatUser resolver = requireStaff(principal);
        return ResponseEntity.ok(ApplicationSummary.from(moderationService.approve(id, resolver)));
    }

    /** Отклонить заявку мэру своего района или сотруднику платформы. */
    @PostMapping("/{id}/reject")
    public ResponseEntity<ApplicationSummary> rejectApplication(
            @PathVariable Long id,
            @RequestParam(defaultValue = DEFAULT_REJECT_REASON) String reason,
            Principal principal) {
        ChatUser resolver = requireStaff(principal);
        return ResponseEntity.ok(ApplicationSummary.from(moderationService.reject(id, reason, resolver)));
    }

    @GetMapping("/my")
    public ResponseEntity<List<ApplicationSummary>> getMyApplications(Principal principal) {
        ChatUser character = requireCharacter(principal);
        return ResponseEntity.ok(queryService.getMyApplications(character.getUserId()));
    }

    /**
     * Мэр видит заявки своего района; ADMIN/MODERATOR — заявки всех районов.
     */
    @GetMapping("/all")
    public ResponseEntity<List<ApplicationView>> getAllApplications(Principal principal) {
        ChatUser actor = requireCharacter(principal);
        List<ApplicationSummary> applications;
        if (actor.getRole() == ChatRole.ADMIN || actor.getRole() == ChatRole.MODERATOR) {
            applications = queryService.getAllApplications();
        } else if (actor.getCivicRole() == CivicRole.MAYOR) {
            applications = moderationService.getApplicationsByDistrictId(actor.getDistrictId());
        } else {
            throw new AccessDeniedException("Доступно только мэру района и сотрудникам платформы");
        }
        return ResponseEntity.ok(viewAssembler.assemble(applications));
    }

    /**
     * Персонаж текущего запроса.
     */
    private ChatUser requireCharacter(Principal principal) {
        ChatUser character = chatUserService.getChatUserByUserName(principal.getName());
        if (character == null) {
            throw new RuntimeException("Персонаж не найден для пользователя: " + principal.getName());
        }
        return character;
    }

    /**
     * Модерация доступна мэру своего района и сотрудникам платформы.
     * AccessDeniedException → 403 (см. GlobalExceptionHandler), фронт по 403
     * показывает «нет доступа».
     */
    private ChatUser requireStaff(Principal principal) {
        ChatUser actor = requireCharacter(principal);
        if (!chatUserService.isStaff(principal.getName())) {
            throw new AccessDeniedException("Нет прав сотрудника мэрии");
        }
        return actor;
    }
}
