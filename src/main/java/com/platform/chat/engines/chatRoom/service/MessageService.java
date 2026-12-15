package com.platform.chat.engines.chatRoom.service;

import com.platform.chat.engines.chatRoom.dto.MessageResponse;
import com.platform.chat.engines.chatRoom.dto.RoomHistoryResponse;
import com.platform.chat.engines.chatRoom.entity.Message;
import com.platform.chat.engines.chatRoom.enums.MessageType;
import com.platform.chat.engines.chatRoom.repository.MessageRepository;

import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.room.repository.RoomReadStatusRepository;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.room.entity.RoomReadStatus;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageRepository messageRepository;
    private final RoomRepository roomRepository;
    private final ChatUserRepository chatUserRepository;
    private final LocationUserRepository locationUserRepository;
    private final LocationService locationService;
    private final SimpMessagingTemplate messagingTemplate;
    private final RoomReadStatusRepository readStatusRepository;
    private final UnreadService unreadService;
    private final LocationVisitPolicy visits;

    private static final LocalDateTime EPOCH = LocalDateTime.of(1970, 1, 1, 0, 0);

    /**
     * Сохраняет сообщение и сразу возвращает готовый DTO (собранный внутри
     * этой же транзакции — иначе лениво подгружаемый replyTo.character
     * упадёт с LazyInitializationException после выхода из метода).
     * replyToId — опционален. Если указан, но сообщение не найдено или
     * принадлежит другой комнате — реплай молча игнорируется (не кидаем
     * ошибку, чтобы не ронять отправку из-за гонки с удалением/подменой).
     */
    @Transactional
    public MessageResponse saveByUser(ChatUser chatUser, String content, String stringRoomId, Long replyToId) {
        var result = storeAttempt(chatUser, content, stringRoomId, replyToId, null);
        return result == null ? null : result.message();
    }

    public record SendResult(MessageResponse message, boolean created) {}

    @Transactional
    public SendResult storeVisitedAttempt(ChatUser chatUser, String content, String roomId,
                                          Long replyToId, java.util.UUID clientMessageId, Long visitVersion) {
        visits.requireRoom(chatUser.getId(), Long.parseLong(roomId), visitVersion);
        return storeAttempt(chatUser, content, roomId, replyToId, clientMessageId);
    }

    @Transactional
    public void deleteVisitedMessages(List<Long> ids, ChatUser actor) {
        messageRepository.findAllById(ids).stream().map(message -> message.getRoom().getId()).distinct()
                .forEach(roomId -> visits.requireRoom(actor.getId(), roomId));
        deleteMessages(ids, actor);
    }

    @Transactional
    public SendResult storeAttempt(ChatUser chatUser, String content, String stringRoomId,
                                   Long replyToId, java.util.UUID clientMessageId) {
        Long roomId = Long.parseLong(stringRoomId);
        Room room = roomRepository.findById(roomId).orElse(null);

        if (room == null) {
            log.debug("Комната с id {} не найдена в системе", roomId);
            return null;
        }

        locationService.assertRoomAccessible(roomId, chatUser.getId());
        if (clientMessageId != null) {
            chatUserRepository.findByIdForUpdate(chatUser.getId()).orElseThrow();
            var existing = messageRepository.findByCharacterIdAndRoomIdAndClientMessageId(
                    chatUser.getId(), roomId, clientMessageId);
            if (existing.isPresent()) return new SendResult(MessageResponse.fromMessage(existing.get()), false);
        }
        Message replyTo = resolveReplyTarget(replyToId, roomId);

        Message saved = saveMessage(room, chatUser, content, replyTo, clientMessageId);
        log.debug("Сообщение {} сохранено в комнате {}", saved.getId(), roomId);

        return new SendResult(MessageResponse.fromMessage(saved), true);
    }

    private Message resolveReplyTarget(Long replyToId, Long roomId) {
        if (replyToId == null) return null;

        Message replyTo = messageRepository.findById(replyToId).orElse(null);
        if (replyTo == null) {
            log.debug("Сообщение-родитель {} для реплая не найдено", replyToId);
            return null;
        }
        // защита от кросс-комнатного реплая (например, id подменили на фронте)
        if (!replyTo.getRoom().getId().equals(roomId)) {
            log.warn("Попытка реплая на сообщение {} из другой комнаты", replyToId);
            return null;
        }
        return replyTo;
    }

    public Message saveMessage(Room room, ChatUser chatUser, String content, Message replyTo) {
        return saveMessage(room, chatUser, content, replyTo, null);
    }

    private Message saveMessage(Room room, ChatUser chatUser, String content, Message replyTo, java.util.UUID clientMessageId) {
        Message message = new Message();
        message.setClientMessageId(clientMessageId);
        message.setRoom(room);
        message.setCharacter(chatUser);
        message.setContent(content);
        message.setType(MessageType.CHAT);
        message.setIsDeleted(false);
        message.setReplyTo(replyTo);
        return messageRepository.save(message);
    }

    @Transactional
    public RoomHistoryResponse getHistoryAndMarkRead(Long roomId, Long characterId, int page, int size) {
        locationService.assertRoomAccessible(roomId, characterId);
        LocalDateTime previousReadAt = readStatusRepository.findByCharacterIdAndRoomId(characterId, roomId)
                .map(RoomReadStatus::getLastReadAt)
                .orElse(EPOCH);

        Page<Message> result = messageRepository.findByRoomIdOrderByCreatedAtDesc(
                roomId, PageRequest.of(page, size)
        );
        List<Message> messages = new ArrayList<>(result.getContent());
        Collections.reverse(messages);

        Long firstUnreadMessageId = messages.stream()
                .filter(m -> m.getCreatedAt().isAfter(previousReadAt))
                .filter(m -> !m.getCharacter().getId().equals(characterId))
                .map(Message::getId)
                .findFirst()
                .orElse(null);

        long unreadCount = messages.stream()
                .filter(m -> m.getCreatedAt().isAfter(previousReadAt))
                .filter(m -> !m.getCharacter().getId().equals(characterId))
                .count();

        unreadService.markRead(characterId, roomId);

        Room room = roomRepository.findById(roomId).orElse(null);
        if (room != null) {
            ChatUser character = chatUserRepository.findById(characterId).orElse(null);
            if (character != null) {
                unreadService.notifySelfRoomRead(room, characterId, character.getUsername());
            }
        }

        List<MessageResponse> dos = messages.stream()
                .map(MessageResponse::fromMessage)
                .collect(Collectors.toList());

        return new RoomHistoryResponse(dos, firstUnreadMessageId, unreadCount);
    }

    @Transactional(readOnly = true)
    public List<MessageResponse> getHistory(Long roomId, Long characterId, int page, int size) {
        locationService.assertRoomAccessible(roomId, characterId);
        Page<Message> result = messageRepository.findByRoomIdOrderByCreatedAtDesc(
                roomId,
                PageRequest.of(page, size)
        );
        List<Message> messages = new ArrayList<>(result.getContent());
        Collections.reverse(messages);

        return messages.stream()
                .map(MessageResponse::fromMessage)
                .collect(Collectors.toList());
    }

    @Transactional
    public List<MessageResponse> getNewerMessages(Long roomId, Long characterId, Long afterId) {
        visits.requireRoom(characterId, roomId);
        return messageRepository.findNewerMessages(roomId, afterId, PageRequest.of(0, 50)).stream()
                .map(MessageResponse::fromMessage).toList();
    }

    @Transactional
    public void deleteMessage(Long messageId, ChatUser character) {
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new RuntimeException("Сообщение не найдено"));
        locationService.assertRoomAccessible(message.getRoom().getId(), character.getId());

        boolean isAuthor = message.getCharacter() != null &&
                message.getCharacter().getId().equals(character.getId());

        if (!isAuthor) {
            var location = message.getRoom().getLocation();
            var member = location != null && location.getType() != LocationType.SYSTEM
                    ? locationUserRepository.findByLocationIdAndCharacterId(
                    location.getId(),
                    character.getId()
            ).orElse(null)
                    : null;

            boolean isModerator = location != null && location.getType() == LocationType.SYSTEM
                    ? character.getRole() == ChatRole.ADMIN || character.getCivicRole() == CivicRole.MAYOR
                    : member != null && (member.getRole() == LocationUserRole.OWNER
                            || member.getRole() == LocationUserRole.MODERATOR);

            if (!isModerator) {
                throw new RuntimeException("Нет прав для удаления сообщения");
            }
        }

        message.setIsDeleted(true);
        messageRepository.save(message);

        Long roomId = message.getRoom().getId();
        MessageResponse deleted = MessageResponse.deleted(messageId, roomId, message.getCharacter());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                messagingTemplate.convertAndSend("/topic/room." + roomId, deleted);
            }
        });
    }

    @Transactional
    public void deleteMessages(List<Long> messageIds, ChatUser character) {
        messageIds.forEach(id -> deleteMessage(id, character));
    }
}
