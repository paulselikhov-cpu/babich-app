package com.platform.chat.domain.chatUser.repository;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ChatUserRepository extends JpaRepository<ChatUser, Long> {

    // найти по имени персонажа (глобально — для админ-панели)
    Optional<ChatUser> findByCharacterName(String characterName);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChatUser> findByCityIdAndCharacterName(Long cityId, String characterName);

    // проверить уникальность имени персонажа глобально (для админ-панели)
    boolean existsByCharacterName(String characterName);

    // все персонажи по роли
    List<ChatUser> findByRole(ChatRole role);

    // топ по рейтингу
    List<ChatUser> findAllByOrderByRatingDesc();
    List<ChatUser> findByCityIdOrderByRatingDesc(Long cityId);

    // найти всех персонажей пользователя (теперь может быть несколько — по одному на город)
    @Query("SELECT c FROM ChatUser c WHERE c.userId = :userId")
    List<ChatUser> findAllByUserId(@Param("userId") Long userId);

    // Блокирует персонажа в начале операций CoinService; фактический баланс
    // дополнительно защищается блокировкой связанной строки Wallet.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ChatUser c WHERE c.id = :id")
    Optional<ChatUser> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT c.wallet.balance FROM ChatUser c WHERE c.id = :id")
    Optional<Long> findCoinBalanceById(@Param("id") Long id);

    // найти персонажа пользователя в конкретном городе
    @Query("SELECT c FROM ChatUser c WHERE c.userId = :userId AND c.cityId = :cityId")
    Optional<ChatUser> findByUserIdAndCityId(@Param("userId") Long userId, @Param("cityId") Long cityId);

    // проверить существует ли персонаж у пользователя в городе
    @Query("SELECT COUNT(c) > 0 FROM ChatUser c WHERE c.userId = :userId AND c.cityId = :cityId")
    boolean existsByUserIdAndCityId(@Param("userId") Long userId, @Param("cityId") Long cityId);

    // проверить уникальность имени персонажа в рамках города
    @Query("SELECT COUNT(c) > 0 FROM ChatUser c WHERE c.characterName = :characterName AND c.cityId = :cityId")
    boolean existsByCharacterNameAndCityId(@Param("characterName") String characterName, @Param("cityId") Long cityId);

    boolean existsByUserIdAndRole(Long userId, ChatRole role);
    boolean existsByUserIdAndRoleIn(Long userId, List<ChatRole> roles);
    boolean existsByUserIdAndCivicRole(Long userId, CivicRole civicRole);

    // все персонажи города
    List<ChatUser> findByCityId(Long cityId);

    List<ChatUser> findTop20ByCityIdAndIdNotAndCharacterNameStartingWithIgnoreCaseOrderByCharacterNameAsc(
            Long cityId,
            Long excludedCharacterId,
            String characterNamePrefix
    );

    List<ChatUser> findByCityIdAndCivicRole(Long cityId, CivicRole civicRole);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ChatUser c where c.cityId = :cityId and c.civicRole = MAYOR order by c.id")
    List<ChatUser> lockCityMayors(@Param("cityId") Long cityId);

    Optional<ChatUser> findFirstByCityIdAndCivicRole(Long cityId, CivicRole civicRole);

    boolean existsByCityIdAndCivicRoleAndIdNot(Long cityId, CivicRole civicRole, Long id);

    // количество живых персонажей в городе (были онлайн последние 2 суток)
    long countByCityIdAndLastSeenAfter(Long cityId, LocalDateTime since);
}
