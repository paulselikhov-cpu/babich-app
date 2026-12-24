package com.platform.chat.features.worldMap;

import com.platform.auth.service.JwtService;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.BuildingRepository;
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
    void reusesGeometryAndOnlyReturnsSectorsWhoseViewHasChanged() {
        var characters = mock(ChatUserService.class);
        var cities = mock(CityRepository.class);
        var places = mock(PlaceRepository.class);
        var locations = mock(LocationRepository.class);
        var memberships = mock(LocationUserRepository.class);
        var permissions = mock(LocationService.class);
        var mapper = new ObjectMapper();
        var catalog = new MapLayoutCatalog(mapper);
        var controller = new WorldMapController(characters, cities, places,
                mock(BuildingRepository.class),
                locations, memberships, permissions, catalog, mock(JwtService.class), mapper);
        var player = mock(ChatUser.class);
        when(player.getCityId()).thenReturn(3L);
        when(characters.getChatUserById(9L)).thenReturn(player);
        var city = new City();
        city.setId(3L);
        when(cities.findById(3L)).thenReturn(Optional.of(city));

        var square = mock(Place.class);
        when(square.getLayoutKey()).thenReturn(catalog.layout().squareKey());
        when(square.getId()).thenReturn(10L);
        var home = mock(Place.class);
        when(home.getLayoutKey()).thenReturn(catalog.layout().homeKey());
        when(home.getId()).thenReturn(20L);
        when(places.findAllByCityId(3L)).thenReturn(List.of(square, home));
        int homeLevel = catalog.minimumLevel(catalog.plot(catalog.layout().homeKey()));
        when(locations.cityHallLevel(city.getId())).thenReturn(homeLevel);

        var location = new Location();
        location.setId(30L);
        location.setPlace(home);
        location.setType(LocationType.DEFAULT);
        location.setCode("HOME");
        location.setName("Дом");
        when(locations.findByCityId(3L)).thenReturn(List.of(location));
        when(permissions.requiresMembership(location)).thenReturn(true);
        when(memberships.findLocationIdsByCharacterId(9L)).thenReturn(List.of(30L), List.of(), List.of());
        var initial = controller.map(() -> "resident", 9L, null, "");
        String revisions = initial.sectors().entrySet().stream()
                .map(entry -> entry.getKey() + ":" + entry.getValue().revision())
                .collect(java.util.stream.Collectors.joining(","));

        var delta = controller.map(() -> "resident", 9L, initial.layoutVersion(), revisions);
        assertNull(delta.layout());
        assertEquals(initial.sectors().keySet(), delta.sectors().keySet());
        var changed = delta.sectors().values().stream().map(WorldMapResponse.Sector::places)
                .filter(java.util.Objects::nonNull).flatMap(List::stream).toList();
        var hidden = changed.stream().filter(place -> place.id() == 20L).findFirst().orElseThrow();
        assertNull(hidden.location());
        assertEquals(WorldMapResponse.Availability.PRIVATE, hidden.availability());
        assertEquals(1, delta.sectors().entrySet().stream().filter(entry -> entry.getValue().places() != null).count());

        String hiddenRevision = delta.sectors().entrySet().stream()
                .map(entry -> entry.getKey() + ":" + entry.getValue().revision())
                .collect(java.util.stream.Collectors.joining(","));
        location.setAppearanceLevel(2);
        var facadeDelta = controller.map(() -> "resident", 9L, initial.layoutVersion(), hiddenRevision);
        var updated = facadeDelta.sectors().values().stream().map(WorldMapResponse.Sector::places)
                .filter(java.util.Objects::nonNull).flatMap(List::stream)
                .filter(place -> place.id() == 20L).findFirst().orElseThrow();
        assertEquals(2, updated.appearanceLevel());
        assertNull(updated.location());
    }

    @Test
    void hidesPrivateLocationDetailsAndRejectsPlacesInAnotherCity() {
        var characters = mock(ChatUserService.class);
        var places = mock(PlaceRepository.class);
        var locations = mock(LocationRepository.class);
        var memberships = mock(LocationUserRepository.class);
        var permissions = mock(LocationService.class);
        var catalog = new MapLayoutCatalog(new ObjectMapper());
        var controller = new WorldMapController(characters, mock(CityRepository.class), places,
                mock(BuildingRepository.class),
                locations, memberships, permissions, catalog, mock(JwtService.class), new ObjectMapper());

        var player = mock(ChatUser.class);
        when(player.getCityId()).thenReturn(3L);
        when(characters.getChatUserById(9L)).thenReturn(player);
        var home = mock(Place.class);
        when(home.getId()).thenReturn(15L);
        when(home.getLayoutKey()).thenReturn(catalog.layout().homeKey());
        var city = new City();
        when(locations.cityHallLevel(3L)).thenReturn(catalog.minimumLevel(catalog.plot(catalog.layout().homeKey())));
        when(home.getCity()).thenReturn(city);
        when(places.findByIdAndCityId(15L, 3L)).thenReturn(Optional.of(home));
        var location = new Location();
        location.setId(17L);
        location.setType(LocationType.DEFAULT);
        location.setName("JOKSHOME");
        location.setCode("JOKSHOME");
        location.setCity(city);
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

        var otherCity = assertThrows(ResponseStatusException.class,
                () -> controller.address(() -> "resident", 16L, 9L));
        assertEquals(404, otherCity.getStatusCode().value());

        when(locations.findByCityId(3L)).thenReturn(List.of(location));
        when(memberships.findLocationIdsByCharacterId(9L)).thenReturn(List.of()).thenReturn(List.of(17L));
        assertEquals(List.of(), controller.search(() -> "resident", 9L, "JOKSHOME"));
        var addresses = controller.search(() -> "resident", 9L, "JOKSHOME");
        assertEquals(1, addresses.size());
        assertEquals(15L, addresses.getFirst().placeId());
    }
}
