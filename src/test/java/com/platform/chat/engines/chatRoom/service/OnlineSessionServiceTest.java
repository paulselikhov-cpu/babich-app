package com.platform.chat.engines.chatRoom.service;

import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.engines.chatRoom.entity.AppPresence;
import com.platform.chat.engines.chatRoom.repository.AppPresenceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OnlineSessionServiceTest {
    @Mock
    private AppPresenceRepository connections;
    @Mock
    private ChatUserRepository characters;
    @Mock
    private AppPresence session;
    @InjectMocks
    private OnlineSessionService service;

    @Test
    void disconnectBeforeFirstHeartbeatPreventsLateActivation() {
        when(connections.lockSession("phone")).thenReturn(Optional.empty()).thenReturn(Optional.of(session));
        when(session.isClosed()).thenReturn(false, true);
        when(session.getCharacterId()).thenReturn(null);

        service.handleDisconnect("phone");
        service.heartbeat("phone", 7L, UUID.randomUUID(), 1, true);

        verify(connections).initializeSession(eq("phone"), any(Instant.class));
        verify(session).close(any(Instant.class));
        verify(session, never()).renew(any(), any(), eq(1L), any());
        verifyNoInteractions(characters);
    }

    @Test
    void aDelayedHeartbeatCannotOverrideNewerActivityOnTheSameSocket() {
        when(connections.lockSession("phone")).thenReturn(Optional.of(session));
        when(session.getSequence()).thenReturn(4L);

        service.heartbeat("phone", 7L, UUID.randomUUID(), 3, false);

        verify(session, never()).renew(any(), any(), eq(3L), any());
        verifyNoInteractions(characters);
    }
}
