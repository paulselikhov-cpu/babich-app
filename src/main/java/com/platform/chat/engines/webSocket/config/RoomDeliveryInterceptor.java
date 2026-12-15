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
    static final Pattern LOCATION_TOPIC = Pattern.compile("^/topic/location\\.(\\d+)\\.presence$");
    private record VisitSubscription(String destination, Long scopeId, Long characterId, Long roomVersion) {}

    private final ObjectProvider<LocationVisitPolicy> visits;
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, VisitSubscription>> sessions = new ConcurrentHashMap<>();

    void allow(String sessionId, String subscriptionId, String destination, Long scopeId, Long characterId, Long roomVersion) {
        if (sessionId != null && subscriptionId != null) {
            sessions.computeIfAbsent(sessionId, key -> new ConcurrentHashMap<>())
                    .put(subscriptionId, new VisitSubscription(destination, scopeId, characterId, roomVersion));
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
        if (!ROOM_TOPIC.matcher(destination).matches() && !LOCATION_TOPIC.matcher(destination).matches()) return message;
        String sessionId = SimpMessageHeaderAccessor.getSessionId(headers);
        String subscriptionId = SimpMessageHeaderAccessor.getSubscriptionId(headers);
        var bindings = sessionId == null ? null : sessions.get(sessionId);
        var subscription = bindings == null || subscriptionId == null ? null : bindings.get(subscriptionId);
        if (subscription == null || !destination.equals(subscription.destination())) return null;
        boolean allowed = subscription.roomVersion() == null
                ? visits.getObject().canDeliverLocation(subscription.characterId(), subscription.scopeId())
                : visits.getObject().canDeliverRoom(subscription.characterId(), subscription.scopeId(), subscription.roomVersion());
        return allowed ? message : null;
    }

    @EventListener
    void disconnect(SessionDisconnectEvent event) {
        sessions.remove(event.getSessionId());
    }
}
