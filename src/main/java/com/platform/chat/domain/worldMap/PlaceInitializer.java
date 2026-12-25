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
                INSERT INTO world_places (city_id, layout_key)
                SELECT id, ? FROM cities
                ON CONFLICT (city_id, layout_key) DO NOTHING
                """, catalog.layout().places().stream()
                .map(plot -> new Object[] {plot.key()}).toList());
        // Existing buildings keep their previous entry level on the expanded progression.
        jdbc.batchUpdate("""
                UPDATE world_places p SET level_override = ?
                WHERE p.layout_key = ? AND p.level_override IS NULL AND p.revision = 0
                  AND EXISTS (SELECT 1 FROM world_buildings b WHERE b.place_id = p.id)
                """, catalog.layout().places().stream()
                .filter(plot -> java.util.Set.of("ring-3", "ring-4", "north-west", "north-east", "south-east").contains(plot.zone()))
                .map(plot -> new Object[] {java.util.Set.of("ring-4", "south-east").contains(plot.zone()) ? 3 : 2, plot.key()})
                .toList());
        // Preserve the first industrial address of cities created before phased unlocking.
        jdbc.update("""
                UPDATE world_places p SET level_override = CASE WHEN p.id = old.id THEN 2
                    ELSE CAST(split_part(old.layout_key, '/', 3) AS integer) + 1 END
                FROM world_places old JOIN locations l ON l.place_id = old.id
                WHERE l.type = 'SYSTEM' AND l.code = 'MINT' AND old.layout_key LIKE 'aurora/industry/%'
                  AND old.layout_key <> 'aurora/industry/1' AND p.city_id = old.city_id
                  AND (p.id = old.id OR p.layout_key = 'aurora/industry/1')
                  AND p.level_override IS NULL AND old.construction_access IS NULL
                """);
    }
}
