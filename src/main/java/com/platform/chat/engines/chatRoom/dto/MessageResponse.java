package com.platform.chat.engines.chatRoom.dto;

import com.platform.chat.domain.chatUser.entity.ChatUser;

import com.platform.chat.engines.chatRoom.entity.Message;
import com.platform.chat.engines.chatRoom.enums.MessageActionType;
import com.platform.chat.engines.chatRoom.enums.MessageType;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * Единый DTO для всех типов сообщений в чате.
 * Используется и для WebSocket и как основа для сохранения.
 *
 * Все события содержат roomId и timestamp.
 * CHAT    → id, content, character и replyTo заполняются после сохранения в БД
 * JOIN    → character
 * DELETE  → id и данные автора с userId = null
 * TYPING  → character (отправляется в отдельный typing topic)
 */
@Data
public class MessageResponse {

    private Long id;
    private String roomId;
    private MessageActionType actionType = MessageActionType.CHAT;
    private MessageType messageType;
    private java.util.UUID clientMessageId;
    private String content;
    private LocalDateTime timestamp;
    private Boolean isDeleted = false;
    private CharacterInfo character;
    private ReplyInfo replyTo; // ← добавлено, null если не реплай

    @Data
    public static class CharacterInfo {
        private Long userId;
        private String characterName;
        private String avatarUrl;
    }

    /**
     * Компактное превью сообщения-родителя для отображения цитаты
     * внутри бабла (как в Telegram). Если родитель удалён — content
     * не отдаём, фронт покажет "Сообщение удалено".
     */
    @Data
    public static class ReplyInfo {
        private Long id;
        private String content;
        private String senderName;
        private Boolean isDeleted;
    }

    /**
     * Единая точка сборки DTO из entity — используется и для истории,
     * и для realtime-рассылки через WS. ВАЖНО: вызывать только внутри
     * активной Hibernate-сессии (т.е. из @Transactional-метода сервиса),
     * иначе обращение к message.getReplyTo().getCharacter() упадёт
     * с LazyInitializationException.
     */
    public static MessageResponse fromMessage(Message message) {
        MessageResponse dto = new MessageResponse();
        dto.setId(message.getId());
        dto.setRoomId(message.getRoom().getId().toString());
        dto.setActionType(MessageActionType.CHAT);
        dto.setMessageType(message.getType());
        dto.setClientMessageId(message.getClientMessageId());
        dto.setContent(Boolean.TRUE.equals(message.getIsDeleted()) ? null : message.getContent());
        dto.setTimestamp(message.getCreatedAt());
        dto.setIsDeleted(message.getIsDeleted());

        if (message.getCharacter() != null) {
            CharacterInfo info = new CharacterInfo();
            info.setUserId(message.getCharacter().getId());
            info.setCharacterName(message.getCharacter().getCharacterName());
            info.setAvatarUrl(message.getCharacter().getAvatarUrl());
            dto.setCharacter(info);
        }

        if (message.getReplyTo() != null) {
            Message rt = message.getReplyTo();
            ReplyInfo replyInfo = new ReplyInfo();
            replyInfo.setId(rt.getId());
            replyInfo.setIsDeleted(rt.getIsDeleted());
            replyInfo.setContent(Boolean.TRUE.equals(rt.getIsDeleted()) ? null : rt.getContent());
            if (rt.getCharacter() != null) {
                replyInfo.setSenderName(rt.getCharacter().getCharacterName());
            }
            dto.setReplyTo(replyInfo);
        }

        return dto;
    }

    public static MessageResponse getResponseByActionType(
            MessageActionType actionType, ChatUser user, Long roomId) {
        MessageResponse messageResponse = new MessageResponse();
        CharacterInfo info = new CharacterInfo();
        info.setUserId(user.getId());
        info.setCharacterName(user.getCharacterName());
        info.setAvatarUrl(user.getAvatarUrl());
        messageResponse.setCharacter(info);
        messageResponse.setRoomId(roomId.toString());
        messageResponse.setActionType(actionType);
        messageResponse.setTimestamp(LocalDateTime.now());
        return messageResponse;
    }

    public static MessageResponse deleted(Long messageId, Long roomId, ChatUser author) {
        MessageResponse response = new MessageResponse();
        response.setId(messageId);
        response.setRoomId(roomId.toString());
        response.setActionType(MessageActionType.DELETE);
        response.setIsDeleted(true);
        response.setTimestamp(LocalDateTime.now());
        CharacterInfo info = new CharacterInfo();
        info.setUserId(null);
        info.setCharacterName(author == null ? "Система" : author.getCharacterName());
        info.setAvatarUrl(author == null ? null : author.getAvatarUrl());
        response.setCharacter(info);
        return response;
    }
}
