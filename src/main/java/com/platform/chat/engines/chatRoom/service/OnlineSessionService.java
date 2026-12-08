package com.platform.chat.engines.chatRoom.service;

import com.platform.chat.engines.chatRoom.repository.OnlineSessionRepository;
import com.platform.chat.engines.chatRoom.dto.OnlineSessionsCountResponse;
import com.platform.chat.engines.chatRoom.dto.OnlineSessionsResponse;
import com.platform.chat.engines.chatRoom.entity.OnlineSession;
import com.platform.chat.engines.scheduledCheck.models.TickHandler;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.repository.RoomRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.HashMap;
import java.util.Map;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OnlineSessionService implements TickHandler {

    private final OnlineSessionRepository onlineSessionRepository;
    private final ChatUserRepository chatUserRepository;
    private final LocationRepository locationRepository;
    private final LocationService locationService;
    private final RoomRepository roomRepository;
    private final SimpMessagingTemplate messagingTemplate;

    // держим с запасом ~4.5x от интервала heartbeat клиента (10 сек) —
    // не хотим ложно разлогинивать из-за пары пропущенных пакетов при лаге сети
    private static final long HEARTBEAT_TIMEOUT_SECONDS = 45;


    /**
     * Очистка протухшего presence при старте.
     *
     * <p>Инициализация через {@code @EventListener(ApplicationReadyEvent)} —
     * на этом этапе AOP-прокси бина уже создан, поэтому {@code @Transactional}
     * открывает транзакцию штатно. В {@code @PostConstruct} прокси ещё нет,
     * и вызов шёл на «сырой» объект ({@code TransactionRequiredException}).</p>
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void clearStalePresenceOnStartup() {
        onlineSessionRepository.deleteAllPresences();
        log.info("Очищены все presence-записи после рестарта сервера");
    }

    /**
     * Главный метод: персонаж вошёл в комнату.
     * Вызывается только по явному клику пользователя на конкретную комнату —
     * автовыбора дефолтной комнаты при входе в локацию больше нет (см. leaveRoom
     * для симметричного явного выхода).
     * Делает 2 вещи одним вызовом:
     *  1) обновляет/создаёт единственную presence-запись персонажа;
     *  2) рассылает presence-событие всем, кто смотрит на эту локацию.
     *
     * <p>Отметку «прочитано» этот метод НЕ делает (вход в комнату сам по себе
     * её не двигает): её обновляют {@code MessageService.getHistoryAndMarkRead}
     * (загрузка истории при открытии комнаты) и STOMP {@code /chat.read}.</p>
     */
    @Transactional
    public void enterRoom(String sessionId, Long characterId, Long locationId, Long roomId) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден: " + characterId));
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new IllegalArgumentException("Локация не найдена: " + locationId));
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Комната не найдена: " + roomId));
        locationService.assertRoomBelongsToLocation(roomId, locationId, characterId);

        OnlineSession presence = onlineSessionRepository.findByCharacterId(characterId)
                .orElseGet(OnlineSession::new);

        Long previousLocationId = presence.getLocation() != null ? presence.getLocation().getId() : null;
        // ключевой момент: смена комнаты внутри той же локации — это НЕ вход в новую локацию
        boolean enteringNewLocation = !locationId.equals(previousLocationId);

        presence.setSessionId(sessionId);
        presence.setCharacter(character);
        presence.setCharacterId(character.getId());
        presence.setLocation(location);
        presence.setRoom(room);
        presence.setLastHeartbeatAt(LocalDateTime.now());
        onlineSessionRepository.save(presence);

        // детальное событие — шлём ВСЕГДА, участники локации должны видеть смену комнаты
        broadcastPresenceDetail(locationId, characterId, true, roomId);

        // счётчик обновляем только при реальном входе в локацию, не при смене комнаты внутри неё
        if (enteringNewLocation) {
            broadcastPresenceCount(locationId, true);
        }

        // ушёл из прошлой локации целиком — гасим и там, и там
        if (previousLocationId != null && enteringNewLocation) {
            broadcastPresenceDetail(previousLocationId, characterId, false, null);
            broadcastPresenceCount(previousLocationId, false);
        }
    }

    /** Heartbeat от клиента (раз в 10 сек) — просто продлевает "жизнь" сессии. */
    @Transactional
    public void heartbeat(String sessionId) {
        int updated = onlineSessionRepository.touchHeartbeat(sessionId, LocalDateTime.now());
        if (updated == 0) {
            // не ошибка — просто эта сессия уже "перехвачена" другой вкладкой
            // того же персонажа, её heartbeat больше никого не продлевает
            log.debug("Heartbeat от сессии {} проигнорирован — presence уже перезахвачен", sessionId);
        }
    }

    /**
     * Быстрый путь дисконнекта — явное закрытие вкладки / разрыв соединения.
     */
    @Transactional
    public void handleDisconnect(String sessionId) {
        onlineSessionRepository.findBySessionId(sessionId).ifPresent(presence -> {
            // защита от гонки двух вкладок: если у персонажа уже открыта вторая
            // вкладка, она успела перезаписать sessionId в этой же строке через
            // enterRoom. Тогда findBySessionId(старый_sessionId) ничего не найдёт —
            // и это правильно, мы не должны сносить presence второй вкладки.
            Long locationId = presence.getLocation().getId();
            Long characterId = presence.getCharacter().getId();

            onlineSessionRepository.deleteBySessionId(sessionId);
            broadcastPresenceDetail(locationId, characterId, false, null);
            broadcastPresenceCount(locationId, false);
        });
    }

    /**
     * Backstop для "тихого" обрыва: сеть упала, процесс убит, ноутбук уснул —
     * close-фрейм в этих случаях никогда не приходит. TickHandler: ищем
     * сессии без heartbeat дольше таймаута и чистим их.
     *
     * Диспетчеризуется единым SchedulerGateway (контракт: fixedDelay, а не
     * fixedRate — fixedRate планирует следующий запуск от начала предыдущего
     * и при скачке системных часов (NTP/clock leap) компенсирует
     * "накопившиеся" запуски лавиной вызовов).
     */
    @Override
    @Transactional
    public void onTick() {
        LocalDateTime threshold = LocalDateTime.now().minusSeconds(HEARTBEAT_TIMEOUT_SECONDS);
        var stale = onlineSessionRepository.findByLastHeartbeatAtBefore(threshold);
        if (stale.isEmpty()) return;

        for (OnlineSession presence : stale) {
            Long locationId = presence.getLocation().getId();
            Long characterId = presence.getCharacter().getId();
            onlineSessionRepository.delete(presence);
            broadcastPresenceDetail(locationId, characterId, false, null);
            broadcastPresenceCount(locationId, false);
        }
        log.info("Очищено {} протухших presence-сессий по heartbeat-таймауту", stale.size());
    }

    /**
     * Интервал срабатывания — 15 секунд.
     */
    @Override
    public long intervalMillis() {
        return 15_000L;
    }

    // ─── рассылка событий подписчикам /topic/location.{id}.presence ───────────
    private void broadcastPresenceDetail(Long locationId, Long characterId, boolean online, Long roomId) {
        messagingTemplate.convertAndSend(
                "/topic/location." + locationId + ".presence",
                new OnlineSessionsResponse(characterId, online, roomId)
        );
    }

    private void broadcastPresenceCount(Long locationId, boolean online) {
        messagingTemplate.convertAndSend(
                "/topic/location." + locationId + ".presence-counts",
                new OnlineSessionsCountResponse(locationId, online)
        );
    }

    public long getOnlineCount(@PathVariable Long locationId) {
        return onlineSessionRepository.countByLocationId(locationId);
    }

    public List<Long> getOnlineCharacterIds(@PathVariable Long locationId) {
        return onlineSessionRepository.findCharacterIdsByLocationId(locationId);
    }

    //Получение активных пользователей для списка локаций в сайдбаре
    public Map<Long, Long> getOnlineCounts(List<Long> locationIds) {
        if (locationIds.isEmpty()) return Map.of();

        Map<Long, Long> result = new HashMap<>();
        locationIds.forEach(id -> result.put(id, 0L)); // локации без онлайна тоже должны быть в ответе с 0

        onlineSessionRepository.countByLocationIdIn(locationIds)
                .forEach(row -> result.put(row.getLocationId(), row.getCount()));

        return result;
    }

    /**
     * Явный выход из комнаты — вызывается при уничтожении ChatArea на фронте
     * (пользователь закрыл комнату/сменил локацию, не выбрав комнату в новой).
     *
     * Защита от гонки: если presence уже перезаписан свежим enterRoom (пользователь
     * успел зайти в другую комнату быстрее, чем долетело уведомление о выходе из
     * старой) — ничего не трогаем, это устаревшее событие про прошлое состояние.
     */
    @Transactional
    public void leaveRoom(Long characterId, Long locationId, Long roomId) {
        onlineSessionRepository.findByCharacterId(characterId).ifPresent(presence -> {
            boolean isSameRoom = presence.getRoom() != null && presence.getRoom().getId().equals(roomId);
            boolean isSameLocation = presence.getLocation() != null && presence.getLocation().getId().equals(locationId);

            if (!isSameRoom || !isSameLocation) {
                log.debug("leaveRoom для персонажа {} проигнорирован — presence уже перезахвачен", characterId);
                return;
            }

            onlineSessionRepository.delete(presence);
            broadcastPresenceDetail(locationId, characterId, false, null);
            broadcastPresenceCount(locationId, false);
        });
    }
}