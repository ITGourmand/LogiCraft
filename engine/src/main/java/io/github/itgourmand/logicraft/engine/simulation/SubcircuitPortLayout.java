package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircAppearance;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircAppearancePort;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class SubcircuitPortLayout {
    public record ChildPin(GridPoint location, Facing facing) {
    }

    public record PlacedPort(GridPoint offset, GridPoint childPinLocation) {
    }

    public record Body(int x, int y, int width, int height) {
    }

    private record Shape(GridPoint anchor, int width, int height, int inset) {
    }

    /** The lengths a module can be given instead of Logisim's layout; Logisim, which does not know the attribute, keeps its own. */
    public static final List<Integer> COMPACT_LENGTHS = List.of(20, 30, 40);
    /** Inset of a compact body across its rows, so that modules laid one against the other stay apart. */
    private static final int COMPACT_INSET = 2;

    private SubcircuitPortLayout() {
    }

    /** The length chosen by the "size" attribute of an instance, or 0 for Logisim's layout. */
    public static int compactLength(String sizeAttribute) {
        if (sizeAttribute == null) return 0;
        for (int length : COMPACT_LENGTHS) if (String.valueOf(length).equals(sizeAttribute.trim())) return length;
        return 0;
    }

    public static List<PlacedPort> portsFor(List<ChildPin> childPins, CircAppearance customAppearance, Facing instanceFacing, int compactLength) {
        GridPoint anchor;
        Facing appearanceFacing;
        List<PlacedPort> unrotated = new ArrayList<>();
        if (customAppearance != null) {
            anchor = customAppearance.anchor();
            appearanceFacing = customAppearance.anchorFacing();
            for (CircAppearancePort port : customAppearance.ports()) {
                boolean pinExists = childPins.stream().anyMatch(pin -> pin.location().equals(port.pinLocation()));
                if (pinExists) unrotated.add(new PlacedPort(port.location(), port.pinLocation()));
            }
        } else {
            appearanceFacing = Facing.EAST;
            anchor = buildShape(childPins, unrotated, compactLength).anchor();
        }
        TreeMap<GridPoint, GridPoint> sortedByOffset = new TreeMap<>();
        for (PlacedPort port : unrotated) {
            GridPoint offset = anchor == null ? port.offset() : port.offset().minus(anchor);
            if (instanceFacing != appearanceFacing) offset = offset.rotate(appearanceFacing, instanceFacing);
            sortedByOffset.put(offset, port.childPinLocation());
        }
        List<PlacedPort> placed = new ArrayList<>(sortedByOffset.size());
        for (Map.Entry<GridPoint, GridPoint> entry : sortedByOffset.entrySet()) {
            placed.add(new PlacedPort(entry.getKey(), entry.getValue()));
        }
        return placed;
    }

    public static Body defaultBody(List<ChildPin> childPins, CircAppearance customAppearance, Facing instanceFacing, int compactLength) {
        if (customAppearance != null) return null;
        Shape shape = buildShape(childPins, new ArrayList<>(), compactLength);
        GridPoint first = new GridPoint(-shape.anchor().x(), shape.inset() - shape.anchor().y()).rotate(Facing.EAST, instanceFacing);
        GridPoint second = new GridPoint(shape.width() - shape.anchor().x(), shape.height() - shape.inset() - shape.anchor().y()).rotate(Facing.EAST, instanceFacing);
        int x = Math.min(first.x(), second.x());
        int y = Math.min(first.y(), second.y());
        return new Body(x, y, Math.abs(second.x() - first.x()), Math.abs(second.y() - first.y()));
    }

    private static Shape buildShape(List<ChildPin> childPins, List<PlacedPort> output, int compactLength) {
        Map<Facing, List<ChildPin>> edges = new EnumMap<>(Facing.class);
        for (Facing edge : Facing.values()) edges.put(edge, new ArrayList<>());
        for (ChildPin pin : childPins) edges.get(pin.facing().reverse()).add(pin);
        for (Map.Entry<Facing, List<ChildPin>> entry : edges.entrySet()) {
            boolean horizontalEdge = entry.getKey() == Facing.NORTH || entry.getKey() == Facing.SOUTH;
            Comparator<ChildPin> order = horizontalEdge
                    ? Comparator.<ChildPin>comparingInt(pin -> pin.location().x()).thenComparing(ChildPin::location)
                    : Comparator.<ChildPin>comparingInt(pin -> pin.location().y()).thenComparing(ChildPin::location);
            entry.getValue().sort(order);
        }
        return compactLength > 0 ? buildCompact(edges, output, compactLength) : buildDefault(edges, output);
    }

    // Logisim's DefaultAppearance: at least 30 across, the pins of the shorter edges kept away from the corners.
    private static Shape buildDefault(Map<Facing, List<ChildPin>> edges, List<PlacedPort> output) {
        int northCount = edges.get(Facing.NORTH).size();
        int southCount = edges.get(Facing.SOUTH).size();
        int eastCount = edges.get(Facing.EAST).size();
        int westCount = edges.get(Facing.WEST).size();
        int maximumVertical = Math.max(northCount, southCount);
        int maximumHorizontal = Math.max(eastCount, westCount);
        int northOffset = edgeOffset(northCount, southCount, maximumHorizontal);
        int southOffset = edgeOffset(southCount, northCount, maximumHorizontal);
        int eastOffset = edgeOffset(eastCount, westCount, maximumVertical);
        int westOffset = edgeOffset(westCount, eastCount, maximumVertical);
        int width = dimension(maximumVertical, maximumHorizontal);
        int height = dimension(maximumHorizontal, maximumVertical);
        return placeAll(edges, output, width, height, westOffset, eastOffset, northOffset, southOffset, 0);
    }

    // Chosen length, pins of the east and west edges on following grid points, the box no larger than its rows.
    private static Shape buildCompact(Map<Facing, List<ChildPin>> edges, List<PlacedPort> output, int length) {
        int westCount = edges.get(Facing.WEST).size();
        int eastCount = edges.get(Facing.EAST).size();
        int northCount = edges.get(Facing.NORTH).size();
        int southCount = edges.get(Facing.SOUTH).size();
        int rows = Math.max(westCount, eastCount);
        int columns = Math.max(northCount, southCount);
        int width = columns == 0 ? length : Math.max(length, 10 * (columns + 1));
        int height = columns == 0 ? Math.max(10 * rows, 20) : Math.max(10 * rows + 10, 20);
        int firstRow = (height - 10 * (rows - 1)) / 2;
        return placeAll(edges, output, width, height,
                firstRow + 10 * ((rows - westCount) / 2), firstRow + 10 * ((rows - eastCount) / 2),
                firstColumn(width, northCount), firstColumn(width, southCount),
                columns == 0 ? COMPACT_INSET : 0);
    }

    private static int firstColumn(int width, int count) {
        return 10 * ((width / 10 - (count - 1)) / 2);
    }

    // Logisim anchors the instance on the first pin of the east edge, else of the north, west then south edge.
    private static Shape placeAll(Map<Facing, List<ChildPin>> edges, List<PlacedPort> output, int width, int height,
                                  int westOffset, int eastOffset, int northOffset, int southOffset, int inset) {
        GridPoint anchor;
        if (!edges.get(Facing.EAST).isEmpty()) anchor = new GridPoint(width, eastOffset);
        else if (!edges.get(Facing.NORTH).isEmpty()) anchor = new GridPoint(northOffset, 0);
        else if (!edges.get(Facing.WEST).isEmpty()) anchor = new GridPoint(0, westOffset);
        else if (!edges.get(Facing.SOUTH).isEmpty()) anchor = new GridPoint(southOffset, height);
        else anchor = GridPoint.ORIGIN;

        place(output, edges.get(Facing.WEST), 0, westOffset, 0, 10);
        place(output, edges.get(Facing.EAST), width, eastOffset, 0, 10);
        place(output, edges.get(Facing.NORTH), northOffset, 0, 10, 0);
        place(output, edges.get(Facing.SOUTH), southOffset, height, 10, 0);
        return new Shape(anchor, width, height, inset);
    }

    private static void place(List<PlacedPort> output, List<ChildPin> pins, int x, int y, int stepX, int stepY) {
        int currentX = x;
        int currentY = y;
        for (ChildPin pin : pins) {
            output.add(new PlacedPort(new GridPoint(currentX, currentY), pin.location()));
            currentX += stepX;
            currentY += stepY;
        }
    }

    private static int dimension(int maximumThis, int maximumOthers) {
        if (maximumThis < 3) return 30;
        if (maximumOthers == 0) return 10 * maximumThis;
        return 10 * maximumThis + 10;
    }

    private static int edgeOffset(int facingCount, int oppositeCount, int maximumOthers) {
        int maximumThis = Math.max(facingCount, oppositeCount);
        int maximumOffset = switch (maximumThis) {
            case 0, 1 -> maximumOthers == 0 ? 15 : 10;
            case 2 -> 10;
            default -> maximumOthers == 0 ? 5 : 10;
        };
        return maximumOffset + 10 * ((maximumThis - facingCount) / 2);
    }
}
