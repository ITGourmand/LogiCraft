package io.github.itgourmand.logicraft.engine.geometry;

public enum Facing {
    EAST("east", 0),
    NORTH("north", 90),
    WEST("west", 180),
    SOUTH("south", 270);

    private final String logisimName;
    private final int degrees;

    Facing(String logisimName, int degrees) {
        this.logisimName = logisimName;
        this.degrees = degrees;
    }

    public String logisimName() {
        return logisimName;
    }

    public int degrees() {
        return degrees;
    }

    public Facing reverse() {
        return switch (this) {
            case EAST -> WEST;
            case WEST -> EAST;
            case NORTH -> SOUTH;
            case SOUTH -> NORTH;
        };
    }

    public static Facing parse(String text) {
        String trimmed = text.trim();
        for (Facing facing : values()) {
            if (facing.logisimName.equals(trimmed)) return facing;
        }
        throw new IllegalArgumentException("Unknown facing: " + text);
    }
}
