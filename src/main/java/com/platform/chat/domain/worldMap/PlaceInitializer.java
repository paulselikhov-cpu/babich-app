package com.platform.chat.domain.worldMap;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(0)
@RequiredArgsConstructor
public class PlaceInitializer implements ApplicationRunner {
    private final MapLayoutCatalog catalog;
    private final JdbcTemplate jdbc;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        jdbc.batchUpdate("""
                INSERT INTO world_places (district_id, layout_key)
                SELECT id, ? FROM districts
                ON CONFLICT (district_id, layout_key) DO NOTHING
                """, catalog.layout().places().stream()
                .map(plot -> new Object[] {plot.key()}).toList());
    }
}
