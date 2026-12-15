package com.platform.chat.domain.district.service;

import com.platform.chat.domain.district.entity.District;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DistrictMapChanges {
    public record MapChanged(long districtId, long mapVersion) {}

    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;

    public void changed(District district) {
        district.setMapVersion(district.getMapVersion() + 1);
        events.publishEvent(new MapChanged(district.getId(), district.getMapVersion()));
    }

    public void changed(Long districtId) {
        long version = jdbc.queryForObject("""
                UPDATE districts SET map_version = map_version + 1 WHERE id = ? RETURNING map_version
                """, Long.class, districtId);
        events.publishEvent(new MapChanged(districtId, version));
    }
}
