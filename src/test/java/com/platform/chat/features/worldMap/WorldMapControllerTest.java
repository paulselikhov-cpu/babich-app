package com.platform.chat.features.worldMap;

import com.platform.auth.service.JwtService;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.EntranceRepository;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorldMapControllerTest {
    @Test
    void hidesPrivateLocationDetailsAndRejectsPlacesInAnotherDistrict() {
        var characters = mock(ChatUserService.class);
        var places = mock(PlaceRepository.class);
        var locations = mock(LocationRepository.class);
        var memberships = mock(LocationUserRepository.class);
        var permissions = mock(LocationService.class);
        var catalog = new MapLayoutCatalog(new ObjectMapper());
        var controller = new WorldMapController(characters, mock(DistrictRepository.class), places,
                mock(BuildingRepository.class), mock(EntranceRepository.class),
                locations, memberships, permissions, catalog, mock(JwtService.class));

        var player = mock(ChatUser.class);
        when(player.getDistrictId()).thenReturn(3L);
        when(characters.getChatUserById(9L)).thenReturn(player);
        var home = mock(Place.class);
        when(home.getId()).thenReturn(15L);
        when(home.getLayoutKey()).thenReturn(catalog.layout().homeKey());
        var district = new District();
        district.setDistrictLevel(1);
        when(home.getDistrict()).thenReturn(district);
        when(places.findByIdAndDistrictId(15L, 3L)).thenReturn(Optional.of(home));
        var location = new Location();
        location.setId(17L);
        location.setType(LocationType.DEFAULT);
        location.setName("JOKSHOME");
        location.setCode("JOKSHOME");
        location.setDistrict(district);
        location.setPlace(home);
        when(locations.findByPlaceId(15L)).thenReturn(List.of(location));
        when(permissions.requiresMembership(location)).thenReturn(true);
        when(memberships.findLocationIdsByCharacterId(9L)).thenReturn(List.of()).thenReturn(List.of(17L));

        var closed = controller.address(() -> "resident", 15L, 9L);
        assertEquals(WorldMapResponse.Availability.PRIVATE, closed.availability());
        assertEquals(WorldMapResponse.Action.NONE, closed.action());
        assertNull(closed.location());

        var accessible = controller.address(() -> "resident", 15L, 9L);
        assertEquals(WorldMapResponse.Action.ENTER, accessible.action());
        assertEquals("JOKSHOME", accessible.location().code());

        var otherDistrict = assertThrows(ResponseStatusException.class,
                () -> controller.address(() -> "resident", 16L, 9L));
        assertEquals(404, otherDistrict.getStatusCode().value());

        when(locations.findByDistrictId(3L)).thenReturn(List.of(location));
        when(memberships.findLocationIdsByCharacterId(9L)).thenReturn(List.of()).thenReturn(List.of(17L));
        assertEquals(List.of(), controller.search(() -> "resident", 9L, "JOKSHOME"));
        var addresses = controller.search(() -> "resident", 9L, "JOKSHOME");
        assertEquals(1, addresses.size());
        assertEquals(15L, addresses.getFirst().placeId());
    }
}
