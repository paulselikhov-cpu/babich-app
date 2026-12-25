package com.platform.chat.domain.worldMap;

import java.util.List;

public record MapLayout(
        String territory, int version, Bounds bounds, String squareKey, String homeKey,
        List<Label> labels, List<Zone> zones, List<Plot> places, List<Node> nodes,
        List<RoadLine> roadLines
) {
    public static final String INDUSTRIAL_ZONE = "industry";
    public record Bounds(double x, double y, double width, double height) {}
    public record Point(double x, double y) {}
    public record Label(String name, double x, double y) {}
    public record Zone(String key, int minimumLevel) {}
    public record Plot(
            String key, String zone, String address, String building, Point center,
            List<Point> outline, String entranceNodeId, String systemCode, Integer minimumLevel
    ) {
        public boolean reservedForSystem() {
            return systemCode != null || "ring-0".equals(zone);
        }

        public boolean isIndustrial() {
            return INDUSTRIAL_ZONE.equals(zone);
        }
    }
    public record Node(String id, double x, double y) {}
    public record RoadLine(int minimumLevel, List<String> nodes) {}
    public record Edge(String from, String to, double length, int minimumLevel) {}
}
