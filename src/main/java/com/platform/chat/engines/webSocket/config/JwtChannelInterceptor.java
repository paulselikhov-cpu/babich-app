package com.platform.chat.engines.webSocket.config;

import com.platform.auth.service.JwtService;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtChannelInterceptor implements ChannelInterceptor {

    /**
     * Текст, который уезжает клиенту в заголовке {@code message} STOMP-ERROR-фрейма.
     * Фронт (StompConnectionService.onStompError) ищет в нём '401'/'Unauthorized' —
     * иначе пользователь не разлогинится, а уйдёт в бесконечный реконнект со старым токеном.
     */
    private static final String UNAUTHORIZED = "401 Unauthorized";
    private static final Pattern DISTRICT_MAP_TOPIC =
            Pattern.compile("^/topic/district\\.(\\d+)\\.map-updated$");
    private static final Pattern LOCATION_COUNT_TOPIC =
            Pattern.compile("^/topic/location\\.(\\d+)\\.presence-counts$");
    private static final Pattern NOTIFICATION_TOPIC =
            Pattern.compile("^/user/queue/notifications\\.(\\d+)$");
    private static final Pattern UNREAD_TOPIC =
            Pattern.compile("^/user/queue/(?:unread-updates|chat-acks|social|direct)\\.(\\d+)$");
    private static final Pattern DESTINATION_PATTERN_SYNTAX =
            Pattern.compile("[*?{}]");

    private final JwtService jwtService;
    private final LocationVisitPolicy visits;
    private final RoomDeliveryInterceptor roomDelivery;
    private final UserDetailsService userDetailsService;
    private final LocationService locationService;
    private final ChatUserService chatUserService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

        if (accessor == null) {
            return message;
        }

        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            rejectUnauthorizedDistrictSubscription(accessor.getDestination(), accessor);
            return message;
        }
        if (StompCommand.UNSUBSCRIBE.equals(accessor.getCommand())) {
            roomDelivery.unsubscribe(accessor.getSessionId(), accessor.getSubscriptionId());
            return message;
        }
        if (StompCommand.SEND.equals(accessor.getCommand())
                && (accessor.getDestination() == null || !accessor.getDestination().startsWith("/app/"))) {
            throw new MessagingException("Публикация доступна только через команды приложения");
        }

        // CONNECT устанавливает Principal на всю сессию.
        if (!StompCommand.CONNECT.equals(accessor.getCommand())) {
            return message;
        }

        String token = extractToken(accessor);
        if (token == null) {
            throw reject("отсутствует заголовок Authorization в CONNECT-фрейме");
        }

        // extractUsername сам парсит токен, поэтому он и есть проверка валидности:
        // на истёкшем/битом токене бросает JwtException. Ловить его здесь обязательно —
        // иначе исключение улетает из clientInboundChannel, Spring закрывает сессию
        // кодом 1002 и шлёт клиенту ERROR с generic-текстом, по которому тот не понимает,
        // что дело в авторизации, и уходит в бесконечный реконнект.
        String username;
        try {
            username = jwtService.extractUsername(token);
        }
        catch (ExpiredJwtException e) {
            throw reject("JWT истёк " + e.getClaims().getExpiration().toInstant());
        }
        catch (JwtException | IllegalArgumentException e) {
            throw reject("невалидный JWT: " + e.getMessage());
        }

        try {
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);
            UsernamePasswordAuthenticationToken auth =
                    new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());
            accessor.setUser(auth); // ← вот откуда берётся Principal
        }
        catch (UsernameNotFoundException e) {
            throw reject("пользователь '" + username + "' не найден");
        }

        return message;
    }

    private void rejectUnauthorizedDistrictSubscription(
            String destination, StompHeaderAccessor accessor) {
        if (destination == null) {
            return;
        }

        String username = accessor.getUser() == null ? null : accessor.getUser().getName();
        if (username == null) {
            throw new MessagingException("Подписка требует аутентифицированного пользователя");
        }
        if (DESTINATION_PATTERN_SYNTAX.matcher(destination).find()) {
            throw new MessagingException("Подписка на шаблонные destination запрещена");
        }
        if (destination.startsWith("/queue/")) {
            throw new MessagingException("Личная очередь доступна через адрес пользователя");
        }
        Matcher mapTopic = DISTRICT_MAP_TOPIC.matcher(destination);
        if (mapTopic.matches()) {
            chatUserService.getChatUserByUserNameAndDistrict(username, Long.parseLong(mapTopic.group(1)));
            return;
        }

        Matcher roomTopic = RoomDeliveryInterceptor.ROOM_TOPIC.matcher(destination);
        if (roomTopic.matches()) {
            Long roomId = Long.parseLong(roomTopic.group(1));
            Long districtId = locationService.getRoomDistrictId(roomId);
            var character = chatUserService.getChatUserByUserNameAndDistrict(username, districtId);
            locationService.assertRoomAccessible(roomId, character.getId());
            long version = visits.requireRoom(character.getId(), roomId);
            roomDelivery.allow(accessor.getSessionId(), accessor.getSubscriptionId(), destination,
                    roomId, character.getId(), version);
            return;
        }

        Matcher presenceTopic = RoomDeliveryInterceptor.LOCATION_TOPIC.matcher(destination);
        if (presenceTopic.matches()) {
            Long locationId = Long.parseLong(presenceTopic.group(1));
            Long districtId = locationService.getLocationDistrictId(locationId);
            var character = chatUserService.getChatUserByUserNameAndDistrict(username, districtId);
            locationService.assertLocationAccessible(locationId, character.getId());
            visits.requireLocation(character.getId(), locationId);
            roomDelivery.allow(accessor.getSessionId(), accessor.getSubscriptionId(), destination,
                    locationId, character.getId(), null);
            return;
        }

        Matcher countTopic = LOCATION_COUNT_TOPIC.matcher(destination);
        if (countTopic.matches()) {
            Long locationId = Long.parseLong(countTopic.group(1));
            Long districtId = locationService.getLocationDistrictId(locationId);
            var character = chatUserService.getChatUserByUserNameAndDistrict(username, districtId);
            locationService.assertLocationAccessible(locationId, character.getId());
            return;
        }

        Matcher notificationTopic = NOTIFICATION_TOPIC.matcher(destination);
        if (notificationTopic.matches()) {
            Long characterId = Long.parseLong(notificationTopic.group(1));
            chatUserService.assertCharacterOwnedBy(username, characterId);
            chatUserService.getChatUserById(characterId);
            return;
        }

        Matcher unreadTopic = UNREAD_TOPIC.matcher(destination);
        if (unreadTopic.matches()) {
            Long characterId = Long.parseLong(unreadTopic.group(1));
            chatUserService.assertCharacterOwnedBy(username, characterId);
            chatUserService.getChatUserById(characterId);
        }
    }

    private String extractToken(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return null;
        }
        return authHeader.substring(7);
    }

    /**
     * Отказ в CONNECT. Кидаем именно {@link MessagingException} (а не произвольное
     * исключение): {@code AbstractMessageChannel.send} перебрасывает MessagingException
     * как есть, а {@code StompSubProtocolHandler.sendErrorMessage} кладёт его
     * getMessage() в заголовок {@code message} STOMP-ERROR-фрейма. Так клиент вместо
     * generic-текста получает осмысленный "401 Unauthorized" и корректно разлогинивается.
     */
    private MessagingException reject(String reason) {
        log.warn("WS CONNECT отклонён: {}", reason);
        return new MessagingException(UNAUTHORIZED + ": " + reason);
    }
}
