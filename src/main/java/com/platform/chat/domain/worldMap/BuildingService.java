package com.platform.chat.domain.worldMap;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
public class BuildingService {
    private final BuildingRepository buildings;
    private final UnitRepository units;

    public Unit createDirect(Place place, Long ownerId) {
        var building = buildings.save(new Building(place, Building.Mode.DIRECT, 1, ownerId));
        return units.save(new Unit(building, 1, false));
    }

    public List<Unit> createDirectory(Place place, Long ownerId, int floors, int unitCount, boolean listed) {
        var building = buildings.save(new Building(place, Building.Mode.DIRECTORY, floors, ownerId));
        return IntStream.rangeClosed(1, unitCount)
                .mapToObj(number -> units.save(new Unit(building, number, listed))).toList();
    }
}
