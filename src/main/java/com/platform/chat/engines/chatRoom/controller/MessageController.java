package com.platform.chat.engines.chatRoom.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.engines.chatRoom.dto.RoomHistoryResponse;
import com.platform.chat.engines.chatRoom.dto.MessageResponse;
import com.platform.chat.engines.chatRoom.service.MessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

/**
 * REST контроллер для истории сообщений.
 * Загружается при открытии комнаты — один раз через HTTP.
 * Новые сообщения приходят через WebSocket.
 */
@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;
    private final ChatUserService chatUserService;
    private final LocationVisitPolicy visits;

    /**
     * GET /api/messages/room/{roomId}?page=0&size=50
     * История сообщений комнаты с пагинацией.
     * page=0 = последние 50 сообщений.
     *
     * <p>{@code characterId} остаётся параметром запроса (контракт с фронтом),
     * но обязан принадлежать авторизованному пользователю: ручка ещё и помечает
     * комнату прочитанной, поэтому без проверки владельца это был IDOR —
     * можно было «прочитать» чужой персонаж.</p>
     */
    @GetMapping("/room/{roomId}")
    @Transactional
    public RoomHistoryResponse getHistory(
            @PathVariable Long roomId,
            @RequestParam Long characterId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireRoom(characterId, roomId);
        return messageService.getHistoryAndMarkRead(roomId, characterId, page, size);
    }

    @GetMapping("/room/{roomId}/after")
    public List<MessageResponse> getNewerMessages(@PathVariable Long roomId, @RequestParam Long characterId,
                                                  @RequestParam Long afterId, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return messageService.getNewerMessages(roomId, characterId, afterId);
    }

    /**
     * DELETE /api/messages/{id}
     * Удалить одно сообщение (soft delete).
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteMessage(
            @PathVariable Long id,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        messageService.deleteVisitedMessages(List.of(id), chatUserService.getChatUserById(characterId));
        return ResponseEntity.ok().build();
    }

    /**
     * DELETE /api/messages/batch
     * Удалить несколько сообщений сразу.
     */
    @DeleteMapping("/batch")
    public ResponseEntity<Void> deleteMessages(
            @RequestBody List<Long> messageIds,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        messageService.deleteVisitedMessages(messageIds, chatUserService.getChatUserById(characterId));
        return ResponseEntity.ok().build();
    }
}
