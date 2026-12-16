package com.platform.chat.features.direct;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.features.social.SocialService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DirectServiceTest {
    private final ChatUserService characters = mock(ChatUserService.class);
    private final SocialService social = mock(SocialService.class);
    private final DirectConversationRepository conversations = mock(DirectConversationRepository.class);
    private final DirectMessageRepository messages = mock(DirectMessageRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final DirectService direct = new DirectService(characters, social, conversations, messages, events);
    private final ChatUser first = character(1, "first");
    private final ChatUser second = character(2, "second");
    private final DirectConversation conversation = new DirectConversation(first, second);
    private final UUID key = UUID.randomUUID();

    @Test
    void deniesNonParticipantAndChecksOwnershipBeforeLookingUpConversation() {
        doThrow(new AccessDeniedException("Чужой персонаж")).when(characters).assertCharacterOwnedBy("third", 1L);
        assertThrows(AccessDeniedException.class, () -> direct.history("third", 1, 7, null, null));
        verifyNoInteractions(conversations);

        var failure = assertThrows(ResponseStatusException.class, () -> direct.history("third", 3, 7, null, null));
        assertEquals(HttpStatus.NOT_FOUND, failure.getStatusCode());
        assertThrows(ResponseStatusException.class, () -> direct.send("third", 3, 7, key, "Привет"));
        verifyNoInteractions(messages, events);
    }

    @Test
    void sendsOnceAndReturnsTheStoredConfirmation() {
        when(conversations.findForParticipant(7, 1)).thenReturn(Optional.of(conversation));
        var stored = new DirectMessage(conversation, 1, key, "Привет");
        ReflectionTestUtils.setField(stored, "id", 17L);
        when(messages.findByConversationIdAndAuthorIdAndClientMessageId(7, 1, key))
                .thenReturn(Optional.empty()).thenReturn(Optional.of(stored));
        when(messages.saveAndFlush(any(DirectMessage.class))).thenReturn(stored);

        var confirmation = direct.send("first", 1, 7, key, "Привет");
        assertEquals(17, confirmation.id());
        assertEquals(confirmation, direct.send("first", 1, 7, key, "Привет"));
        var conflict = assertThrows(ResponseStatusException.class, () -> direct.send("first", 1, 7, key, "Другой текст"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
        verify(messages).saveAndFlush(any(DirectMessage.class));
        verify(events).publishEvent(argThat((Object event) ->
                event instanceof DirectSignals.Changed changed
                && changed.change().equals(new DirectSignals.Change(DirectSignals.Kind.MESSAGE, 7, 17))
                && List.of(changed.recipients()).equals(List.of(
                        new DirectSignals.Recipient("first", 1), new DirectSignals.Recipient("second", 2)))));
    }

    @Test
    void publishesThroughThePrivateExchangeForEachRecipient() {
        var messaging = mock(SimpMessagingTemplate.class);
        var signals = new DirectSignals(messaging);
        var change = new DirectSignals.Change(DirectSignals.Kind.MESSAGE, 7, 17);

        signals.publish(new DirectSignals.Changed(change,
                new DirectSignals.Recipient("first", 1), new DirectSignals.Recipient("second", 2)));

        verify(messaging).convertAndSendToUser("first", "/exchange/amq.direct/direct.1", change);
        verify(messaging).convertAndSendToUser("second", "/exchange/amq.direct/direct.2", change);
        verifyNoMoreInteractions(messaging);
    }

    @Test
    void stillReadsAfterFriendshipEndsAndRejectsNewSends() {
        when(conversations.findForParticipant(7, 2)).thenReturn(Optional.of(conversation));
        doThrow(new AccessDeniedException("Дружба завершена")).when(social).lockAcceptedPair(2, 1);
        var stored = new DirectMessage(conversation, 1, key, "Привет");
        ReflectionTestUtils.setField(stored, "id", 17L);
        when(messages.findByConversationIdAndIdGreaterThanOrderByIdAsc(eq(7L), eq(0L), any())).thenReturn(List.of(stored));
        when(messages.existsByConversationIdAndId(7, 17)).thenReturn(true);
        when(conversations.advanceSecondRead(7, 17)).thenReturn(1, 0);

        var entry = direct.history("second", 2, 7, null, 0L).entries().getFirst();
        assertEquals("Привет", entry.content());
        assertNull(entry.clientMessageId());
        assertThrows(AccessDeniedException.class, () -> direct.send("second", 2, 7, key, "Ответ"));
        direct.markRead("second", 2, 7, 17);
        direct.markRead("second", 2, 7, 17);
        assertThrows(ResponseStatusException.class, () -> direct.markRead("second", 2, 7, 19));
        verify(conversations, never()).advanceFirstRead(anyLong(), anyLong());
        verify(events).publishEvent(argThat((Object event) ->
                event instanceof DirectSignals.Changed changed
                && changed.change().kind() == DirectSignals.Kind.READ
                && List.of(changed.recipients()).equals(List.of(new DirectSignals.Recipient("second", 2)))));
        verify(messages, never()).saveAndFlush(any(DirectMessage.class));
    }

    private static ChatUser character(long id, String username) {
        var character = new ChatUser();
        character.setId(id);
        character.setUsername(username);
        return character;
    }
}
