package com.platform.chat.engines.chatRoom.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.engines.chatRoom.dto.ChatActionMessageRequest;
import com.platform.chat.engines.chatRoom.dto.ChatMessageRequest;
import com.platform.chat.engines.chatRoom.dto.MessageResponse;
import com.platform.chat.engines.chatRoom.enums.MessageActionType;
import com.platform.chat.engines.chatRoom.service.MessageService;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService;
import com.platform.chat.engines.chatRoom.service.UnreadService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class ChatWebSocketController {

    private final SimpMessagingTemplate messagingTemplate;
    private final MessageService messageService;
    private final ChatUserService chatUserService;
    private final LocationService locationService;
    private final OnlineSessionService onlineSessionService;
    private final UnreadService unreadService;

    // ─── отправить сообщение ──────────────────────────────────────────────
    @MessageMapping("/chat.history.send")
    public void sendMessage(ChatMessageRequest messageParams, Principal principal) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        ChatUser chatUser = requireCharacterInRoom(principal, roomId);

        var result = messageService.storeAttempt(
                chatUser,
                messageParams.getContent(),
                messageParams.getRoomId(),
                messageParams.getReplyToId(),
                messageParams.getClientMessageId()
        );

        if (result == null) return;
        MessageResponse messageResponse = result.message();
        if (!result.created()) {
            messagingTemplate.convertAndSendToUser(principal.getName(), "/queue/chat-acks." + chatUser.getId(), messageResponse);
            return;
        }

        messagingTemplate.convertAndSend(
                "/topic/room." + messageParams.getRoomId(),
                messageResponse
        );

        unreadService.notifyRoomUnreadChanged(roomId, chatUser.getId());
    }

    // ─── вошёл в комнату ─────────────────────────────────────────────────
    // одно STOMP-сообщение и шлёт системное сообщение "X вошёл в комнату",
    // и обновляет OnlineSession (presence: где юзер сейчас online)
    @MessageMapping("/chat.join")
    public void joinChat(
            ChatActionMessageRequest messageParams,
            Principal principal,
            SimpMessageHeaderAccessor headerAccessor
    ) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        Long locationId = Long.parseLong(messageParams.getLocationId());
        ChatUser chatUser = requireCharacterInRoom(principal, roomId);
        locationService.assertRoomBelongsToLocation(roomId, locationId, chatUser.getId());

        onlineSessionService.enterRoom(
                headerAccessor.getSessionId(),
                chatUser.getId(),
                locationId,
                roomId
        );

        MessageResponse messageResponse = MessageResponse.getResponseByActionType(
                MessageActionType.JOIN, chatUser, roomId);
        messagingTemplate.convertAndSend(
                "/topic/room." + messageParams.getRoomId(),
                messageResponse
        );
    }

    // ─── индикатор печати ────────────────────────────────────────────────
    @MessageMapping("/chat.typing")
    public void typing(ChatActionMessageRequest message, Principal principal) {
        Long roomId = Long.parseLong(message.getRoomId());
        ChatUser chatUser = requireCharacterInRoom(principal, roomId);
        MessageResponse messageResponse = MessageResponse.getResponseByActionType(
                MessageActionType.TYPING, chatUser, roomId);

        messagingTemplate.convertAndSend(
                "/topic/typing." + message.getRoomId(),
                messageResponse
        );
    }

    @MessageMapping("/chat.leave")
    public void leaveChat(ChatActionMessageRequest messageParams, Principal principal) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        Long locationId = Long.parseLong(messageParams.getLocationId());
        ChatUser chatUser = requireCharacterInRoom(principal, roomId);
        locationService.assertRoomBelongsToLocation(roomId, locationId, chatUser.getId());
        onlineSessionService.leaveRoom(
                chatUser.getId(),
                locationId,
                roomId
        );
    }

    // ─── heartbeat для presence ─────────────────────────────────────────────
    @MessageMapping("/presence.heartbeat")
    public void heartbeat(SimpMessageHeaderAccessor headerAccessor) {
        onlineSessionService.heartbeat(headerAccessor.getSessionId());
    }

    @MessageMapping("/chat.read")
    public void markRead(ChatActionMessageRequest messageParams, Principal principal) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        ChatUser chatUser = requireCharacterInRoom(principal, roomId);
        unreadService.markRead(chatUser.getId(), roomId);
    }

    private ChatUser requireCharacterInRoom(Principal principal, Long roomId) {
        Long districtId = locationService.getRoomDistrictId(roomId);
        ChatUser character = chatUserService.getChatUserByUserNameAndDistrict(
                principal.getName(), districtId);
        locationService.assertRoomAccessible(roomId, character.getId());
        return character;
    }
}
