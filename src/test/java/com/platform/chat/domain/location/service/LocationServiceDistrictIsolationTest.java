package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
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
