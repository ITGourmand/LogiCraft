package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

/**
 * The output of a compact gate with an even number of inputs. Its tip lies between two grid points, where no wire can
 * end, so the gate gives its output on both of them and draws the way from its tip to the ones that are used.
 */
public record TwoPointOutput(GridPoint first, GridPoint second) {
    public GridPoint tip() {
        return new GridPoint((first.x() + second.x()) / 2, (first.y() + second.y()) / 2);
    }

    public GridPoint other(GridPoint point) {
        return point.equals(first) ? second : first;
    }

    /** Of the two points the one that is nearer to the target, and the preferred one when both are as far. */
    public GridPoint nearerTo(double x, double y, GridPoint preferred) {
        GridPoint other = other(preferred);
        return squaredDistance(other, x, y) < squaredDistance(preferred, x, y) ? other : preferred;
    }

    private static double squaredDistance(GridPoint point, double x, double y) {
        return (point.x() - x) * (point.x() - x) + (point.y() - y) * (point.y() - y);
    }
}
