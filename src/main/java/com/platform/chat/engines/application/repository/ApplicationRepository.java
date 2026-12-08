package com.platform.chat.engines.application.repository;

import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.application.enums.ApplicationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ApplicationRepository extends JpaRepository<Application, Long> {

    List<Application> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Application> findByUserIdAndDistrictIdOrderByCreatedAtDesc(Long userId, Long districtId);

    /** Все заявки, свежие сверху. */
    List<Application> findAllByOrderByCreatedAtDesc();

    List<Application> findAllByDistrictIdOrderByCreatedAtDesc(Long districtId);

    /** Есть ли незакрытая заявка ТИПА у конкретного персонажа (адресно). */
    boolean existsByCharacterIdAndTypeAndStatus(Long characterId, ApplicationType type, ApplicationStatus status);
}
