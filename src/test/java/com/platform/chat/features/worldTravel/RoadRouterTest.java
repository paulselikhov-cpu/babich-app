package com.platform.chat.features.worldTravel;

import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertFalse;

class RoadRouterTest {
    @Test
    void keepsOpenGoalsReachableFromHomeAtEachLevel() {
        var catalog = new MapLayoutCatalog(new ObjectMapper());
        var roads = new RoadRouter(catalog);
        var home = catalog.plot(catalog.layout().homeKey()).entranceNodeId();
        for (int level = 1; level <= 3; level++) {
            for (var plot : catalog.layout().places()) {
                if (catalog.minimumLevel(plot) <= level) {
                    assertFalse(roads.path(home, plot.entranceNodeId(), level).isEmpty(), plot.key() + " at level " + level);
                }
            }
        }
    }
}
