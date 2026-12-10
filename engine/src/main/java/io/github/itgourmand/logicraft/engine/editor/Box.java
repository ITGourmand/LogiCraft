package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

public record Box(int x, int y, int width, int height) {
    public static Box spanning(int x0, int y0, int x1, int y1) {
        return new Box(Math.min(x0, x1), Math.min(y0, y1), Math.abs(x1 - x0), Math.abs(y1 - y0));
    }

    public int right() {
        return x + width;
    }

    public int bottom() {
        return y + height;
    }

    public int centerX() {
        return x + width / 2;
    }

    public int centerY() {
        return y + height / 2;
    }

    public boolean contains(int pointX, int pointY, int margin) {
        return pointX >= x - margin && pointX <= right() + margin && pointY >= y - margin && pointY <= bottom() + margin;
    }

    public boolean contains(GridPoint point, int margin) {
        return contains(point.x(), point.y(), margin);
    }

    public boolean containsBox(Box other) {
        return other.x >= x && other.y >= y && other.right() <= right() && other.bottom() <= bottom();
    }

    public boolean intersects(Box other) {
        return other.x <= right() && other.right() >= x && other.y <= bottom() && other.bottom() >= y;
    }

    public Box translate(int deltaX, int deltaY) {
        return new Box(x + deltaX, y + deltaY, width, height);
    }

    public Box translate(GridPoint offset) {
        return translate(offset.x(), offset.y());
    }

    public Box expand(int margin) {
        return new Box(x - margin, y - margin, width + 2 * margin, height + 2 * margin);
    }

    public Box union(Box other) {
        int left = Math.min(x, other.x);
        int top = Math.min(y, other.y);
        return new Box(left, top, Math.max(right(), other.right()) - left, Math.max(bottom(), other.bottom()) - top);
    }

    public Box include(GridPoint point) {
        return union(new Box(point.x(), point.y(), 0, 0));
    }

    public Box rotate(Facing from, Facing to) {
        GridPoint first = new GridPoint(x, y).rotate(from, to);
        GridPoint second = new GridPoint(right(), bottom()).rotate(from, to);
        return spanning(first.x(), first.y(), second.x(), second.y());
    }
}
