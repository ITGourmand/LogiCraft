package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// A node is a port, a junction of three or more wires or a dead end; a run is the chain of wires between two nodes.
final class WireGraph {
    record Run(List<CircWire> wires, List<GridPoint> points) {
        GridPoint start() {
            return points.get(0);
        }

        GridPoint end() {
            return points.get(points.size() - 1);
        }
    }

    private final Map<GridPoint, List<CircWire>> wiresAt = new HashMap<>();
    private final Set<GridPoint> ports;
    private final Map<CircWire, Integer> networkOfWire = new HashMap<>();
    private final List<Set<CircWire>> networks = new ArrayList<>();

    WireGraph(Collection<CircWire> wires, Set<GridPoint> ports) {
        this.ports = ports;
        for (CircWire wire : wires) {
            wiresAt.computeIfAbsent(wire.from(), ignored -> new ArrayList<>()).add(wire);
            wiresAt.computeIfAbsent(wire.to(), ignored -> new ArrayList<>()).add(wire);
        }
        for (CircWire wire : wires) {
            if (networkOfWire.containsKey(wire)) continue;
            Set<CircWire> network = new HashSet<>();
            List<CircWire> pending = new ArrayList<>(List.of(wire));
            int index = networks.size();
            while (!pending.isEmpty()) {
                CircWire next = pending.remove(pending.size() - 1);
                if (networkOfWire.putIfAbsent(next, index) != null) continue;
                network.add(next);
                for (GridPoint end : new GridPoint[]{next.from(), next.to()}) {
                    for (CircWire touching : wiresAt(end)) if (!networkOfWire.containsKey(touching)) pending.add(touching);
                }
            }
            networks.add(network);
        }
    }

    List<CircWire> wiresAt(GridPoint point) {
        return wiresAt.getOrDefault(point, List.of());
    }

    int degree(GridPoint point) {
        return wiresAt(point).size();
    }

    boolean isNode(GridPoint point) {
        return ports.contains(point) || degree(point) != 2;
    }

    boolean isDeadEnd(GridPoint point) {
        return degree(point) == 1 && !ports.contains(point);
    }

    int networkOf(CircWire wire) {
        return networkOfWire.getOrDefault(wire, -1);
    }

    int networkAt(GridPoint point) {
        List<CircWire> touching = wiresAt(point);
        return touching.isEmpty() ? -1 : networkOf(touching.get(0));
    }

    List<Set<CircWire>> networks() {
        return networks;
    }

    Run follow(GridPoint start, CircWire first, Set<GridPoint> stops) {
        List<CircWire> wires = new ArrayList<>();
        List<GridPoint> points = new ArrayList<>(List.of(start));
        Set<CircWire> seen = new HashSet<>();
        GridPoint at = start;
        CircWire wire = first;
        while (true) {
            wires.add(wire);
            seen.add(wire);
            GridPoint next = wire.from().equals(at) ? wire.to() : wire.from();
            points.add(next);
            if (next.equals(start) || stops.contains(next) || isNode(next)) break;
            CircWire continuing = null;
            for (CircWire candidate : wiresAt(next)) if (!candidate.equals(wire)) continuing = candidate;
            if (continuing == null || seen.contains(continuing)) break;
            at = next;
            wire = continuing;
        }
        return new Run(wires, points);
    }

    /** Where a path drawn from a point stops running over the wires that lead away from that point. */
    GridPoint leavesRunAt(List<GridPoint> path) {
        GridPoint start = path.get(0);
        GridPoint farthest = start;
        int farthestDistance = 0;
        for (CircWire first : wiresAt(start)) {
            List<GridPoint> run = follow(start, first, Set.of()).points();
            GridPoint at = start;
            int distance = 0;
            int pathIndex = 0;
            int runIndex = 0;
            while (pathIndex + 1 < path.size() && runIndex + 1 < run.size()) {
                GridPoint pathNext = path.get(pathIndex + 1);
                GridPoint runNext = run.get(runIndex + 1);
                if (!sameDirection(at, pathNext, runNext)) break;
                int step = Math.min(manhattan(at, pathNext), manhattan(at, runNext));
                at = towards(at, pathNext, step);
                distance += step;
                if (at.equals(pathNext)) pathIndex++;
                if (at.equals(runNext)) runIndex++;
            }
            if (distance > farthestDistance) {
                farthest = at;
                farthestDistance = distance;
            }
        }
        return farthest;
    }

    private static boolean sameDirection(GridPoint from, GridPoint first, GridPoint second) {
        int firstX = Integer.signum(first.x() - from.x());
        int firstY = Integer.signum(first.y() - from.y());
        return (firstX != 0 || firstY != 0) && firstX == Integer.signum(second.x() - from.x()) && firstY == Integer.signum(second.y() - from.y());
    }

    private static int manhattan(GridPoint from, GridPoint to) {
        return Math.abs(to.x() - from.x()) + Math.abs(to.y() - from.y());
    }

    private static GridPoint towards(GridPoint from, GridPoint to, int step) {
        return new GridPoint(from.x() + Integer.signum(to.x() - from.x()) * step, from.y() + Integer.signum(to.y() - from.y()) * step);
    }

    private static boolean overshoots(GridPoint from, GridPoint to, GridPoint end) {
        if (from.y() == to.y() && end.y() == to.y()) return Integer.signum(end.x() - to.x()) == Integer.signum(to.x() - from.x());
        if (from.x() == to.x() && end.x() == to.x()) return Integer.signum(end.y() - to.y()) == Integer.signum(to.y() - from.y());
        return false;
    }

    List<CircWire> stretchAlongRun(GridPoint start, GridPoint end) {
        List<CircWire> best = List.of();
        int bestLength = Integer.MAX_VALUE;
        if (start.equals(end)) return best;
        for (CircWire first : wiresAt(start)) {
            Run run = follow(start, first, Set.of());
            List<CircWire> pieces = new ArrayList<>();
            int length = 0;
            for (int index = 0; index < run.wires().size(); index++) {
                CircWire wire = run.wires().get(index);
                GridPoint from = run.points().get(index);
                GridPoint to = run.points().get(index + 1);
                if (WireGeometry.contains(wire, end)) {
                    if (!end.equals(from)) {
                        pieces.add(new CircWire(from, end));
                        length += Math.abs(end.x() - from.x()) + Math.abs(end.y() - from.y());
                    }
                    if (length < bestLength && !pieces.isEmpty()) {
                        best = pieces;
                        bestLength = length;
                    }
                    break;
                }
                pieces.add(wire);
                length += Math.abs(to.x() - from.x()) + Math.abs(to.y() - from.y());
                boolean last = index == run.wires().size() - 1;
                if (last && overshoots(from, to, end) && degree(to) <= 2) {
                    int overshoot = Math.abs(end.x() - to.x()) + Math.abs(end.y() - to.y());
                    if (length + overshoot < bestLength) {
                        best = pieces;
                        bestLength = length + overshoot;
                    }
                }
            }
        }
        return best;
    }
}
