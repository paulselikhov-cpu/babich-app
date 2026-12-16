package com.platform.chat.domain.city.service;

import com.platform.chat.domain.city.entity.City;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CityMapChanges {
    public record MapChanged(long cityId, long mapVersion) {}

    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;

    public void changed(City city) {
        city.setMapVersion(city.getMapVersion() + 1);
        events.publishEvent(new MapChanged(city.getId(), city.getMapVersion()));
    }

    public void changed(Long cityId) {
        long version = jdbc.queryForObject("""
                UPDATE cities SET map_version = map_version + 1 WHERE id = ? RETURNING map_version
                """, Long.class, cityId);
        events.publishEvent(new MapChanged(cityId, version));
    }
}
