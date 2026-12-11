package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.exception.LocationNotFoundException;
import com.platform.chat.domain.location.port.LocationPaymentPort;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.domain.room.port.RoomContentCleaner;
import com.platform.chat.domain.room.repository.RoomReadStatusRepository;
import com.platform.chat.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocationServiceDistrictIsolationTest {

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
    private DistrictRepository districtRepository;
    @Mock
    private LocationPaymentPort locationPaymentPort;
    @Mock
    private WalletRepository walletRepository;

    @InjectMocks
    private LocationService locationService;

    @Test
    void deniesLocationFromAnotherDistrictBeforeCheckingMembership() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location location = locationInDistrict(20L, 2L, true);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));

        assertThatThrownBy(() -> locationService.assertLocationAccessible(20L, 10L))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("другого района");
        verify(locationUserRepository, never()).findByLocationIdAndCharacterId(20L, 10L);
    }

    @Test
    void deniesPrivateLocationWithoutMembershipWithinSameDistrict() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location location = locationInDistrict(20L, 1L, false);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));
        when(locationUserRepository.findByLocationIdAndCharacterId(20L, 10L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> locationService.assertLocationAccessible(20L, 10L))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("приватной локации");
    }

    @Test
    void allowsPublicLocationWithinSameDistrict() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location location = locationInDistrict(20L, 1L, true);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));

        assertThatCode(() -> locationService.assertLocationAccessible(20L, 10L))
                .doesNotThrowAnyException();
        verify(locationUserRepository, never()).findByLocationIdAndCharacterId(20L, 10L);
    }

    @Test
    void treatsClosedSystemLocationAsUnavailableToItsResidents() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location location = locationInDistrict(20L, 1L, true);
        location.setType(LocationType.SYSTEM);
        location.setOpen(false);
        when(chatUserRepository.findById(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));

        assertThatThrownBy(() -> locationService.assertLocationAccessible(20L, 10L))
                .isInstanceOf(LocationNotFoundException.class);
    }

    @Test
    void joinsPublicLocationAndReusesMembershipOnRetry() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location location = locationInDistrict(20L, 1L, true);
        when(chatUserRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(location));
        when(locationUserRepository.save(any(LocationUser.class))).thenAnswer(call -> call.getArgument(0));

        LocationUser membership = locationService.joinPublicLocation(20L, 10L);
        assertThat(membership.getRole()).isEqualTo(LocationUserRole.MEMBER);
        assertThat(membership.getCharacter()).isSameAs(character);
        assertThat(membership.getLocation()).isSameAs(location);
        when(locationUserRepository.findByLocationIdAndCharacterId(20L, 10L)).thenReturn(Optional.of(membership));

        assertThat(locationService.joinPublicLocation(20L, 10L)).isSameAs(membership);
        verify(locationUserRepository, times(1)).save(any(LocationUser.class));
    }

    @Test
    void publicJoinRejectsPrivateSystemAndForeignLocations() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location system = locationInDistrict(21L, 1L, true);
        system.setType(LocationType.SYSTEM);
        when(chatUserRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findById(20L)).thenReturn(Optional.of(locationInDistrict(20L, 1L, false)));
        when(locationRepository.findById(21L)).thenReturn(Optional.of(system));
        when(locationRepository.findById(22L)).thenReturn(Optional.of(locationInDistrict(22L, 2L, true)));

        for (long id : new long[]{20L, 21L, 22L}) {
            assertThatThrownBy(() -> locationService.joinPublicLocation(id, 10L))
                    .isInstanceOf(AccessDeniedException.class);
        }
        verify(locationUserRepository, never()).save(any(LocationUser.class));
    }

    @Test
    void invitationStillGrantsMembershipInPrivateLocation() {
        ChatUser character = characterInDistrict(10L, 1L);
        Location location = locationInDistrict(20L, 1L, false);
        when(chatUserRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(character));
        when(locationRepository.findByInviteCode("invite")).thenReturn(Optional.of(location));
        when(locationUserRepository.save(any(LocationUser.class))).thenAnswer(call -> call.getArgument(0));

        LocationUser membership = locationService.joinByInviteCode("invite", 10L);
        assertThat(membership.getLocation()).isSameAs(location);
        assertThat(membership.getRole()).isEqualTo(LocationUserRole.MEMBER);
    }

    private ChatUser characterInDistrict(Long id, Long districtId) {
        ChatUser character = new ChatUser();
        character.setId(id);
        character.setDistrictId(districtId);
        return character;
    }

    private Location locationInDistrict(Long id, Long districtId, boolean isPublic) {
        District district = new District();
        district.setId(districtId);
        Location location = new Location();
        location.setId(id);
        location.setDistrict(district);
        location.setType(LocationType.DEFAULT);
        location.setIsPublic(isPublic);
        location.setOpen(true);
        return location;
    }
}
