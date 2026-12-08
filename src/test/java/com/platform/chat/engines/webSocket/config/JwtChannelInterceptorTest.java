package com.platform.chat.engines.webSocket.config;

import com.platform.auth.service.JwtService;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.service.LocationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.security.Principal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class JwtChannelInterceptorTest {

    @Mock
    private JwtService jwtService;
    @Mock
    private UserDetailsService userDetailsService;
    @Mock
    private LocationService locationService;
    @Mock
    private ChatUserService chatUserService;

    @InjectMocks
    private JwtChannelInterceptor interceptor;

    @Test
    void rejectsWildcardRoomSubscription() {
        assertPatternSubscriptionRejected("/topic/room.*");
    }

    @Test
    void rejectsTemplateSubscriptionToCharacterNotifications() {
        assertPatternSubscriptionRejected("/user/queue/notifications.{characterId}");
    }

    private void assertPatternSubscriptionRejected(String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setUser((Principal) () -> "player");
        Message<byte[]> message = MessageBuilder.createMessage(
                new byte[0], accessor.getMessageHeaders());

        assertThatThrownBy(() -> interceptor.preSend(message, mock(MessageChannel.class)))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("шаблонным destination");
        verifyNoInteractions(locationService, chatUserService);
    }
}
