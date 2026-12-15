package com.platform.chat.engines.chatRoom;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.repository.RoomReadStatusRepository;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import com.platform.chat.engines.chatRoom.repository.MessageRepository;
import com.platform.chat.engines.chatRoom.repository.OnlineSessionRepository;
import com.platform.chat.engines.chatRoom.service.MessageService;
import com.platform.chat.engines.chatRoom.service.OnlineSessionService;
import com.platform.chat.engines.chatRoom.service.UnreadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Сквозные тесты слайса «чат комнаты» ({@code chat.engines.chatRoom}).
 *
 * <p>Покрывают слайс целиком (непрочитанное, отметку чтения, присутствие) и
 * связку «удаление локации → чистка содержимого комнат через порт
 * {@code base.room.port.RoomContentPurger}».</p>
 *
 * <p>Тест не транзакционный: данные коммитятся в dev-БД (как в остальных
 * интеграционных тестах проекта), поэтому все имена/id уникальны на каждый
 * прогон.</p>
 */
@SpringBootTest
class ChatRoomIntegrationTest {

    @Autowired
    private MessageService messageService;

    @Autowired
    private UnreadService unreadService;

    @Autowired
    private OnlineSessionService onlineSessionService;

    @Autowired
    private LocationService locationService;

    @Autowired
    private ChatUserRepository chatUserRepository;

    @Autowired
    private DistrictRepository districtRepository;

    @Autowired
    private LocationRepository locationRepository;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private LocationUserRepository locationUserRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private RoomReadStatusRepository readStatusRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private OnlineSessionRepository onlineSessionRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /** Владелец локации — автор сообщений. */
    private ChatUser author;

    /** Второй персонаж — получатель (у него считаем непрочитанное). */
    private ChatUser reader;

    private Location location;

    private Room room;

    @BeforeEach
    void setUp() {
        long unique = System.nanoTime();
        String name = "ChatRoomTest_" + unique;

        District district = districtRepository.findAll().stream().findFirst().orElseGet(() -> {
            District created = new District();
            created.setName(name);
            created.setCode(String.valueOf(unique % 100_000_000L));
            return districtRepository.save(created);
        });

        author = createCharacter(name + "_author", 10_000L, district);
        reader = createCharacter(name + "_reader", 20_000L, district);

        Location created = new Location();
        created.setName(name);
        created.setDistrict(district);
        created.setPlace(placeRepository.save(new Place(district, "test/chat/" + unique)));
        created.setCode("ROOM_" + (unique % 1_000_000));
        created.setType(LocationType.DEFAULT);
        created.setIsPublic(false);
        created.setOwner(author);
        created.setInviteCode(String.valueOf(unique % 1_000_000_000_000L));
        created.setWallet(Wallet.locationWallet());
        location = locationRepository.save(created);

        Room createdRoom = new Room();
        createdRoom.setLocation(location);
        createdRoom.setName(name + "_room");
        createdRoom.setOrderIndex(0);
        room = roomRepository.save(createdRoom);

        LocationUser membership = new LocationUser();
        membership.setLocation(location);
        membership.setCharacter(author);
        membership.setRole(LocationUserRole.OWNER);
        membership.setIsRegistered(true);
        locationUserRepository.save(membership);
    }

    @Test
    void repeatedAttemptReturnsOriginalIdEvenAfterDeletion() {
        var key = java.util.UUID.randomUUID();
        String roomId = room.getId().toString();
        var first = messageService.storeAttempt(author, "первое", roomId, null, key);
        var repeated = messageService.storeAttempt(author, "повтор", roomId, null, key);
        assertThat(first.created()).isTrue();
        assertThat(repeated.created()).isFalse();
        assertThat(repeated.message().getId()).isEqualTo(first.message().getId());
        assertThat(repeated.message().getContent()).isEqualTo("первое");
        assertThat(messageService.getHistory(room.getId(), author.getId(), 0, 50))
                .singleElement().satisfies(message -> assertThat(message.getClientMessageId()).isEqualTo(key));

        messageService.deleteMessage(first.message().getId(), author);
        var deleted = messageService.storeAttempt(author, "повтор", roomId, null, key);
        assertThat(deleted.created()).isFalse();
        assertThat(deleted.message().getIsDeleted()).isTrue();
        assertThat(deleted.message().getContent()).isNull();
    }

    private ChatUser createCharacter(String username, Long userIdBase, District district) {
        ChatUser user = new ChatUser();
        user.setUserId(userIdBase + System.nanoTime() % 1_000_000L);
        user.setCharacterName(username);
        user.setUsername(username);
        user.setDistrictId(district.getId());
        user.setWallet(Wallet.userWallet(1000L));
        user.setXpUser(0L);
        return chatUserRepository.save(user);
    }

    @Test
    @DisplayName("Непрочитанное: чужие сообщения считаются, свои — нет")
    void unreadCount_countsOthersMessagesOnly() {
        messageService.saveByUser(author, "привет", String.valueOf(room.getId()), null);

        assertThat(unreadService.getUnreadCount(reader.getId(), room.getId())).isEqualTo(1L);
        assertThat(unreadService.getUnreadCount(author.getId(), room.getId())).isZero();
    }

    @Test
    @DisplayName("Отметка чтения сбрасывает непрочитанное в 0")
    void markRead_resetsUnreadCount() {
        messageService.saveByUser(author, "привет", String.valueOf(room.getId()), null);
        assertThat(unreadService.getUnreadCount(reader.getId(), room.getId())).isEqualTo(1L);

        unreadService.markRead(reader.getId(), room.getId());

        assertThat(unreadService.getUnreadCount(reader.getId(), room.getId())).isZero();
        assertThat(readStatusRepository.findByCharacterIdAndRoomId(reader.getId(), room.getId())).isPresent();
    }

    @Test
    void twoConnectionsCountOnce() {
        String sessionId = "sess-" + System.nanoTime();
        seedVisit(null);
        onlineSessionService.heartbeat(sessionId, reader.getId(), UUID.randomUUID(), 1, true);
        onlineSessionService.heartbeat(sessionId + "-other", reader.getId(), UUID.randomUUID(), 1, true);
        assertThat(onlineSessionRepository.findByCharacterId(reader.getId()))
                .hasValueSatisfying(session -> assertThat(session.getRoom()).isNull());
        assertThat(onlineSessionService.getOnlineCount(location.getId())).isEqualTo(1L);
        onlineSessionService.handleDisconnect(sessionId);
        assertThat(onlineSessionService.getOnlineCount(location.getId())).isEqualTo(1L);
        onlineSessionService.handleDisconnect(sessionId + "-other");
        assertThat(onlineSessionService.getOnlineCount(location.getId())).isZero();
    }

    private void seedVisit(Long roomId) {
        jdbc.update("""
                INSERT INTO character_positions (character_id, place_id, location_id, room_id, version)
                VALUES (?, ?, ?, ?, 1)
                """, reader.getId(), location.getPlace().getId(), location.getId(), roomId);
    }

    @Test
    @DisplayName("Удаление локации чистит сообщения и статусы чтения через порт RoomContentPurger")
    void deleteLocation_purgesRoomContent() {
        Long roomId = room.getId();
        messageService.saveByUser(author, "сообщение 1", String.valueOf(roomId), null);
        messageService.saveByUser(author, "сообщение 2", String.valueOf(roomId), null);
        unreadService.markRead(reader.getId(), roomId);
        assertThat(messageRepository.findByRoomIdOrderByCreatedAtDesc(
                roomId, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2L);

        locationService.deleteLocation(location.getId(), author.getId());

        assertThat(messageRepository.findByRoomIdOrderByCreatedAtDesc(
                roomId, PageRequest.of(0, 10)).getTotalElements()).isZero();
        assertThat(readStatusRepository.findByCharacterIdAndRoomId(reader.getId(), roomId)).isEmpty();
        assertThat(roomRepository.findById(roomId)).isEmpty();
        assertThat(locationRepository.findById(location.getId())).isEmpty();
    }
}
