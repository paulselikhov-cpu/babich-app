package com.platform.chat.engines.chatRoom.service;

import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.engines.chatRoom.dto.OnlineSessionsCountResponse;
import com.platform.chat.engines.chatRoom.dto.OnlineSessionsResponse;
import com.platform.chat.engines.chatRoom.entity.AppPresence;
import com.platform.chat.engines.chatRoom.entity.OnlineSession;
import com.platform.chat.engines.chatRoom.repository.AppPresenceRepository;
import com.platform.chat.engines.chatRoom.repository.OnlineSessionRepository;
import com.platform.chat.engines.scheduledCheck.models.TickHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class OnlineSessionService implements TickHandler {
    private static final long TIMEOUT_SECONDS = 45;
    private final AppPresenceRepository connections;
    private final OnlineSessionRepository presence;
    private final ChatUserRepository characters;
    private final LocationRepository locations;
    private final RoomRepository rooms;
    private final LocationVisitPolicy visits;
    private final SimpMessagingTemplate messaging;
    private final ApplicationEventPublisher events;
    private final WorldRealtimeRevisions revisions;

    public record PresenceSnapshot(long version, List<OnlineSessionsResponse> occupants) {}
    public record AppOnlineChanged(Long characterId) {}

    public Set<Long> onlineCharacters(Collection<Long> ids, Instant now) {
        return ids.isEmpty() ? Set.of() : new HashSet<>(connections.findOnlineCharacters(ids, now));
    }

    @Transactional
    public void heartbeat(String sessionId, Long characterId, UUID registrationId, long sequence, boolean active) {
        if (sessionId == null || sequence <= 0) return;
        Instant now = Instant.now();
        var session = lockOrInitialize(sessionId, now);
        if (session.isClosed() || sequence <= session.getSequence()) return;
        Long previousCharacter = session.getCharacterId();
        boolean wasActive = session.getExpiresAt().isAfter(now);
        Instant expiresAt = active ? now.plusSeconds(TIMEOUT_SECONDS) : now;
        session.renew(characterId, registrationId, sequence, expiresAt);
        if (!characterId.equals(previousCharacter)) {
            var affected = new TreeSet<Long>();
            affected.add(characterId);
            if (previousCharacter != null) affected.add(previousCharacter);
            reconcileAll(affected, now);
        } else if (!active || !wasActive) {
            reconcile(characterId, now);
        }
        if (!active) session.detachCharacter();
        if (previousCharacter != null && (!active || !characterId.equals(previousCharacter))) {
            notifyIfOffline(previousCharacter, now);
        }
        if (active && (!wasActive || !characterId.equals(previousCharacter))) {
            events.publishEvent(new AppOnlineChanged(characterId));
        }
    }

    @Transactional
    public void handleDisconnect(String sessionId) {
        Instant now = Instant.now();
        var session = lockOrInitialize(sessionId, now);
        if (session.isClosed()) return;
        session.close(now);
        Long characterId = session.getCharacterId();
        if (characterId != null) {
            session.detachCharacter();
            reconcile(characterId, now);
            notifyIfOffline(characterId, now);
        }
    }

    private void notifyIfOffline(Long characterId, Instant now) {
        if (!connections.existsByCharacterIdAndExpiresAtAfter(characterId, now)) {
            events.publishEvent(new AppOnlineChanged(characterId));
        }
    }

    private AppPresence lockOrInitialize(String sessionId, Instant now) {
        return connections.lockSession(sessionId).orElseGet(() -> {
            connections.initializeSession(sessionId, now);
            return connections.lockSession(sessionId).orElseThrow();
        });
    }

    @Override
    @Transactional
    public void onTick() {
        Instant now = Instant.now();
        Instant purgeBefore = now.minusSeconds(TIMEOUT_SECONDS);
        SortedSet<Long> affected = new TreeSet<>();
        for (var sessionId : connections.findExpiredSessionIds(now, purgeBefore)) {
            connections.lockSession(sessionId)
                    .filter(current -> !current.getExpiresAt().isAfter(now))
                    .ifPresent(current -> {
                        if (current.getCharacterId() != null) {
                            affected.add(current.getCharacterId());
                            current.detachCharacter();
                        }
                        if (current.getExpiresAt().isBefore(purgeBefore)) connections.delete(current);
                    });
        }
        connections.flush();
        reconcileAll(affected, now);
        affected.forEach(id -> notifyIfOffline(id, now));
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void visitChanged(LocationVisitPolicy.VisitChanged event) {
        reconcile(event.characterId(), Instant.now());
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void accessRevoked(LocationVisitPolicy.AccessRevoked event) {
        if (event.characterId() != null) reconcile(event.characterId(), Instant.now());
    }

    private void reconcile(Long characterId, Instant now) {
        characters.findByIdForUpdate(characterId).ifPresent(character -> reconcile(character, characterId, now));
    }

    private void reconcileAll(SortedSet<Long> ids, Instant now) {
        Map<Long, ChatUser> locked = new LinkedHashMap<>();
        for (Long id : ids) characters.findByIdForUpdate(id).ifPresent(character -> locked.put(id, character));
        locked.forEach((id, character) -> reconcile(character, id, now));
    }

    private void reconcile(ChatUser character, Long characterId, Instant now) {
        var row = presence.findByCharacterId(characterId).orElse(null);
        var visit = connections.existsByCharacterIdAndExpiresAtAfter(characterId, now) ? visits.currentVisit(characterId) : null;
        Long oldLocation = row == null ? null : row.getLocation().getId();
        Long oldRoom = row == null || row.getRoom() == null ? null : row.getRoom().getId();
        Long newLocation = visit == null ? null : visit.locationId();
        Long newRoom = visit == null ? null : visit.roomId();
        if (Objects.equals(oldLocation, newLocation) && Objects.equals(oldRoom, newRoom)) return;

        if (visit == null) {
            if (row != null) presence.delete(row);
        } else {
            if (row == null) row = new OnlineSession();
            row.setCharacterId(characterId);
            row.setCharacter(character);
            row.setLocation(locations.getReferenceById(visit.locationId()));
            row.setRoom(visit.roomId() == null ? null : rooms.getReferenceById(visit.roomId()));
            presence.save(row);
        }
        long version = revisions.next();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                boolean locationChanged = !Objects.equals(oldLocation, newLocation);
                if (oldLocation != null && locationChanged) publish(oldLocation, characterId, false, null, true, version);
                if (newLocation != null) publish(newLocation, characterId, true, newRoom, locationChanged, version);
            }
        });
    }

    private void publish(Long locationId, Long characterId, boolean online, Long roomId, boolean countChanged, long version) {
        messaging.convertAndSend("/topic/location." + locationId + ".presence",
                new OnlineSessionsResponse(characterId, online, roomId, version));
        if (countChanged) {
            messaging.convertAndSend("/topic/location." + locationId + ".presence-counts",
                    new OnlineSessionsCountResponse(locationId, getOnlineCount(locationId), version));
        }
    }

    @Transactional(readOnly = true)
    public PresenceSnapshot snapshot(Long locationId) {
        long version = revisions.current();
        return new PresenceSnapshot(version, presence.findLiveByLocationId(locationId, Instant.now()).stream()
                .map(row -> new OnlineSessionsResponse(row.getCharacterId(), true,
                        row.getRoom() == null ? null : row.getRoom().getId(), version)).toList());
    }

    public long presenceVersion() {
        return revisions.current();
    }

    public long getOnlineCount(Long locationId) {
        return getOnlineCount(locationId, Instant.now());
    }

    public long getOnlineCount(Long locationId, Instant now) {
        return presence.countByLocationId(locationId, now);
    }

    public List<Long> getOnlineCharacterIds(Long locationId) {
        return presence.findCharacterIdsByLocationId(locationId, Instant.now());
    }

    public Map<Long, Long> getOnlineCounts(List<Long> locationIds) {
        if (locationIds.isEmpty()) return Map.of();
        Map<Long, Long> result = new HashMap<>();
        locationIds.forEach(id -> result.put(id, 0L));
        presence.countByLocationIdIn(locationIds, Instant.now()).forEach(row -> result.put(row.getLocationId(), row.getCount()));
        return result;
    }

    @Override
    public long intervalMillis() {
        return 5_000L;
    }
}
