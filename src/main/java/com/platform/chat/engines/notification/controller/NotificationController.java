package com.platform.chat.engines.notification.controller;

import com.platform.chat.engines.notification.dto.NotificationResponse;
import com.platform.chat.engines.notification.entity.Notification;
import com.platform.chat.engines.notification.service.NotificationService;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

/**
 * Нужен модалке уведомлений (колокольчик): история при заходе + отметки
 * прочитанным/подтверждение действий. Живые события приходят по WS
 * (/user/{username}/exchange/amq.direct/notifications) — см. NotificationEventListener.
 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final ChatUserService chatUserService;

    /** Все уведомления текущего персонажа (свежие сверху). */
    @GetMapping
    public ResponseEntity<List<NotificationResponse>> list(
            @RequestParam Long characterId, Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        List<NotificationResponse> result = notificationService.getNotifications(character.getId())
                .stream().map(NotificationResponse::from).toList();
        return ResponseEntity.ok(result);
    }

    /** Число непрочитанных уведомлений (для бейджа на колокольчике). */
    @GetMapping("/unread-count")
    public ResponseEntity<Long> unreadCount(
            @RequestParam Long characterId, Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        return ResponseEntity.ok(notificationService.countUnread(character.getId()));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<NotificationResponse> markRead(
            @PathVariable Long id, @RequestParam Long characterId, Principal principal) {
        requireCharacter(principal, characterId);
        return respond(notificationService.markRead(id, characterId));
    }

    @PostMapping("/{id}/accept")
    public ResponseEntity<NotificationResponse> accept(
            @PathVariable Long id, @RequestParam Long characterId, Principal principal) {
        requireCharacter(principal, characterId);
        return respond(notificationService.acceptAction(id, characterId));
    }

    @PostMapping("/{id}/decline")
    public ResponseEntity<NotificationResponse> decline(
            @PathVariable Long id, @RequestParam Long characterId, Principal principal) {
        requireCharacter(principal, characterId);
        return respond(notificationService.declineAction(id, characterId));
    }

    private ResponseEntity<NotificationResponse> respond(Notification n) {
        if (n == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(NotificationResponse.from(n));
    }

    private ChatUser requireCharacter(Principal principal, Long characterId) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return chatUserService.getChatUserById(characterId);
    }
}
