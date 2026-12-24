package com.platform.chat.features.worldMap;

import com.platform.chat.domain.worldMap.MapLayout;

import java.util.List;
import java.util.Map;

record WorldMapResponse(
        String worldId, long cityId, int cityLevel, long mapVersion, int layoutVersion, MapLayout layout,
        Map<String, Sector> sectors, long startPlaceId
) {
    enum Availability { VACANT, BUILT, OPEN_SERVICE, CLOSED_SERVICE, PRIVATE, LOCKED_ZONE }
    enum Action { CREATE, ENTER, DIRECTORY, NONE }

    record Sector(String revision, List<PlaceState> places) {}
    record PlaceState(long id, String key, String address, Availability availability, Action action,
                      AddressedLocation location, String building, int minimumLevel,
                      boolean canManageBuilding, Integer appearanceLevel) {
        PlaceState(long id, String key, String address, Availability availability, Action action,
                   AddressedLocation location, String building, int minimumLevel, boolean canManageBuilding) {
            this(id, key, address, availability, action, location, building, minimumLevel, canManageBuilding, null);
        }
    }
    record AddressedLocation(long id, String code, String title, String type) {}
    record LocationAddress(long placeId, long locationId) {}
    record SearchAddress(String code, String title, String address, long placeId, long locationId) {}
}
