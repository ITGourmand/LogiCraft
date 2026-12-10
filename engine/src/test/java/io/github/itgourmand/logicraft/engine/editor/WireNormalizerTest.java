package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WireNormalizerTest {
    @Test
    void collinearTouchingWiresBecomeOne() {
        List<CircWire> wires = List.of(wire(0, 0, 20, 0), wire(20, 0, 50, 0), wire(30, 0, 40, 0));
        assertEquals(List.of(wire(0, 0, 50, 0)), WireNormalizer.normalize(wires, List.of()));
    }

    @Test
    void aWireEndingOnAnotherCutsIt() {
        List<CircWire> normalized = WireNormalizer.normalize(List.of(wire(0, 0, 40, 0), wire(20, 0, 20, 30)), List.of());
        assertEquals(Set.of(wire(0, 0, 20, 0), wire(20, 0, 40, 0), wire(20, 0, 20, 30)), new HashSet<>(normalized));
    }

    @Test
    void crossingWiresStayUncut() {
        List<CircWire> normalized = WireNormalizer.normalize(List.of(wire(0, 20, 40, 20), wire(20, 0, 20, 40)), List.of());
        assertEquals(Set.of(wire(0, 20, 40, 20), wire(20, 0, 20, 40)), new HashSet<>(normalized));
    }

    @Test
    void touchingCollinearWiresOnACrossingWireStayJoinedToIt() {
        List<CircWire> wires = List.of(wire(0, 20, 20, 20), wire(20, 20, 40, 20), wire(20, 0, 20, 40));
        List<GridPoint> probes = probes(wires, List.of());
        Map<String, Integer> before = groups(wires, List.of(), probes);
        assertEquals(before.get("h0,20"), before.get("v20,0"));
        assertEquals(before, groups(WireNormalizer.normalize(wires, List.of()), List.of(), probes));
    }

    @Test
    void normalizationNeverChangesConnectivity() {
        Random random = new Random(7);
        for (int round = 0; round < 600; round++) {
            List<CircWire> wires = new ArrayList<>();
            int count = 1 + random.nextInt(9);
            for (int index = 0; index < count; index++) {
                int x = random.nextInt(7) * 10;
                int y = random.nextInt(7) * 10;
                int length = (1 + random.nextInt(5)) * 10;
                wires.add(random.nextBoolean() ? wire(x, y, x + length, y) : wire(x, y, x, y + length));
            }
            List<GridPoint> ports = new ArrayList<>();
            int portCount = random.nextInt(4);
            for (int index = 0; index < portCount; index++) ports.add(new GridPoint(random.nextInt(8) * 10, random.nextInt(8) * 10));
            List<CircWire> normalized = WireNormalizer.normalize(wires, ports);
            List<GridPoint> probes = probes(wires, ports);
            assertEquals(groups(wires, ports, probes), groups(normalized, ports, probes));
            assertEquals(new HashSet<>(normalized), new HashSet<>(WireNormalizer.normalize(normalized, ports)));
        }
    }

    private static List<GridPoint> probes(List<CircWire> wires, List<GridPoint> ports) {
        Set<GridPoint> probes = new HashSet<>(ports);
        for (CircWire wire : wires) {
            probes.add(wire.from());
            probes.add(wire.to());
        }
        return probes.stream().sorted().toList();
    }

    private static Map<String, Integer> groups(List<CircWire> wires, List<GridPoint> ports, List<GridPoint> ignored) {
        Set<GridPoint> attachable = new HashSet<>(ports);
        for (CircWire wire : wires) {
            attachable.add(wire.from());
            attachable.add(wire.to());
        }
        Map<GridPoint, GridPoint> parent = new HashMap<>();
        for (GridPoint point : attachable) parent.put(point, point);
        for (CircWire wire : wires) {
            for (GridPoint point : attachable) if (WireGeometry.contains(wire, point)) union(parent, wire.from(), point);
        }
        java.util.TreeMap<String, GridPoint> rootOfPiece = new java.util.TreeMap<>();
        for (CircWire wire : wires) {
            GridPoint root = find(parent, wire.from());
            boolean horizontal = WireGeometry.isHorizontal(wire);
            int low = horizontal ? Math.min(wire.from().x(), wire.to().x()) : Math.min(wire.from().y(), wire.to().y());
            int high = horizontal ? Math.max(wire.from().x(), wire.to().x()) : Math.max(wire.from().y(), wire.to().y());
            for (int position = low; position < high; position += 10) {
                String piece = horizontal ? "h" + position + "," + wire.from().y() : "v" + wire.from().x() + "," + position;
                rootOfPiece.put(piece, root);
            }
        }
        for (GridPoint port : ports) {
            for (CircWire wire : wires) if (WireGeometry.contains(wire, port)) rootOfPiece.put("p" + port, find(parent, port));
        }
        Map<String, Integer> labels = new java.util.LinkedHashMap<>();
        Map<GridPoint, Integer> numberOfRoot = new HashMap<>();
        for (Map.Entry<String, GridPoint> piece : rootOfPiece.entrySet()) {
            labels.put(piece.getKey(), numberOfRoot.computeIfAbsent(piece.getValue(), unused -> numberOfRoot.size()));
        }
        return labels;
    }

    private static void union(Map<GridPoint, GridPoint> parent, GridPoint first, GridPoint second) {
        GridPoint firstRoot = find(parent, first);
        GridPoint secondRoot = find(parent, second);
        if (!firstRoot.equals(secondRoot)) parent.put(secondRoot, firstRoot);
    }

    private static GridPoint find(Map<GridPoint, GridPoint> parent, GridPoint point) {
        GridPoint current = point;
        while (!parent.get(current).equals(current)) current = parent.get(current);
        return current;
    }

    private static CircWire wire(int x0, int y0, int x1, int y1) {
        return new CircWire(new GridPoint(x0, y0), new GridPoint(x1, y1));
    }
}
