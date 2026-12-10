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

    private record DefaultShape(GridPoint anchor, int width, int height) {
    }

    private SubcircuitPortLayout() {
    }

    public static List<PlacedPort> portsFor(List<ChildPin> childPins, CircAppearance customAppearance, Facing instanceFacing) {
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
            anchor = buildDefault(childPins, unrotated).anchor();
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

    public static Body defaultBody(List<ChildPin> childPins, CircAppearance customAppearance, Facing instanceFacing) {
        if (customAppearance != null) return null;
        DefaultShape shape = buildDefault(childPins, new ArrayList<>());
        GridPoint first = new GridPoint(-shape.anchor().x(), -shape.anchor().y()).rotate(Facing.EAST, instanceFacing);
        GridPoint second = new GridPoint(shape.width() - shape.anchor().x(), shape.height() - shape.anchor().y()).rotate(Facing.EAST, instanceFacing);
        int x = Math.min(first.x(), second.x());
        int y = Math.min(first.y(), second.y());
        return new Body(x, y, Math.abs(second.x() - first.x()), Math.abs(second.y() - first.y()));
    }

    private static DefaultShape buildDefault(List<ChildPin> childPins, List<PlacedPort> output) {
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

        GridPoint anchor;
        if (eastCount > 0) anchor = new GridPoint(width, eastOffset);
        else if (northCount > 0) anchor = new GridPoint(northOffset, 0);
        else if (westCount > 0) anchor = new GridPoint(0, westOffset);
        else if (southCount > 0) anchor = new GridPoint(southOffset, height);
        else anchor = GridPoint.ORIGIN;

        place(output, edges.get(Facing.WEST), 0, westOffset, 0, 10);
        place(output, edges.get(Facing.EAST), width, eastOffset, 0, 10);
        place(output, edges.get(Facing.NORTH), northOffset, 0, 10, 0);
        place(output, edges.get(Facing.SOUTH), southOffset, height, 10, 0);
        return new DefaultShape(anchor, width, height);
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
