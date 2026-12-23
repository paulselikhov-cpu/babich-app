package com.platform.chat.features.social;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService;
import com.platform.chat.features.worldTravel.SocialPositions;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Collection;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SocialService implements com.platform.chat.domain.chatUser.port.DevelopmentFriendships {
    private static final int PAGE_SIZE = 30;
    private static final PageRequest PAGE = PageRequest.of(0, PAGE_SIZE + 1);

    public enum Action { REQUEST, CANCEL, ACCEPT, DECLINE, REMOVE }
    enum Relationship { NONE, OUTGOING, INCOMING, FRIEND }
    enum Status { OFFLINE, STREET, WALKING, LOCATION, PRIVATE_LOCATION }
    record State(long version, Relationship relationship) {}
    record Person(Long id, String characterName, String avatarUrl) {}
    record PlaceLink(String name, Long placeId) {}
    record Friend(Person person, Status status, PlaceLink location) {}
    record Visitor(Person person, boolean friend) {}
    record Request(Person person, Relationship relationship) {}
    record Page<T>(long version, List<T> entries, String nextCursor) {}
    record Requests(Page<Request> page, long incoming) {}
    record Visitors(Page<Visitor> page, long total) {}

    private record Pair(long first, long second) {}

    private record Cursor(String name, long id) {
        static Cursor parse(String cursor) {
            if (cursor == null || cursor.isEmpty()) return new Cursor("", 0);
            int separator = cursor.indexOf(':');
            if (separator > 0 && cursor.length() <= 512) {
                try {
                    long id = Long.parseLong(cursor.substring(0, separator));
                    if (id > 0) return new Cursor(cursor.substring(separator + 1), id);
                } catch (NumberFormatException ignored) {
                    // Отрицательные, слишком большие и нечисловые ключи недопустимы.
                }
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный курсор");
        }
    }

    private final ChatUserService characterService;
    private final ChatUserRepository characters;
    private final SocialRepository friendships;
    private final SocialPositions positions;
    private final LocationService access;
    private final LocationVisitPolicy visits;
    private final OnlineSessionService presence;
    private final SocialSignals signals;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    State state(String username, long viewer, long target) {
        characterService.assertCharacterOwnedBy(username, viewer);
        verifyPair(findCharacter(viewer), findCharacter(target));
        long version = signals.version();
        return new State(version, relationship(findFriendship(pair(viewer, target)), viewer));
    }

    @Transactional
    public void change(String username, long viewer, long target, Action action) {
        characterService.assertCharacterOwnedBy(username, viewer);
        if (viewer == target) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите другого персонажа");
        Pair pair = pair(viewer, target);
        // Обе стороны берут блокировки в одном порядке, включая случай, когда связи ещё нет.
        LockedPair locked = lockPair(pair);
        ChatUser first = locked.first();
        ChatUser second = locked.second();
        Friendship friendship = findFriendship(pair);
        Relationship current = relationship(friendship, viewer);
        boolean changed = switch (action) {
            case REQUEST -> {
                if (current != Relationship.NONE) yield false;
                friendships.save(new Friendship(first, second, viewer));
                yield true;
            }
            case ACCEPT -> {
                if (current == Relationship.FRIEND && friendship.getInitiatorId() != viewer) yield false;
                require(current, Relationship.INCOMING);
                friendship.accept();
                yield true;
            }
            case CANCEL -> remove(friendship, current, Relationship.OUTGOING);
            case DECLINE -> remove(friendship, current, Relationship.INCOMING);
            case REMOVE -> remove(friendship, current, Relationship.FRIEND);
        };
        if (changed) events.publishEvent(new SocialSignals.RelationshipChanged(pair.first(), pair.second()));
    }

    @Transactional
    @Override
    public void ensureDevelopmentFriendship(long initiator, long target) {
        Pair pair = pair(initiator, target);
        LockedPair locked = lockPair(pair);
        Friendship friendship = findFriendship(pair);
        if (friendship == null) {
            friendship = new Friendship(locked.first(), locked.second(), initiator);
            friendship.accept();
            friendships.save(friendship);
        } else if (!friendship.isAccepted()) {
            friendship.accept();
        } else {
            return;
        }
        events.publishEvent(new SocialSignals.RelationshipChanged(pair.first(), pair.second()));
    }

    public record LockedPair(ChatUser first, ChatUser second) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public LockedPair lockAcceptedPair(long viewer, long target) {
        Pair pair = pair(viewer, target);
        LockedPair locked = lockPair(pair);
        require(relationship(findFriendship(pair), viewer), Relationship.FRIEND);
        return locked;
    }

    @Transactional(readOnly = true)
    public Set<Long> acceptedAmong(long viewer, Collection<Long> contacts) {
        return contacts.isEmpty() ? Set.of() : friendships.acceptedAmong(viewer, contacts);
    }

    @Transactional
    public void addFriendToLocation(String username, long viewer, long locationId, long target) {
        characterService.assertCharacterOwnedBy(username, viewer);
        if (viewer == target) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите друга");
        visits.requireLocation(viewer, locationId);
        LockedPair locked = lockAcceptedPair(viewer, target);
        ChatUser friend = locked.first().getId().equals(target) ? locked.first() : locked.second();
        access.addMember(locationId, viewer, friend);
    }

    private LockedPair lockPair(Pair pair) {
        ChatUser first = lockCharacter(pair.first());
        ChatUser second = lockCharacter(pair.second());
        verifyPair(first, second);
        return new LockedPair(first, second);
    }

    @Transactional(readOnly = true)
    Requests requests(String username, long viewer, String cursor) {
        characterService.assertCharacterOwnedBy(username, viewer);
        findCharacter(viewer);
        long version = signals.version();
        var key = Cursor.parse(cursor);
        var rows = friendships.contacts(viewer, false, "", key.name(), key.id(), PAGE);
        long incoming = friendships.countByFirstIdAndAcceptedFalseAndInitiatorIdNot(viewer, viewer)
                + friendships.countBySecondIdAndAcceptedFalseAndInitiatorIdNot(viewer, viewer);
        return new Requests(page(version, rows, row -> new Request(person(row),
                row.getRelated() ? Relationship.OUTGOING : Relationship.INCOMING)), incoming);
    }

    @Transactional(readOnly = true)
    Page<Friend> friends(String username, long viewer, String q, String cursor) {
        characterService.assertCharacterOwnedBy(username, viewer);
        findCharacter(viewer);
        long version = signals.version();
        var key = Cursor.parse(cursor);
        var rows = friendships.contacts(viewer, true, search(q), key.name(), key.id(), PAGE);
        var now = Instant.now();
        var ids = rows.stream().limit(PAGE_SIZE).map(SocialRepository.PersonRow::getId).toList();
        var online = presence.onlineCharacters(ids, now);
        var positionById = positions.find(online);
        var visitedIds = positionById.values().stream().map(SocialPositions.Position::locationId)
                .filter(Objects::nonNull).distinct().toList();
        var visible = visitedIds.isEmpty() ? Map.<Long, Location>of() :
                access.findAccessibleLocations(viewer, visitedIds).stream()
                        .collect(Collectors.toMap(Location::getId, Function.identity()));
        return page(version, rows, row -> {
            Person friend = person(row);
            if (!online.contains(friend.id())) return new Friend(friend, Status.OFFLINE, null);
            var position = positionById.get(friend.id());
            if (position == null) return new Friend(friend, Status.STREET, null);
            if (position.locationId() != null) {
                var location = visible.get(position.locationId());
                return location == null ? new Friend(friend, Status.PRIVATE_LOCATION, null)
                        : new Friend(friend, Status.LOCATION, new PlaceLink(location.getName(),
                        location.getPlace() == null ? null : location.getPlace().getId()));
            }
            if (position.arrivesAt() != null && position.arrivesAt().isAfter(now)) {
                return new Friend(friend, Status.WALKING, null);
            }
            return new Friend(friend, Status.STREET, null);
        });
    }

    @Transactional
    Visitors visitors(String username, long viewer, long location, String q, String cursor, boolean friendsOnly) {
        characterService.assertCharacterOwnedBy(username, viewer);
        visits.requireLocation(viewer, location);
        long version = presence.presenceVersion();
        var key = Cursor.parse(cursor);
        var now = Instant.now();
        var rows = friendships.visitors(location, viewer, now, friendsOnly, search(q), key.name(), key.id(), PAGE);
        return new Visitors(page(version, rows, row -> new Visitor(person(row), row.getRelated())),
                presence.getOnlineCount(location, now));
    }

    private static Pair pair(long viewer, long target) {
        return new Pair(Math.min(viewer, target), Math.max(viewer, target));
    }

    private Friendship findFriendship(Pair pair) {
        return friendships.findByFirstIdAndSecondId(pair.first(), pair.second()).orElse(null);
    }

    private static Relationship relationship(Friendship friendship, long viewer) {
        if (friendship == null) return Relationship.NONE;
        if (friendship.isAccepted()) return Relationship.FRIEND;
        return friendship.getInitiatorId() == viewer ? Relationship.OUTGOING : Relationship.INCOMING;
    }

    private boolean remove(Friendship friendship, Relationship current, Relationship required) {
        if (current == Relationship.NONE) return false;
        require(current, required);
        friendships.delete(friendship);
        return true;
    }

    private static void require(Relationship current, Relationship required) {
        if (current != required) throw new AccessDeniedException("Действие недоступно для этой связи");
    }

    private ChatUser findCharacter(long id) {
        return characters.findById(id).orElseThrow(SocialService::missing);
    }

    private ChatUser lockCharacter(long id) {
        return characters.findByIdForUpdate(id).orElseThrow(SocialService::missing);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Персонаж не найден");
    }

    private static void verifyPair(ChatUser first, ChatUser second) {
        if (first.getId().equals(second.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите другого персонажа");
        }
        if (!Objects.equals(first.getCityId(), second.getCityId())) {
            throw new AccessDeniedException("Персонаж находится в другом городе");
        }
    }

    private static String search(String q) {
        if (q.length() > 128) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Слишком длинное имя");
        return q.strip();
    }

    private static Person person(SocialRepository.PersonRow row) {
        return new Person(row.getId(), row.getCharacterName(), row.getAvatarUrl());
    }

    private static <T> Page<T> page(long version, List<SocialRepository.PersonRow> rows,
                                    Function<SocialRepository.PersonRow, T> mapper) {
        String next = null;
        if (rows.size() > PAGE_SIZE) {
            var last = rows.get(PAGE_SIZE - 1);
            next = last.getId() + ":" + last.getSortName();
        }
        return new Page<>(version, rows.stream().limit(PAGE_SIZE).map(mapper).toList(), next);
    }
}
