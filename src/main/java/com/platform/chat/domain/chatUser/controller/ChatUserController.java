package com.platform.chat.domain.chatUser.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.chatUser.dto.CharacterUpdateRequest;
import com.platform.chat.domain.chatUser.dto.CharacterRankingEntry;
import com.platform.chat.domain.chatUser.dto.CreateChatUserRequest;
import com.platform.chat.domain.chatUser.dto.DistrictMayorView;
import com.platform.chat.domain.chatUser.dto.PublicCharacterProfile;
import com.platform.chat.domain.chatUser.dto.RoleUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/chat/users")
@RequiredArgsConstructor
public class ChatUserController {

    private final ChatUserService chatUserService;

    @GetMapping
    public ResponseEntity<List<ChatUser>> getAllChatUsers(Principal principal) {
        // Отдаёт всех персонажей платформы (включая балансы) — только ADMIN.
        // UI этот список не использует: админская таблица ходит в /district/{id}.
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(chatUserService.getAllChatUsers());
    }

    @GetMapping("/{id}")
    public Object getChatUserById(
            @PathVariable Long id,
            @RequestParam Long characterId,
            Principal principal) {
        if (id.equals(characterId)) {
            chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
            return chatUserService.getChatUserById(id);
        }
        return chatUserService.publicProfile(principal.getName(), characterId, id);
    }

    @GetMapping("/{id}/level")
    public Long getChatUserLevelById(@PathVariable Long id, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), id);
        return chatUserService.getChatUserLevelById(id);
    }

    /**
     * GET /api/chat/users/{userId}/characters?districtId={districtId}
     * Персонаж авторизованного аккаунта в районе.
     * 204 No Content, если персонажа в этом районе ещё нет: для онбординга это
     * нормальное состояние, а не ошибка (фронт показывает «Создать персонажа»).
     * Вызывается до создания персонажа, поэтому проверяем
     * владение аккаунтом (userId из запроса), а не персонажем.
     */
    @GetMapping("/{userId}/characters")
    public ResponseEntity<ChatUser> getChatUserByUserIdAndDistrict(
            @PathVariable Long userId,
            @RequestParam Long districtId,
            Principal principal) {
        chatUserService.assertAccountIsSelfOrAdmin(principal.getName(), userId);
        return chatUserService.findChatUserByUserIdAndDistrictId(userId, districtId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/top")
    public List<CharacterRankingEntry> getTopChatUsers(
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return chatUserService.getTopChatUsers(
                chatUserService.getChatUserById(characterId).getDistrictId());
    }

    /** Порог XP следующего уровня персонажа*/
    @GetMapping("/{id}/xp-threshold")
    public Long getChatUserXpThreshold(@PathVariable Long id, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), id);
        return chatUserService.getChatUserXpThresholdById(id);
    }

    /** Список персонажей района — для админской таблицы. */
    @GetMapping("/district/{districtId}")
    public ResponseEntity<List<ChatUser>> listDistrictCharacters(
            @PathVariable Long districtId,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(chatUserService.listByDistrict(districtId));
    }

    @GetMapping("/district/{districtId}/mayor")
    public ResponseEntity<DistrictMayorView> getDistrictMayor(
            @PathVariable Long districtId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        if (!districtId.equals(chatUserService.getChatUserById(characterId).getDistrictId())) {
            throw new AccessDeniedException("Доступ к данным другого района запрещён");
        }
        return chatUserService.findMayorByDistrictId(districtId)
                .map(mayor -> ResponseEntity.ok(
                        new DistrictMayorView(mayor.getId(), mayor.getCharacterName())))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /**
     * Создать персонажа в указанном районе — для своего аккаунта
     * или для любого, если вызывающий ADMIN.
     */
    @PostMapping("/{userId}/characters")
    public ResponseEntity<ChatUser> createChatUser(
            @PathVariable Long userId,
            @Valid @RequestBody CreateChatUserRequest request,
            Principal principal) {
        chatUserService.assertAccountIsSelfOrAdmin(principal.getName(), userId);
        return ResponseEntity.ok(chatUserService.createChatUser(userId, request));
    }

    /** Сменить роль персонажа. Только ADMIN. */
    @PutMapping("/{characterId}/role")
    public ResponseEntity<?> updateRole(
            @PathVariable Long characterId,
            @RequestBody RoleUpdateRequest request,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (request.role() == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Роль не указана"));
        }
        try {
            return ResponseEntity.ok(chatUserService.updateRole(characterId, request.role()));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    /** Обновить поля персонажа. Только ADMIN. null в теле — не менять поле. */
    @PutMapping("/{characterId}/settings")
    public ResponseEntity<?> updateCharacterSettings(
            @PathVariable Long characterId,
            @RequestBody CharacterUpdateRequest request,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        try {
            return ResponseEntity.ok(chatUserService.updateCharacterSettings(characterId, request));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    private boolean isNotAdmin(Principal principal) {
        return principal == null || !chatUserService.isAdmin(principal.getName());
    }
}
