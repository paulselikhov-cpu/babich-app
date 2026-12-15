package com.platform.chat.engines.chatRoom.service;

import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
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
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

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
    private final AtomicLong revisions = new AtomicLong();

    public record PresenceSnapshot(long version, List<OnlineSessionsResponse> occupants) {}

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
            affected.forEach(id -> reconcile(id, now));
        } else if (!active || !wasActive) {
            reconcile(characterId, now);
        }
    }

    @Transactional
    public void handleDisconnect(String sessionId) {
        Instant now = Instant.now();
        var session = lockOrInitialize(sessionId, now);
        if (session.isClosed()) return;
        session.close(now);
        if (session.getCharacterId() != null) reconcile(session.getCharacterId(), now);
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
        Set<Long> affected = new TreeSet<>();
        for (var sessionId : connections.findExpiredSessionIds(now)) {
            connections.lockSession(sessionId)
                    .filter(current -> !current.getExpiresAt().isAfter(now))
                    .ifPresent(current -> {
                        if (current.getCharacterId() != null) affected.add(current.getCharacterId());
                        if (current.getExpiresAt().isBefore(now.minusSeconds(TIMEOUT_SECONDS))) connections.delete(current);
                    });
        }
        connections.flush();
        affected.forEach(id -> reconcile(id, now));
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
        var character = characters.findByIdForUpdate(characterId).orElse(null);
        if (character == null) return;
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
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                if (oldLocation != null && !oldLocation.equals(newLocation)) publish(oldLocation, characterId, false, null);
                if (newLocation != null) publish(newLocation, characterId, true, newRoom);
            }
        });
    }

    private void publish(Long locationId, Long characterId, boolean online, Long roomId) {
        long version = revisions.incrementAndGet();
        messaging.convertAndSend("/topic/location." + locationId + ".presence",
                new OnlineSessionsResponse(characterId, online, roomId, version));
        messaging.convertAndSend("/topic/location." + locationId + ".presence-counts",
                new OnlineSessionsCountResponse(locationId, presence.countByLocationId(locationId), version));
    }

    @Transactional(readOnly = true)
    public PresenceSnapshot snapshot(Long locationId) {
        long version = revisions.get();
        return new PresenceSnapshot(version, presence.findByLocationId(locationId).stream()
                .map(row -> new OnlineSessionsResponse(row.getCharacterId(), true,
                        row.getRoom() == null ? null : row.getRoom().getId(), version)).toList());
    }

    public long getOnlineCount(Long locationId) {
        return presence.countByLocationId(locationId);
    }

    public List<Long> getOnlineCharacterIds(Long locationId) {
        return presence.findCharacterIdsByLocationId(locationId);
    }

    public Map<Long, Long> getOnlineCounts(List<Long> locationIds) {
        if (locationIds.isEmpty()) return Map.of();
        Map<Long, Long> result = new HashMap<>();
        locationIds.forEach(id -> result.put(id, 0L));
        presence.countByLocationIdIn(locationIds).forEach(row -> result.put(row.getLocationId(), row.getCount()));
        return result;
    }

    @Override
    public long intervalMillis() {
        return 5_000L;
    }
}
