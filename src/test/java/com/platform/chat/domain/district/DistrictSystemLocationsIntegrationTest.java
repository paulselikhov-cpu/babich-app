package com.platform.chat.domain.district;

import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.service.DistrictService;
import com.platform.chat.domain.district.dto.DistrictResponse;
import com.platform.chat.domain.location.dto.DistrictLocationAdminResponse;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Регресс на баг: {@code District.systemLocations} — это {@code @OneToMany(mappedBy = "district")},
 * а {@code mappedBy} лишь связывает коллекцию с FK {@code locations.district_id} и НЕ фильтрует.
 * В итоге {@code GET /api/districts} в «системных локациях» отдавал ВСЕ локации района,
 * включая пользовательские и приватные чужие. Фильтр типа задан
 * {@code @SQLRestriction("type = 'SYSTEM'")}; доступность закрытых системных локаций
 * дополнительно фильтруется в DTO и сервисе района.
 *
 * <p>Тест не транзакционный (как остальные интеграционные тесты проекта): данные коммитятся
 * в dev-БД, поэтому код района/имена уникальны на каждый прогон.</p>
 *
 * <p><b>Запускать только против изолированной БД</b> — иначе старт контекста с
 * {@code ddl-auto: create} из {@code application.yaml} пересоздаст схему dev-БД chatdb
 * и сотрёт данные пользователя:</p>
 * <pre>
 * docker exec babich-postgres psql -U chatuser -d postgres -c "CREATE DATABASE chatdb_test"
 * cd babich-app && SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/chatdb_test \
 *   mvn -o test -Dtest=DistrictSystemLocationsIntegrationTest
 * </pre>
 */
@SpringBootTest
class DistrictSystemLocationsIntegrationTest {

    @Autowired
    private DistrictRepository districtRepository;

    @Autowired
    private LocationRepository locationRepository;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private LocationService locationService;

    @Autowired
    private DistrictService districtService;

    @Test
    @DisplayName("Системные локации района загружаются с кошельками, баланс можно изменить")
    void systemLocationsAreFilteredAndWalletBalancesCanBeUpdated() {
        String code = "TEST-DIST-" + System.nanoTime();
        District district = new District();
        district.setCode(code);
        district.setName("Тестовый район " + code);
        district = districtRepository.save(district);
        Long districtId = district.getId();

        Location systemLocation = new Location();
        systemLocation.setDistrict(district);
        systemLocation.setPlace(placeRepository.save(new Place(district, "aurora/ring/0/7")));
        systemLocation.setName("Мэрия (тест)");
        systemLocation.setCode("CITY_HALL");
        systemLocation.setType(LocationType.SYSTEM);
        systemLocation.setWallet(Wallet.locationWallet());
        systemLocation = locationRepository.save(systemLocation);

        Location closedSystemLocation = new Location();
        closedSystemLocation.setDistrict(district);
        closedSystemLocation.setPlace(placeRepository.save(new Place(district, "aurora/ring/0/0")));
        closedSystemLocation.setName("Полицейский участок (тест)");
        closedSystemLocation.setCode("POLICE_STATION");
        closedSystemLocation.setType(LocationType.SYSTEM);
        closedSystemLocation.setOpen(false);
        closedSystemLocation.setWallet(Wallet.locationWallet());
        closedSystemLocation = locationRepository.save(closedSystemLocation);
        Location closedLocation = closedSystemLocation;
        Room closedRoom = new Room();
        closedRoom.setLocation(closedSystemLocation);
        closedRoom.setName("Закрытая комната");
        closedRoom = roomRepository.save(closedRoom);
        Long closedRoomId = closedRoom.getId();

        Location userLocation = new Location();
        userLocation.setDistrict(district);
        userLocation.setPlace(placeRepository.save(new Place(district, "aurora/south/0/1")));
        userLocation.setName("Квартира игрока (тест)");
        userLocation.setCode("PLAYER_" + (System.nanoTime() % 1_000_000));
        userLocation.setType(LocationType.DEFAULT);
        userLocation.setIsPublic(false);
        userLocation.setWallet(Wallet.locationWallet());
        userLocation = locationRepository.save(userLocation);

        District loaded = districtRepository.findByIdWithSystemLocations(district.getId()).orElseThrow();

        List<Location> systemLocations = loaded.getSystemLocations();
        assertThat(systemLocations)
                .as("в systemLocations не должно быть пользовательской локации")
                .extracting(Location::getId)
                .containsExactlyInAnyOrder(systemLocation.getId(), closedSystemLocation.getId());
        assertThat(systemLocations)
                .allMatch(l -> l.getType() == LocationType.SYSTEM);
        assertThat(systemLocations)
                .extracting(Location::getId)
                .doesNotContain(userLocation.getId());
        assertThat(DistrictResponse.fromEntity(loaded).getSystemLocations())
                .extracting(location -> location.getId())
                .containsExactly(systemLocation.getId());
        assertThat(districtService.getSystemLocationsByDistrict(districtId))
                .extracting(Location::getId)
                .containsExactly(systemLocation.getId());
        assertThatThrownBy(() -> locationService.assertSystemLocationOpen(closedLocation.getId()))
                .isInstanceOf(com.platform.chat.domain.location.exception.LocationNotFoundException.class);
        assertThatThrownBy(() -> locationService.assertRoomLocationOpen(closedRoomId))
                .isInstanceOf(com.platform.chat.domain.location.exception.LocationNotFoundException.class);

        List<Location> listedSystemLocations = districtRepository.findAllWithSystemLocations().stream()
                .filter(d -> d.getId().equals(districtId))
                .findFirst()
                .orElseThrow()
                .getSystemLocations();
        assertThat(listedSystemLocations)
                .extracting(location -> location.getWallet().getBalance())
                .containsExactly(0L);

        assertThat(locationRepository.findByDistrictIdAndType(districtId, LocationType.SYSTEM))
                .extracting(location -> location.getWallet().getBalance())
                .containsExactly(0L);

        DistrictLocationAdminResponse updated = locationService.updateDistrictLocationWalletBalance(
                districtId,
                systemLocation.getId(),
                75L
        );
        assertThat(updated.walletBalance()).isEqualTo(75L);
    }
}
