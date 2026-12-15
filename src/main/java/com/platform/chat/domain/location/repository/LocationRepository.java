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

/**
 * Репозиторий для работы с локациями.
 * Локация может быть как пользовательской (созданной из шаблона), так и системной.
 */
@Repository
public interface LocationRepository extends JpaRepository<Location, Long> {

    // все публичные пользовательские локации — показываем в общем списке
    List<Location> findByIsPublicTrue();

    @EntityGraph(attributePaths = {"wallet", "template"})
    List<Location> findByDistrictIdAndIsPublicTrue(Long districtId);

    // все системные локации (по всем районам)
    List<Location> findByType(LocationType type);

    // Баланс кошелька добавляется в LocationResponse после завершения транзакции.
    @EntityGraph(attributePaths = "wallet")
    List<Location> findByDistrictIdAndType(Long districtId, LocationType type);

    // все локации района, в том числе системные и пользовательские
    @EntityGraph(attributePaths = "wallet")
    List<Location> findByDistrictIdOrderByIdAsc(Long districtId);

    /**
     * Найти локацию по коду ВНУТРИ района.
     *
     * <p>Основной способ адресации локации: код уникален только в пределах
     * района (район = «сервер»), поэтому вызывающий обязан передать именно тот
     * район, в котором ищет. Для системных локаций — константы из
     * {@code SystemLocationCode}.</p>
     */
    Optional<Location> findByDistrictIdAndCode(Long districtId, String code);

    // существует ли такой код в районе — проверка уникальности при создании
    boolean existsByDistrictIdAndCode(Long districtId, String code);

    boolean existsByPlaceId(Long placeId);

    @EntityGraph(attributePaths = "template")
    List<Location> findByPlaceId(Long placeId);

    List<Location> findByUnitEntranceId(Long entranceId);

    boolean existsByUnitId(Long unitId);

    @EntityGraph(attributePaths = "template")
    List<Location> findByDistrictId(Long districtId);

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
