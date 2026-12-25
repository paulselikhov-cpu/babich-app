package com.platform.chat.domain.location.repository;

import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.springframework.data.domain.Pageable;

/**
 * Репозиторий для работы с локациями.
 * Локация может быть как пользовательской (созданной из шаблона), так и системной.
 */
@Repository
public interface LocationRepository extends JpaRepository<Location, Long> {

    @Query("select l.locationLevel from Location l where l.city.id = :cityId and l.code = 'CITY_HALL'")
    Optional<Integer> findCityHallLevel(@Param("cityId") Long cityId);

    default int cityHallLevel(Long cityId) {
        return findCityHallLevel(cityId).orElse(1);
    }

    interface PlotLocation {
        Long getPlaceId();
        String getName();
        String getCode();
        LocationType getType();
    }

    @Query("select l.place.id as placeId, l.name as name, l.code as code, l.type as type from Location l where l.city.id = :cityId")
    List<PlotLocation> plotLocations(@Param("cityId") Long cityId);

    long countByCityIdAndType(Long cityId, LocationType type);

    long countByCityIdAndOwnerUserIdAndType(Long cityId, Long userId, LocationType type);

    List<Location> findByCityIdAndOwnerUserIdAndTypeOrderById(Long cityId, Long userId, LocationType type);

    @Query("select l.id from Location l where l.taxNextAt <= :now order by l.taxNextAt, l.id")
    List<Long> taxDue(Instant now, Pageable page);

    @Query("""
            select l from Location l where l.city.id = :cityId and l.open = true
              and l.type in (SYSTEM, BUSINESS) and l.code <> 'CITY_HALL'
              and (:search = '' or locate(lower(:search), lower(l.name)) > 0)
            order by l.id
            """)
    org.springframework.data.domain.Slice<Location> taxableLocations(Long cityId, String search, Pageable page);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Location l where l.id = :id")
    Optional<Location> lockById(@Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Location l where l.city.id = :cityId and l.code = :code and l.type = SYSTEM")
    Optional<Location> lockSystemLocation(@Param("cityId") Long cityId, @Param("code") String code);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_READ)
    @Query("select l from Location l where l.id = :id")
    Optional<Location> lockForRead(@Param("id") Long id);

    // все публичные пользовательские локации — показываем в общем списке
    List<Location> findByIsPublicTrue();

    @EntityGraph(attributePaths = {"wallet", "template"})
    List<Location> findByCityIdAndIsPublicTrue(Long cityId);

    // все системные локации (по всем городам)
    List<Location> findByType(LocationType type);

    // Баланс кошелька добавляется в LocationResponse после завершения транзакции.
    @EntityGraph(attributePaths = "wallet")
    List<Location> findByCityIdAndType(Long cityId, LocationType type);

    // все локации города, в том числе системные и пользовательские
    @EntityGraph(attributePaths = "wallet")
    List<Location> findByCityIdOrderByIdAsc(Long cityId);

    /**
     * Найти локацию по коду ВНУТРИ города.
     *
     * <p>Основной способ адресации локации: код уникален только в пределах
     * города (город = «сервер»), поэтому вызывающий обязан передать именно тот
     * город, в котором ищет. Для системных локаций — константы из
     * {@code SystemLocationCode}.</p>
     */
    Optional<Location> findByCityIdAndCode(Long cityId, String code);

    // существует ли такой код в городе — проверка уникальности при создании
    boolean existsByCityIdAndCode(Long cityId, String code);

    boolean existsByPlaceId(Long placeId);

    @EntityGraph(attributePaths = "template")
    List<Location> findByPlaceId(Long placeId);

    List<Location> findByUnitBuildingId(Long buildingId);

    boolean existsByUnitId(Long unitId);

    @EntityGraph(attributePaths = "template")
    List<Location> findByCityId(Long cityId);

    // системные локации с назначенным ответственным не входят в профиль "мои локации"
    List<Location> findByOwnerIdAndTypeNot(Long ownerId, LocationType type);

    // найти локацию по invite_code — для вступления по ссылке
    // например /chat/join/abc123xy
    Optional<Location> findByInviteCode(String inviteCode);

    // проверить существует ли такой invite_code
    // при генерации кода проверяем уникальность
    boolean existsByInviteCode(String inviteCode);

    // все локации созданные из конкретного шаблона
    // полезно для статистики — сколько "хрущевок" создано
    List<Location> findByTemplateId(Long templateId);

    /**
     * Все локации в которых состоит персонаж (через location_users).
     * @Query = пишем HQL вручную когда Spring не может сгенерировать по имени метода.
     * HQL похож на SQL но использует названия Java классов и полей,
     * а не названия таблиц и колонок.
     *
     * JOIN FETCH = загрузить локацию вместе с шаблоном за один запрос
     * чтобы избежать проблемы N+1 (когда для каждой локации делается
     * отдельный запрос за шаблоном).
     */
    @Query("""
        SELECT l FROM Location l
        JOIN FETCH l.template
        JOIN LocationUser lm ON lm.location = l
        WHERE lm.character.id = :characterId
    """)
    List<Location> findAllByMemberCharacterId(@Param("characterId") Long characterId);
}
