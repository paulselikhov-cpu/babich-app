package com.platform.chat.engines.application.repository;

import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.application.enums.ApplicationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

@Repository
public interface ApplicationRepository extends JpaRepository<Application, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id")
    Optional<Application> lockById(Long id);

    @Query("""
            select a from Application a where a.cityId = :cityId and (
                :status is null
                or (:expired = true and a.status in (PENDING, APPROVED) and a.deadline <= :now)
                or (a.status = :status and (a.status not in (PENDING, APPROVED) or a.deadline > :now))
            ) order by a.id desc
            """)
    Slice<Application> cityPage(Long cityId, ApplicationStatus status, boolean expired, Instant now, Pageable page);

    List<Application> findByCharacterIdAndStatusInAndDeadlineAfterOrderByIdDesc(
            Long characterId, List<ApplicationStatus> statuses, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Application> findByCityIdAndSubjectKeyAndStatusInOrderById(
            Long cityId, String subjectKey, List<ApplicationStatus> statuses);

    List<Application> findByCityIdAndStatusAndDeadlineAfterAndIdGreaterThanOrderById(
            Long cityId, ApplicationStatus status, Instant now, Long cursor, Pageable page);

    List<Application> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Application> findByUserIdAndCityIdOrderByCreatedAtDesc(Long userId, Long cityId);

    /** Все заявки, свежие сверху. */
    List<Application> findAllByOrderByCreatedAtDesc();

    List<Application> findAllByCityIdOrderByCreatedAtDesc(Long cityId);

    /** Есть ли незакрытая заявка ТИПА у конкретного персонажа (адресно). */
    boolean existsByCharacterIdAndTypeAndStatus(Long characterId, ApplicationType type, ApplicationStatus status);
}
