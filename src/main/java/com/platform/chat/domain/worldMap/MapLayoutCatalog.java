package com.platform.chat.domain.worldMap;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class MapLayoutCatalog {
    private final MapLayout layout;
    private final Map<String, MapLayout.Plot> plots;
    private final List<MapLayout.Edge> edges;
    private final Map<String, Integer> levels;

    public MapLayoutCatalog(ObjectMapper mapper) {
        try (var input = new ClassPathResource("world/aurora-v1.json").getInputStream()) {
            layout = mapper.readValue(input, MapLayout.class);
        } catch (IOException error) {
            throw new UncheckedIOException("Unable to load the Aurora map", error);
        }
        plots = layout.places().stream()
                .collect(Collectors.toUnmodifiableMap(MapLayout.Plot::key, Function.identity()));
        levels = layout.zones().stream().collect(Collectors.toUnmodifiableMap(MapLayout.Zone::key, MapLayout.Zone::minimumLevel));
        Map<String, MapLayout.Node> nodes = layout.nodes().stream()
                .collect(Collectors.toUnmodifiableMap(MapLayout.Node::id, Function.identity()));
        if (!plots.containsKey(layout.squareKey()) || !plots.containsKey(layout.homeKey())
                || plots.values().stream().anyMatch(plot -> !nodes.containsKey(plot.entranceNodeId()) || !levels.containsKey(plot.zone()))) {
            throw new IllegalStateException("Aurora has a missing entrance or starting place");
        }
        var roadEdges = new ArrayList<MapLayout.Edge>();
        for (var road : layout.roadLines()) {
            List<String> line = road.nodes();
            for (int i = 1; i < line.size(); i++) {
                MapLayout.Node from = nodes.get(line.get(i - 1));
                MapLayout.Node to = nodes.get(line.get(i));
                double length = Math.hypot(from.x() - to.x(), from.y() - to.y());
                if (length <= 0) throw new IllegalStateException("Aurora has a zero-length road edge");
                roadEdges.add(new MapLayout.Edge(from.id(), to.id(), length, road.minimumLevel()));
            }
        }
        edges = List.copyOf(roadEdges);
    }

    public MapLayout layout() {
        return layout;
    }

    public MapLayout.Plot plot(String key) {
        return plots.get(key);
    }

    public List<MapLayout.Edge> edges() {
        return edges;
    }

    public int minimumLevel(MapLayout.Plot plot) {
        return Math.max(levels.get(plot.zone()), plot.minimumLevel() == null ? 1 : plot.minimumLevel());
    }

    public int minimumLevel(Place place) {
        return place.getLevelOverride() == null ? minimumLevel(plot(place.getLayoutKey())) : place.getLevelOverride();
    }
}
