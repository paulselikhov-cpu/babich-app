package com.platform.chat.features.worldMap;

import com.platform.chat.domain.worldMap.MapLayout;

import java.util.List;

record WorldMapResponse(
        String worldId, long districtId, int districtLevel, long mapVersion, MapLayout layout,
        List<MapLayout.Edge> edges, List<PlaceState> places, long startPlaceId
) {
    enum Availability { VACANT, BUILT, OPEN_SERVICE, CLOSED_SERVICE, PRIVATE, LOCKED_ZONE }
    enum Action { CREATE, ENTER, CHOOSE_ENTRANCE, NONE }

    record PlaceState(long id, String key, String address, Availability availability, Action action,
                      AddressedLocation location, String building, List<EntranceAddress> entrances, int minimumLevel,
                      boolean canManageBuilding) {}
    record AddressedLocation(long id, String code, String title, String type) {}
    record EntranceAddress(long id, int number) {}
    record LocationAddress(long placeId, long locationId, Long entranceId) {}
    record SearchAddress(String code, String title, String address, long placeId, long locationId, Long entranceId) {}
}
