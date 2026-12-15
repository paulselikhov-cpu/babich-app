package com.platform.chat.features.direct;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.social.SocialService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DirectService {
    private static final int SIZE = 30;
    private static final PageRequest PAGE = PageRequest.of(0, SIZE + 1);

    record Person(long id, String characterName, String avatarUrl) {}
    record Conversation(long id, Person person, boolean canSend, long unread) {}
    public record Opened(long id) {}
    public record Message(long id, long authorId, UUID clientMessageId, String content, Instant createdAt) {}
    record Page<T>(List<T> entries, Long nextCursor) {}
    record Unread(long count) {}

    private final ChatUserService characters;
    private final SocialService social;
    private final DirectConversationRepository conversations;
    private final DirectMessageRepository messages;
    private final ApplicationEventPublisher events;

    @Transactional
    public Opened open(String username, long viewer, long target) {
        own(username, viewer);
        var pair = social.lockAcceptedPair(viewer, target);
        var conversation = conversations.findByFirstIdAndSecondId(pair.first().getId(), pair.second().getId())
                .orElseGet(() -> conversations.save(new DirectConversation(pair.first(), pair.second())));
        return new Opened(conversation.getId());
    }

    @Transactional(readOnly = true)
    Page<Conversation> list(String username, long viewer, Long before, String q) {
        own(username, viewer);
        positiveCursor(before);
        if (q.length() > 128) throw bad("Слишком длинное имя");
        var rows = conversations.list(viewer, before == null ? 0L : before, q.strip(), PAGE);
        var visible = rows.stream().limit(SIZE).toList();
        var accepted = social.acceptedAmong(viewer, visible.stream().map(row -> row.peer(viewer).getId()).toList());
        var unread = unread(viewer, visible.stream().map(DirectConversation::getId).toList());
        return new Page<>(visible.stream().map(row -> summary(row, viewer,
                        accepted.contains(row.peer(viewer).getId()), unread.getOrDefault(row.getId(), 0L))).toList(),
                rows.size() > SIZE ? visible.getLast().getId() : null);
    }

    @Transactional(readOnly = true)
    Conversation detail(String username, long viewer, long id) {
        var row = participant(username, viewer, id);
        boolean accepted = !social.acceptedAmong(viewer, List.of(row.peer(viewer).getId())).isEmpty();
        return summary(row, viewer, accepted, unread(viewer, List.of(id)).getOrDefault(id, 0L));
    }

    @Transactional(readOnly = true)
    Page<Message> history(String username, long viewer, long id, Long before, Long after) {
        participant(username, viewer, id);
        if (before != null && after != null) throw bad("Укажите один курсор истории");
        positiveCursor(before);
        if (after != null && after < 0) throw bad("Некорректный курсор");
        var rows = after != null ? messages.findByConversationIdAndIdGreaterThanOrderByIdAsc(id, after, PAGE)
                : before != null ? messages.findByConversationIdAndIdLessThanOrderByIdDesc(id, before, PAGE)
                : messages.findByConversationIdOrderByIdDesc(id, PAGE);
        var visible = rows.stream().limit(SIZE).toList();
        return new Page<>(visible.stream().map(row -> message(row, viewer)).toList(),
                rows.size() > SIZE ? visible.getLast().getId() : null);
    }

    @Transactional
    public Message send(String username, long viewer, long id, UUID key, String content) {
        var row = participant(username, viewer, id);
        social.lockAcceptedPair(viewer, row.peer(viewer).getId());
        if (key == null || content == null || content.isBlank() || content.indexOf(0) >= 0) {
            throw bad("Укажите идентификатор отправки и непустой текст");
        }
        var existing = messages.findByConversationIdAndAuthorIdAndClientMessageId(id, viewer, key);
        if (existing.isPresent()) {
            var previous = existing.get();
            if (!previous.getContent().equals(content)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Идентификатор отправки уже использован");
            }
            return message(previous, viewer);
        }
        var saved = messages.saveAndFlush(new DirectMessage(row, viewer, key, content));
        publish(DirectSignals.Kind.MESSAGE, id, saved.getId(), recipient(row.getFirst()), recipient(row.getSecond()));
        return message(saved, viewer);
    }

    @Transactional(readOnly = true)
    Unread totalUnread(String username, long viewer) {
        own(username, viewer);
        return new Unread(messages.totalUnread(viewer));
    }

    @Transactional
    void markRead(String username, long viewer, long id, long through) {
        var row = participant(username, viewer, id);
        if (!messages.existsByConversationIdAndId(id, through)) throw bad("Сообщение не найдено в диалоге");
        int updated = row.getFirst().getId() == viewer ? conversations.advanceFirstRead(id, through)
                : conversations.advanceSecondRead(id, through);
        if (updated > 0) publish(DirectSignals.Kind.READ, id, through, new DirectSignals.Recipient(username, viewer));
    }

    private void publish(DirectSignals.Kind kind, long id, long cursor, DirectSignals.Recipient... recipients) {
        events.publishEvent(new DirectSignals.Changed(new DirectSignals.Change(kind, id, cursor), recipients));
    }

    private DirectConversation participant(String username, long viewer, long id) {
        own(username, viewer);
        return conversations.findForParticipant(id, viewer)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Диалог не найден"));
    }

    private void own(String username, long viewer) {
        characters.assertCharacterOwnedBy(username, viewer);
        characters.getChatUserById(viewer);
    }

    private Map<Long, Long> unread(long viewer, List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return messages.unread(viewer, ids).stream()
                .collect(Collectors.toMap(DirectMessageRepository.Unread::getConversationId,
                        DirectMessageRepository.Unread::getTotal));
    }

    private static Conversation summary(DirectConversation row, long viewer, boolean accepted, long unread) {
        ChatUser peer = row.peer(viewer);
        return new Conversation(row.getId(), new Person(peer.getId(), peer.getCharacterName(), peer.getAvatarUrl()), accepted, unread);
    }

    private static Message message(DirectMessage row, long viewer) {
        return new Message(row.getId(), row.getAuthorId(), viewer == row.getAuthorId() ? row.getClientMessageId() : null,
                row.getContent(), row.getCreatedAt());
    }

    private static DirectSignals.Recipient recipient(ChatUser character) {
        return new DirectSignals.Recipient(character.getUsername(), character.getId());
    }

    private static void positiveCursor(Long id) {
        if (id != null && id <= 0) throw bad("Некорректный курсор");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
