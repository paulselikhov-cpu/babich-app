package com.platform.chat.domain.location.repository;

import com.platform.chat.domain.location.dto.LocationUserProjection;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationUserRole;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

/**
 * Репозиторий для работы с пользователями локаций.
 * Через эту таблицу определяем кто в какой локации состоит
 * и какую роль имеет.
 */
@Repository
public interface LocationUserRepository extends JpaRepository<LocationUser, Long> {

    Optional<LocationUser> findByLocationIdAndWorkstation(Long locationId, Integer workstation);

    long countByLocationIdAndRole(Long locationId, LocationUserRole role);

    @Query("SELECT lm.location.id FROM LocationUser lm WHERE lm.character.id = :characterId")
    List<Long> findLocationIdsByCharacterId(@Param("characterId") Long characterId);

    @Query("SELECT lm.location.id FROM LocationUser lm WHERE lm.character.id = :characterId AND lm.location.id IN :locationIds")
    List<Long> findMatchingLocationIds(Long characterId, List<Long> locationIds);

    // найти членство конкретного персонажа в конкретной локации
    // используется чтобы проверить — состоит ли персонаж в локации
    Optional<LocationUser> findByLocationIdAndCharacterId(
            Long locationId,
            Long characterId
    );

    @EntityGraph(attributePaths = "character")
    @Query("""
            SELECT m FROM LocationUser m WHERE m.location.id = :locationId
            AND (:search = '' OR LOCATE(LOWER(:search), LOWER(m.character.characterName)) > 0)
            ORDER BY CASE WHEN m.role = OWNER THEN 0 WHEN m.role = DIRECTOR THEN 1 ELSE 2 END, m.id
            """)
    org.springframework.data.domain.Slice<LocationUser> team(@Param("locationId") Long locationId,
            @Param("search") String search, Pageable pageable);

    // все участники конкретной локации
    @EntityGraph(attributePaths = {"character"})
    List<LocationUser> findByLocationId(Long locationId);

    // все локации конкретного персонажа
    @EntityGraph(attributePaths = {"location", "location.template", "location.wallet"})
    List<LocationUser> findByCharacterId(Long characterId);

    @EntityGraph(attributePaths = "character")
    Optional<LocationUser> findByLocationIdAndRole(Long locationId, LocationUserRole role);

    // Роли участников
    // используется для проверки прав на управление
    List<LocationUser> findByLocationIdAndRoleIn(
            Long locationId,
            List<LocationUserRole> roles
    );

    /**
     * LEFT JOIN на OnlineSession (присутствие, слайс chat.engines.chatRoom) — если записи нет, presenceId будет null
     * (значит офлайн). Онлайн — всегда первыми в списке, дальше по алфавиту.
     */
    @Query("""
    SELECT new com.platform.chat.domain.location.dto.LocationUserProjection(
        lm.character.id,
        lm.character.characterName,
        lm.character.lastSeen,
        cp.id,
        r.id,
        r.name
    )
    FROM LocationUser lm
    LEFT JOIN OnlineSession cp
        ON cp.character.id = lm.character.id AND cp.location.id = lm.location.id
    LEFT JOIN cp.room r
    WHERE lm.location.id = :locationId
      AND (:query IS NULL OR LOWER(lm.character.characterName) LIKE LOWER(CONCAT('%', CAST(:query AS string), '%')))
      AND (
            :onlineFilter IS NULL
            OR (:onlineFilter = true AND cp.id IS NOT NULL)
            OR (:onlineFilter = false AND cp.id IS NULL)
          )
    ORDER BY (CASE WHEN cp.id IS NOT NULL THEN 0 ELSE 1 END), lm.character.characterName
    """)
    Page<LocationUserProjection> search(
            @Param("locationId") Long locationId,
            @Param("query") String query,
            @Param("onlineFilter") Boolean onlineFilter,
            Pageable pageable
    );

    // проверить состоит ли персонаж в локации
    boolean existsByLocationIdAndCharacterId(Long locationId, Long characterId);

    // количество участников локации
    long countByLocationId(Long locationId);
}
