package com.platform.chat.domain.worldMap;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
public class BuildingService {
    private final BuildingRepository buildings;
    private final EntranceRepository entrances;
    private final UnitRepository units;

    public Unit createDirect(Place place, Long ownerId) {
        var building = buildings.save(new Building(place, Building.Mode.DIRECT, 1, ownerId));
        var entrance = entrances.save(new Entrance(building, 1));
        return units.save(new Unit(entrance, 1, false));
    }

    public List<Unit> createDirectory(Place place, Long ownerId, int floors, int entranceCount, int unitsPerEntrance, boolean listed) {
        var building = buildings.save(new Building(place, Building.Mode.DIRECTORY, floors, ownerId));
        return IntStream.rangeClosed(1, entranceCount)
                .mapToObj(number -> entrances.save(new Entrance(building, number)))
                .flatMap(entrance -> IntStream.rangeClosed(1, unitsPerEntrance)
                        .mapToObj(number -> units.save(new Unit(entrance, number, listed))))
                .toList();
    }
}
