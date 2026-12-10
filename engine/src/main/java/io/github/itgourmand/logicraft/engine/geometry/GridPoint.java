package io.github.itgourmand.logicraft.engine.geometry;

public record GridPoint(int x, int y) implements Comparable<GridPoint> {
    public static final GridPoint ORIGIN = new GridPoint(0, 0);

    public GridPoint plus(GridPoint offset) {
        return new GridPoint(x + offset.x, y + offset.y);
    }

    public GridPoint minus(GridPoint other) {
        return new GridPoint(x - other.x, y - other.y);
    }

    public GridPoint translate(Facing direction, int distance) {
        return translate(direction, distance, 0);
    }

    public GridPoint translate(Facing direction, int distance, int right) {
        if (distance == 0 && right == 0) return this;
        return switch (direction) {
            case EAST -> new GridPoint(x + distance, y + right);
            case WEST -> new GridPoint(x - distance, y - right);
            case SOUTH -> new GridPoint(x - right, y + distance);
            case NORTH -> new GridPoint(x + right, y - distance);
        };
    }

    public GridPoint rotate(Facing from, Facing to) {
        int degrees = Math.floorMod(to.degrees() - from.degrees(), 360);
        return switch (degrees) {
            case 90 -> new GridPoint(y, -x);
            case 180 -> new GridPoint(-x, -y);
            case 270 -> new GridPoint(-y, x);
            default -> this;
        };
    }

    public static GridPoint parse(String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("(") || !trimmed.endsWith(")")) {
            throw new IllegalArgumentException("Bad location: " + text);
        }
        String[] parts = trimmed.substring(1, trimmed.length() - 1).split(",");
        if (parts.length != 2) throw new IllegalArgumentException("Bad location: " + text);
        return new GridPoint(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()));
    }

    @Override
    public int compareTo(GridPoint other) {
        if (x != other.x) return Integer.compare(x, other.x);
        return Integer.compare(y, other.y);
    }

    @Override
    public String toString() {
        return "(" + x + "," + y + ")";
    }
}
