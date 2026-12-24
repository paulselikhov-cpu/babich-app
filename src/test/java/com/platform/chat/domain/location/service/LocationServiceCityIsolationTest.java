package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.exception.LocationNotFoundException;
import com.platform.chat.domain.location.port.LocationPaymentPort;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.domain.room.port.RoomContentCleaner;
import com.platform.chat.domain.room.repository.RoomReadStatusRepository;
import com.platform.chat.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;
import java.util.List;
import java.util.Map;
import com.platform.chat.domain.room.entity.Room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocationServiceCityIsolationTest {

    @Mock
    private LocationRepository locationRepository;
    @Mock
    private LocationTemplateRepository locationTemplateRepository;
    @Mock
    private LocationUserRepository locationUserRepository;
    @Mock
    private RoomReadStatusRepository roomReadStatusRepository;
    @Mock
    private RoomRepository roomRepository;
    @Mock
    private RoomContentCleaner roomContentCleaner;
    @Mock
    private ChatUserRepository chatUserRepository;
    @Mock
    private CityRepository cityRepository;
    @Mock
    private LocationPaymentPort locationPaymentPort;
    @Mock
    private WalletRepository walletRepository;

    @Mock private org.springframework.context.ApplicationEventPublisher events;
    @Mock private LocationRoles roles;
    @Mock private com.platform.chat.domain.city.service.CityMapChanges mapChanges;

    @Test
    void configuresPrivacyForEveryRoomAndPublishesNewClosures() {
        Location business = locationInCity(20L, 1L, true);
        business.setType(LocationType.BUSINESS);
        when(locationRepository.lockById(20L)).thenReturn(Optional.of(business));
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(characterInCity(10L, 1L)));
        when(roles.isDirector(business, 10L)).thenReturn(true);
        Room first = new Room();
        first.setId(31L);
        Room second = new Room();
        second.setId(32L);
        when(roomRepository.findByLocationIdOrderByOrderIndex(20L)).thenReturn(List.of(first, second));
        assertThatThrownBy(() -> locationService.configureRooms(20L, 10L, Map.of(31L, true, 33L, false)))
                .isInstanceOf(IllegalArgumentException.class);
        var privacy = Map.of(31L, true, 32L, false);
        assertThatThrownBy(() -> locationService.configureRooms(20L, 10L, privacy, Map.of(31L, "unknown")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> locationService.configureRooms(20L, 10L, privacy, Map.of(33L, "cake")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(first.getIsPublic()).isTrue();
        locationService.configureRooms(20L, 10L, privacy, Map.of(31L, "cake"));
        assertThat(first.getIconKey()).isEqualTo("cake");
        assertThat(first.getIsPrivate()).isTrue();
        assertThat(second.getIsPublic()).isTrue();
        locationService.configureRooms(20L, 10L, Map.of(31L, true, 32L, false));
        assertThat(first.getIconKey()).isEqualTo("cake");
        locationService.configureRooms(20L, 10L, privacy, java.util.Collections.singletonMap(31L, null));
        assertThat(first.getIconKey()).isNull();
        verify(events).publishEvent(new LocationVisitPolicy.RoomClosed(20L, 31L));
        locationService.configureRooms(20L, 10L, Map.of(31L, false, 32L, true));
        assertThat(first.getIsPublic()).isTrue();
        assertThat(second.getIsPrivate()).isTrue();
    }

    @Test
    void onlyTheOwnerMayConfigureResidentialRooms() {
        var home = locationInCity(20L, 1L, true);
        when(locationRepository.lockById(20L)).thenReturn(Optional.of(home));
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(characterInCity(10L, 1L)));
        assertThatThrownBy(() -> locationService.configureRooms(20L, 10L, Map.of()))
                .isInstanceOf(AccessDeniedException.class);

        when(roles.role(home, 10L)).thenReturn(LocationUserRole.OWNER);
        var room = new Room();
        room.setId(31L);
        when(roomRepository.findByLocationIdOrderByOrderIndex(20L)).thenReturn(List.of(room));
        locationService.configureRooms(20L, 10L, Map.of(31L, true));
        assertThat(room.getIsPrivate()).isTrue();
    }

    @Test
    void normalizeBusinessCode() {
        assertThat(LocationService.normalizeRoomCode(" sales_1 ")).isEqualTo("SALES_1");
        for (String code : List.of("default", " ", "bad code", "a".repeat(51))) {
            assertThatThrownBy(() -> LocationService.normalizeRoomCode(code)).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @InjectMocks
    private LocationService locationService;

    @Test
    void onlyStaffCanAccessPrivateSystemRooms() {
        ChatUser actor = characterInCity(10L, 1L);
        Location shop = locationInCity(20L, 1L, true);
        shop.setType(LocationType.SYSTEM);
        shop.setCode("GENERAL_MARKET");
        shop.setOpen(true);
        Room sales = new Room();
        sales.setLocation(shop);
        sales.setId(29L);
        Room staff = new Room();
        staff.setLocation(shop);
        staff.setOrderIndex(1);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(actor));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(shop));
        staff.setIsPrivate(true);
        when(roomRepository.findById(29L)).thenReturn(Optional.of(sales));
        locationService.assertRoomAccessible(29L, 10L);
        when(roomRepository.findById(30L)).thenReturn(Optional.of(staff));
        when(roomRepository.findByLocationIdOrderByOrderIndex(20L)).thenReturn(List.of(sales, staff));
        assertThat(locationService.visibleRooms(20L, 10L)).containsExactly(sales);
        assertThatThrownBy(() -> locationService.assertRoomAccessible(30L, 10L))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> locationService.assertRoomBelongsToLocation(30L, 20L, 10L))
                .isInstanceOf(AccessDeniedException.class);
        when(roles.role(shop, 10L)).thenReturn(LocationUserRole.EMPLOYEE);
        assertThat(locationService.visibleRooms(20L, 10L)).containsExactly(sales, staff);
        shop.setOwner(actor);
        locationService.assertRoomAccessible(30L, 10L);
    }

    @Test
    void onlyDirectorRegistersASameCityEmployee() {
        ChatUser owner = characterInCity(10L, 1L);
        ChatUser employee = characterInCity(11L, 1L);
        Location shop = locationInCity(20L, 1L, true);
        shop.setType(LocationType.SYSTEM);
        shop.setOwner(owner);
        shop.setOpen(true);
        when(locationRepository.lockById(20L)).thenReturn(Optional.of(shop));
        when(chatUserRepository.findById(11L)).thenReturn(Optional.of(employee));
        assertThatThrownBy(() -> locationService.setEmployee(20L, 11L, "Ира", true))
                .isInstanceOf(AccessDeniedException.class);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(owner));
        when(chatUserRepository.findByCityIdAndCharacterName(1L, "Ира")).thenReturn(Optional.of(employee));
        when(roles.isDirector(shop, 10L)).thenReturn(true);
        locationService.setEmployee(20L, 10L, " Ира ", true);
        org.mockito.Mockito.verify(roles).grant(shop, employee, LocationUserRole.EMPLOYEE);
    }

    @Test
    void deniesLocationFromAnotherCityBeforeCheckingMembership() {
        ChatUser character = characterInCity(10L, 1L);
        Location location = locationInCity(20L, 2L, true);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));

        assertThatThrownBy(() -> locationService.assertLocationAccessible(20L, 10L))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("другого города");
        verify(locationUserRepository, never()).findByLocationIdAndCharacterId(20L, 10L);
    }

    @Test
    void deniesPrivateLocationWithoutMembershipWithinSameCity() {
        ChatUser character = characterInCity(10L, 1L);
        Location location = locationInCity(20L, 1L, false);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));
        when(locationUserRepository.findByLocationIdAndCharacterId(20L, 10L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> locationService.assertLocationAccessible(20L, 10L))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("приватной локации");
    }

    @Test
    void allowsPublicLocationWithinSameCity() {
        ChatUser character = characterInCity(10L, 1L);
        Location location = locationInCity(20L, 1L, true);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));

        assertThatCode(() -> locationService.assertLocationAccessible(20L, 10L))
                .doesNotThrowAnyException();
        verify(locationUserRepository, never()).findByLocationIdAndCharacterId(20L, 10L);
    }

    @Test
    void treatsClosedSystemLocationAsUnavailableToItsResidents() {
        ChatUser character = characterInCity(10L, 1L);
        Location location = locationInCity(20L, 1L, true);
        location.setType(LocationType.SYSTEM);
        location.setOpen(false);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));

        assertThatThrownBy(() -> locationService.assertLocationAccessible(20L, 10L))
                .isInstanceOf(LocationNotFoundException.class);
    }

    @ParameterizedTest
    @EnumSource(LocationType.class)
    void privacyRequiresMembershipForEveryTypeAndUpdatesTheMap(LocationType type) {
        var location = locationInCity(20L, 1L, true);
        location.setType(type);
        var member = new LocationUser();
        when(locationRepository.lockById(20L)).thenReturn(Optional.of(location));
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(characterInCity(10L, 1L)));
        when(roles.role(location, 10L)).thenReturn(LocationUserRole.OWNER);
        when(locationUserRepository.findByLocationIdAndCharacterId(20L, 10L)).thenReturn(Optional.of(member));
        when(locationUserRepository.findByLocationIdAndCharacterId(20L, 11L)).thenReturn(Optional.empty());

        assertThat(locationService.hasAccess(location, 11L, 1L)).isTrue();
        locationService.configurePrivacy(20L, 10L, true);
        locationService.configurePrivacy(20L, 10L, true);
        assertThat(location.getIsPublic()).isFalse();
        assertThat(locationService.hasAccess(location, 11L, 1L)).isFalse();
        assertThat(locationService.hasAccess(location, 10L, 1L)).isTrue();
        verify(events).publishEvent(new LocationVisitPolicy.LocationPrivatized(20L));

        locationService.configurePrivacy(20L, 10L, false);
        assertThat(locationService.hasAccess(location, 11L, 1L)).isTrue();
        verify(mapChanges, times(2)).changed(1L);
    }

    @Test
    void joinsPublicLocationAndReusesMembershipOnRetry() {
        ChatUser character = characterInCity(10L, 1L);
        Location location = locationInCity(20L, 1L, true);
        when(chatUserRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(character));
        when(locationRepository.lockForRead(20L)).thenReturn(Optional.of(location));
        when(locationUserRepository.save(any(LocationUser.class))).thenAnswer(call -> call.getArgument(0));

        LocationUser membership = locationService.joinPublicLocation(20L, 10L);
        assertThat(membership.getRole()).isEqualTo(LocationUserRole.ROOMMATE);
        assertThat(membership.getCharacter()).isSameAs(character);
        assertThat(membership.getLocation()).isSameAs(location);
        when(locationUserRepository.findByLocationIdAndCharacterId(20L, 10L)).thenReturn(Optional.of(membership));

        assertThat(locationService.joinPublicLocation(20L, 10L)).isSameAs(membership);
        verify(locationUserRepository, times(1)).save(any(LocationUser.class));
    }

    @Test
    void publicJoinRejectsPrivateSystemAndForeignLocations() {
        ChatUser character = characterInCity(10L, 1L);
        Location system = locationInCity(21L, 1L, true);
        system.setType(LocationType.SYSTEM);
        when(chatUserRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(character));
        when(locationRepository.lockForRead(20L)).thenReturn(Optional.of(locationInCity(20L, 1L, false)));
        when(locationRepository.lockForRead(21L)).thenReturn(Optional.of(system));
        when(locationRepository.lockForRead(22L)).thenReturn(Optional.of(locationInCity(22L, 2L, true)));

        for (long id : new long[]{20L, 21L, 22L}) {
            assertThatThrownBy(() -> locationService.joinPublicLocation(id, 10L))
                    .isInstanceOf(AccessDeniedException.class);
        }
        verify(locationUserRepository, never()).save(any(LocationUser.class));
    }

    @Test
    void invitationStillGrantsMembershipInPrivateLocation() {
        ChatUser character = characterInCity(10L, 1L);
        Location location = locationInCity(20L, 1L, false);
        when(chatUserRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findByInviteCode("invite")).thenReturn(Optional.of(location));
        when(locationUserRepository.save(any(LocationUser.class))).thenAnswer(call -> call.getArgument(0));

        LocationUser membership = locationService.joinByInviteCode("invite", 10L);
        assertThat(membership.getLocation()).isSameAs(location);
        assertThat(membership.getRole()).isEqualTo(LocationUserRole.ROOMMATE);
    }

    private ChatUser characterInCity(Long id, Long cityId) {
        ChatUser character = new ChatUser();
        character.setId(id);
        character.setCityId(cityId);
        return character;
    }

    private Location locationInCity(Long id, Long cityId, boolean isPublic) {
        City city = new City();
        city.setId(cityId);
        Location location = new Location();
        location.setId(id);
        location.setCity(city);
        location.setType(LocationType.DEFAULT);
        location.setIsPublic(isPublic);
        location.setOpen(true);
        return location;
    }
}
