package com.platform.chat.engines.chatRoom.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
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
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class ChatWebSocketController {

    private final SimpMessagingTemplate messagingTemplate;
    private final MessageService messageService;
    private final ChatUserService chatUserService;
    private final LocationService locationService;
    private final OnlineSessionService onlineSessionService;
    private final UnreadService unreadService;
    private final LocationVisitPolicy visits;

    // ─── отправить сообщение ──────────────────────────────────────────────
    @MessageMapping("/chat.history.send")
    public void sendMessage(ChatMessageRequest messageParams, Principal principal) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        ChatUser chatUser = districtCharacter(principal, roomId);

        var result = messageService.storeVisitedAttempt(
                chatUser,
                messageParams.getContent(),
                messageParams.getRoomId(),
                messageParams.getReplyToId(),
                messageParams.getClientMessageId(),
                messageParams.getVisitVersion()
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
    @MessageMapping("/chat.join")
    public void joinChat(
            ChatActionMessageRequest messageParams,
            Principal principal
    ) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        Long locationId = Long.parseLong(messageParams.getLocationId());
        ChatUser chatUser = districtCharacter(principal, roomId);
        locationService.assertRoomBelongsToLocation(roomId, locationId, chatUser.getId());
        visits.requireRoom(chatUser.getId(), roomId, messageParams.getVisitVersion());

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
        ChatUser chatUser = requireCharacterInRoom(principal, roomId, message.getVisitVersion());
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
        ChatUser chatUser = districtCharacter(principal, roomId);
        if (messageParams.getVisitVersion() != null) {
            visits.leaveRoom(chatUser.getId(), roomId, messageParams.getVisitVersion());
        }
    }

    // ─── heartbeat для presence ─────────────────────────────────────────────
    @MessageMapping("/presence.heartbeat")
    public void heartbeat(AppHeartbeat heartbeat, Principal principal, SimpMessageHeaderAccessor headers) {
        if (heartbeat.characterId() == null || heartbeat.registrationId() == null) return;
        chatUserService.assertCharacterOwnedBy(principal.getName(), heartbeat.characterId());
        chatUserService.getChatUserById(heartbeat.characterId());
        onlineSessionService.heartbeat(headers.getSessionId(), heartbeat.characterId(), heartbeat.registrationId(),
                heartbeat.sequence(), heartbeat.active());
    }

    record AppHeartbeat(Long characterId, UUID registrationId, long sequence, boolean active) {}

    @MessageMapping("/chat.read")
    @Transactional
    public void markRead(ChatActionMessageRequest messageParams, Principal principal) {
        Long roomId = Long.parseLong(messageParams.getRoomId());
        ChatUser chatUser = requireCharacterInRoom(principal, roomId, messageParams.getVisitVersion());
        unreadService.markRead(chatUser.getId(), roomId);
    }

    private ChatUser requireCharacterInRoom(Principal principal, Long roomId, Long visitVersion) {
        var character = districtCharacter(principal, roomId);
        visits.requireRoom(character.getId(), roomId, visitVersion);
        return character;
    }

    private ChatUser districtCharacter(Principal principal, Long roomId) {
        Long districtId = locationService.getRoomDistrictId(roomId);
        return chatUserService.getChatUserByUserNameAndDistrict(
                principal.getName(), districtId);
    }
}
