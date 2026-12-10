package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class WireGeometry {
    private WireGeometry() {
    }

    public static boolean isHorizontal(CircWire wire) {
        return wire.from().y() == wire.to().y();
    }

    public static Box bounds(CircWire wire) {
        return Box.spanning(wire.from().x(), wire.from().y(), wire.to().x(), wire.to().y());
    }

    public static double distance(CircWire wire, double pointX, double pointY) {
        double fromX = wire.from().x();
        double fromY = wire.from().y();
        double toX = wire.to().x();
        double toY = wire.to().y();
        double closestX = Math.max(Math.min(fromX, toX), Math.min(Math.max(fromX, toX), pointX));
        double closestY = Math.max(Math.min(fromY, toY), Math.min(Math.max(fromY, toY), pointY));
        return Math.hypot(pointX - closestX, pointY - closestY);
    }

    public static boolean contains(CircWire wire, GridPoint point) {
        return distance(wire, point.x(), point.y()) == 0;
    }

    public static boolean containsInInterior(CircWire wire, GridPoint point) {
        return contains(wire, point) && !point.equals(wire.from()) && !point.equals(wire.to());
    }

    public static boolean covers(CircWire outer, CircWire inner) {
        return contains(outer, inner.from()) && contains(outer, inner.to());
    }

    /** The grid point of the wire closest to a point, so that a drag pressed beside a wire starts on it. */
    public static GridPoint closestGridPoint(CircWire wire, double pointX, double pointY, int grid) {
        if (isHorizontal(wire)) {
            int along = (int) Math.round(pointX / grid) * grid;
            return new GridPoint(Math.max(Math.min(wire.from().x(), wire.to().x()), Math.min(Math.max(wire.from().x(), wire.to().x()), along)), wire.from().y());
        }
        int along = (int) Math.round(pointY / grid) * grid;
        return new GridPoint(wire.from().x(), Math.max(Math.min(wire.from().y(), wire.to().y()), Math.min(Math.max(wire.from().y(), wire.to().y()), along)));
    }

    /** What is left of a wire once the parts it shares with the cuts, on its own line, are taken away. */
    public static List<CircWire> minus(CircWire wire, Collection<CircWire> cuts) {
        List<CircWire> left = new ArrayList<>(List.of(wire));
        for (CircWire cut : cuts) {
            List<CircWire> next = new ArrayList<>();
            for (CircWire piece : left) next.addAll(minus(piece, cut));
            left = next;
        }
        return left;
    }

    private static List<CircWire> minus(CircWire wire, CircWire cut) {
        boolean horizontal = isHorizontal(wire);
        if (horizontal != isHorizontal(cut)) return List.of(wire);
        int line = horizontal ? wire.from().y() : wire.from().x();
        if (line != (horizontal ? cut.from().y() : cut.from().x())) return List.of(wire);
        int wireLow = horizontal ? Math.min(wire.from().x(), wire.to().x()) : Math.min(wire.from().y(), wire.to().y());
        int wireHigh = horizontal ? Math.max(wire.from().x(), wire.to().x()) : Math.max(wire.from().y(), wire.to().y());
        int cutLow = horizontal ? Math.min(cut.from().x(), cut.to().x()) : Math.min(cut.from().y(), cut.to().y());
        int cutHigh = horizontal ? Math.max(cut.from().x(), cut.to().x()) : Math.max(cut.from().y(), cut.to().y());
        if (cutHigh <= wireLow || cutLow >= wireHigh) return List.of(wire);
        List<CircWire> left = new ArrayList<>();
        if (cutLow > wireLow) left.add(onLine(horizontal, line, wireLow, cutLow));
        if (cutHigh < wireHigh) left.add(onLine(horizontal, line, cutHigh, wireHigh));
        return left;
    }

    private static CircWire onLine(boolean horizontal, int line, int low, int high) {
        return horizontal ? new CircWire(new GridPoint(low, line), new GridPoint(high, line)) : new CircWire(new GridPoint(line, low), new GridPoint(line, high));
    }
}
