package com.platform.chat.features.worldTravel;

import com.platform.chat.domain.worldMap.MapLayout;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
class RoadRouter {
    public record RoutePoint(double x, double y, double distance) {}
    private record Connection(String target, double length, int minimumLevel) {}
    private record Candidate(String node, double length) {}

    private final Map<String, MapLayout.Node> nodes;
    private final Map<String, List<Connection>> connections = new HashMap<>();

    RoadRouter(MapLayoutCatalog catalog) {
        nodes = catalog.layout().nodes().stream().collect(Collectors.toUnmodifiableMap(MapLayout.Node::id, Function.identity()));
        for (var edge : catalog.edges()) {
            connections.computeIfAbsent(edge.from(), ignored -> new ArrayList<>())
                    .add(new Connection(edge.to(), edge.length(), edge.minimumLevel()));
            connections.computeIfAbsent(edge.to(), ignored -> new ArrayList<>())
                    .add(new Connection(edge.from(), edge.length(), edge.minimumLevel()));
        }
    }

    List<RoutePoint> path(String from, String to, int districtLevel) {
        var queue = new PriorityQueue<Candidate>(Comparator.comparingDouble(Candidate::length).thenComparing(Candidate::node));
        Map<String, Double> distance = new HashMap<>();
        Map<String, String> previous = new HashMap<>();
        distance.put(from, 0.0);
        queue.add(new Candidate(from, 0));
        while (!queue.isEmpty()) {
            var current = queue.remove();
            if (current.length() > distance.get(current.node())) continue;
            if (current.node().equals(to)) break;
            for (var connection : connections.getOrDefault(current.node(), List.of())) {
                if (connection.minimumLevel() > districtLevel) continue;
                double length = current.length() + connection.length();
                if (length >= distance.getOrDefault(connection.target(), Double.POSITIVE_INFINITY)) continue;
                distance.put(connection.target(), length);
                previous.put(connection.target(), current.node());
                queue.add(new Candidate(connection.target(), length));
            }
        }

        if (!distance.containsKey(to)) return List.of();
        Deque<RoutePoint> path = new ArrayDeque<>();
        for (String id = to; id != null; id = previous.get(id)) {
            var node = nodes.get(id);
            path.addFirst(new RoutePoint(node.x(), node.y(), distance.get(id)));
        }
        return List.copyOf(path);
    }
}
