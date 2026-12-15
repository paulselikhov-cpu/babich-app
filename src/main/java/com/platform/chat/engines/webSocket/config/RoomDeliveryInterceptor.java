package com.platform.chat.engines.webSocket.config;

import com.platform.chat.domain.location.port.LocationVisitPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
class RoomDeliveryInterceptor implements ChannelInterceptor {
    static final Pattern ROOM_TOPIC = Pattern.compile("^/topic/(?:room|typing)\\.(\\d+)$");
    private record RoomSubscription(String destination, Long roomId, Long characterId, long version) {}

    private final ObjectProvider<LocationVisitPolicy> visits;
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, RoomSubscription>> sessions = new ConcurrentHashMap<>();

    void allow(String sessionId, String subscriptionId, String destination, Long roomId, Long characterId, long version) {
        if (sessionId != null && subscriptionId != null) {
            sessions.computeIfAbsent(sessionId, key -> new ConcurrentHashMap<>())
                    .put(subscriptionId, new RoomSubscription(destination, roomId, characterId, version));
        }
    }

    void unsubscribe(String sessionId, String subscriptionId) {
        var bindings = sessionId == null ? null : sessions.get(sessionId);
        if (bindings != null && subscriptionId != null) bindings.remove(subscriptionId);
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var headers = message.getHeaders();
        String destination = SimpMessageHeaderAccessor.getDestination(headers);
        if (destination == null) return message;
        if (!ROOM_TOPIC.matcher(destination).matches()) return message;
        String sessionId = SimpMessageHeaderAccessor.getSessionId(headers);
        String subscriptionId = SimpMessageHeaderAccessor.getSubscriptionId(headers);
        var bindings = sessionId == null ? null : sessions.get(sessionId);
        var subscription = bindings == null || subscriptionId == null ? null : bindings.get(subscriptionId);
        return subscription != null && destination.equals(subscription.destination())
                && visits.getObject().canDeliverRoom(subscription.characterId(), subscription.roomId(), subscription.version())
                ? message : null;
    }

    @EventListener
    void disconnect(SessionDisconnectEvent event) {
        sessions.remove(event.getSessionId());
    }
}
