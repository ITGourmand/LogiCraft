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
import java.util.TreeMap;
import java.util.TreeSet;

// Logisim's form: collinear touching wires merge, and a wire is cut wherever another wire ends or a port sits on it.
public final class WireNormalizer {
    private WireNormalizer() {
    }

    public static List<CircWire> normalize(Collection<CircWire> wires, Collection<GridPoint> componentPorts) {
        Map<Integer, List<int[]>> horizontalByRow = new TreeMap<>();
        Map<Integer, List<int[]>> verticalByColumn = new TreeMap<>();
        for (CircWire wire : wires) {
            GridPoint from = wire.from();
            GridPoint to = wire.to();
            if (from.equals(to)) continue;
            if (from.y() == to.y()) {
                horizontalByRow.computeIfAbsent(from.y(), ignored -> new ArrayList<>()).add(new int[]{Math.min(from.x(), to.x()), Math.max(from.x(), to.x())});
            } else if (from.x() == to.x()) {
                verticalByColumn.computeIfAbsent(from.x(), ignored -> new ArrayList<>()).add(new int[]{Math.min(from.y(), to.y()), Math.max(from.y(), to.y())});
            }
        }
        Set<GridPoint> horizontalEnds = endpoints(horizontalByRow, true);
        Set<GridPoint> verticalEnds = endpoints(verticalByColumn, false);
        Map<Integer, List<int[]>> mergedRows = mergeIntervals(horizontalByRow);
        Map<Integer, List<int[]>> mergedColumns = mergeIntervals(verticalByColumn);
        Set<GridPoint> ports = new HashSet<>(componentPorts);

        List<CircWire> normalized = new ArrayList<>();
        for (Map.Entry<Integer, List<int[]>> row : mergedRows.entrySet()) {
            int y = row.getKey();
            for (int[] interval : row.getValue()) {
                TreeSet<Integer> cuts = new TreeSet<>();
                for (int x = interval[0] + 1; x < interval[1]; x++) {
                    GridPoint point = new GridPoint(x, y);
                    boolean joinsSomething = ports.contains(point) || verticalEnds.contains(point)
                            || (horizontalEnds.contains(point) && liesOn(point, mergedColumns, false));
                    if (joinsSomething) cuts.add(x);
                }
                addPieces(normalized, cuts, interval, y, true);
            }
        }
        for (Map.Entry<Integer, List<int[]>> column : mergedColumns.entrySet()) {
            int x = column.getKey();
            for (int[] interval : column.getValue()) {
                TreeSet<Integer> cuts = new TreeSet<>();
                for (int y = interval[0] + 1; y < interval[1]; y++) {
                    GridPoint point = new GridPoint(x, y);
                    boolean joinsSomething = ports.contains(point) || horizontalEnds.contains(point)
                            || (verticalEnds.contains(point) && liesOn(point, mergedRows, true));
                    if (joinsSomething) cuts.add(y);
                }
                addPieces(normalized, cuts, interval, x, false);
            }
        }
        return normalized;
    }

    private static void addPieces(List<CircWire> output, TreeSet<Integer> cuts, int[] interval, int line, boolean horizontal) {
        int start = interval[0];
        for (int cut : cuts) {
            output.add(piece(start, cut, line, horizontal));
            start = cut;
        }
        output.add(piece(start, interval[1], line, horizontal));
    }

    private static CircWire piece(int start, int end, int line, boolean horizontal) {
        return horizontal
                ? new CircWire(new GridPoint(start, line), new GridPoint(end, line))
                : new CircWire(new GridPoint(line, start), new GridPoint(line, end));
    }

    private static Set<GridPoint> endpoints(Map<Integer, List<int[]>> intervalsByLine, boolean horizontal) {
        Set<GridPoint> ends = new HashSet<>();
        for (Map.Entry<Integer, List<int[]>> line : intervalsByLine.entrySet()) {
            for (int[] interval : line.getValue()) {
                ends.add(horizontal ? new GridPoint(interval[0], line.getKey()) : new GridPoint(line.getKey(), interval[0]));
                ends.add(horizontal ? new GridPoint(interval[1], line.getKey()) : new GridPoint(line.getKey(), interval[1]));
            }
        }
        return ends;
    }

    private static boolean liesOn(GridPoint point, Map<Integer, List<int[]>> mergedLines, boolean linesAreRows) {
        List<int[]> intervals = mergedLines.get(linesAreRows ? point.y() : point.x());
        if (intervals == null) return false;
        int position = linesAreRows ? point.x() : point.y();
        for (int[] interval : intervals) if (position >= interval[0] && position <= interval[1]) return true;
        return false;
    }

    private static Map<Integer, List<int[]>> mergeIntervals(Map<Integer, List<int[]>> intervalsByLine) {
        Map<Integer, List<int[]>> merged = new TreeMap<>();
        for (Map.Entry<Integer, List<int[]>> line : intervalsByLine.entrySet()) {
            List<int[]> sorted = new ArrayList<>(line.getValue());
            sorted.sort((first, second) -> Integer.compare(first[0], second[0]));
            List<int[]> result = new ArrayList<>();
            for (int[] interval : sorted) {
                int[] last = result.isEmpty() ? null : result.get(result.size() - 1);
                if (last != null && interval[0] <= last[1]) last[1] = Math.max(last[1], interval[1]);
                else result.add(new int[]{interval[0], interval[1]});
            }
            merged.put(line.getKey(), result);
        }
        return merged;
    }

    public static Map<GridPoint, Integer> endpointCounts(Collection<CircWire> wires) {
        Map<GridPoint, Integer> counts = new HashMap<>();
        for (CircWire wire : wires) {
            counts.merge(wire.from(), 1, Integer::sum);
            counts.merge(wire.to(), 1, Integer::sum);
        }
        return counts;
    }
}
