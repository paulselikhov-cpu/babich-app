package com.platform.chat.engines.webSocket.config;

import com.platform.auth.service.JwtService;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.service.LocationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.security.Principal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
    @Mock
    private LocationVisitPolicy visits;
    @Mock
    private RoomDeliveryInterceptor roomDelivery;
    @Mock
    private ObjectProvider<LocationVisitPolicy> visitProvider;

    @InjectMocks
    private JwtChannelInterceptor interceptor;

    @Test
    void rejectsWildcardRoomSubscription() {
        assertPatternSubscriptionRejected("/topic/room.*");
    }

    @Test
    void rejectsTemplateSubscriptionToCharacterNotifications() {
        assertPatternSubscriptionRejected("/user/exchange/amq.direct/notifications.{characterId}");
    }

    @Test
    void rejectsSocialQueueOfAnotherCharacter() {
        doThrow(new AccessDeniedException("Чужой персонаж"))
                .when(chatUserService).assertCharacterOwnedBy("player", 42L);
        assertThatThrownBy(() -> interceptor.preSend(subscribe("/user/exchange/amq.direct/social.42"), mock(MessageChannel.class)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsDirectQueueOfAnotherCharacter() {
        doThrow(new AccessDeniedException("Чужой персонаж"))
                .when(chatUserService).assertCharacterOwnedBy("player", 42L);
        assertThatThrownBy(() -> interceptor.preSend(subscribe("/user/exchange/amq.direct/direct.42"), mock(MessageChannel.class)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsDirectBrokerSubscriptionsAndInternalRelayTopics() {
        for (String destination : new String[]{
                "/exchange/amq.direct/direct.42-user-session", "/topic/_internal.user-registry", "/topic/#"
        }) {
            assertThatThrownBy(() -> interceptor.preSend(subscribe(destination), mock(MessageChannel.class)))
                    .isInstanceOf(MessagingException.class);
        }
        verifyNoInteractions(locationService, chatUserService);
    }

    @Test
    void presenceDeliveryStopsWhenTheViewerLeavesTheLocation() {
        var delivery = new RoomDeliveryInterceptor(visitProvider);
        when(visitProvider.getObject()).thenReturn(visits);
        when(visits.canDeliverLocation(7L, 9L)).thenReturn(true, false);
        var destination = "/topic/location.9.presence";
        delivery.allow("phone", "people", destination, 9L, 7L, null);
        assertThat(delivery.preSend(outbound("people", destination), null)).isNotNull();
        assertThat(delivery.preSend(outbound("people", destination), null)).isNull();
    }

    @Test
    void deniesRoomSubscriptionWithoutActiveVisit() {
        ChatUser character = new ChatUser();
        character.setId(7L);
        when(locationService.getRoomCityId(9L)).thenReturn(2L);
        when(chatUserService.getChatUserByUserNameAndCity("player", 2L)).thenReturn(character);
        when(visits.requireRoom(7L, 9L)).thenThrow(new AccessDeniedException("Нужно войти в комнату"));

        assertThatThrownBy(() -> interceptor.preSend(subscribe("/topic/room.9"), mock(MessageChannel.class)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(roomDelivery);
    }

    @Test
    void renewingTypingSubscriptionDoesNotRenewOldRoomSubscription() {
        var delivery = new RoomDeliveryInterceptor(visitProvider);
        when(visitProvider.getObject()).thenReturn(visits);
        when(visits.canDeliverRoom(7L, 9L, 3L)).thenReturn(false);
        when(visits.canDeliverRoom(7L, 9L, 5L)).thenReturn(true);
        delivery.allow("phone", "old", "/topic/room.9", 9L, 7L, 3L);
        delivery.allow("phone", "new", "/topic/typing.9", 9L, 7L, 5L);

        assertThat(delivery.preSend(outbound("old", "/topic/room.9"), null)).isNull();
        assertThat(delivery.preSend(outbound("new", "/topic/typing.9"), null)).isNotNull();
        delivery.unsubscribe("phone", "new");
        assertThat(delivery.preSend(outbound("new", "/topic/typing.9"), null)).isNull();
    }

    private void assertPatternSubscriptionRejected(String destination) {
        assertThatThrownBy(() -> interceptor.preSend(subscribe(destination), mock(MessageChannel.class)))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("шаблонные destination");
        verifyNoInteractions(locationService, chatUserService);
    }

    private Message<byte[]> subscribe(String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setUser((Principal) () -> "player");
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private Message<byte[]> outbound(String subscriptionId, String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.MESSAGE);
        accessor.setDestination(destination);
        accessor.setSessionId("phone");
        accessor.setSubscriptionId(subscriptionId);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
