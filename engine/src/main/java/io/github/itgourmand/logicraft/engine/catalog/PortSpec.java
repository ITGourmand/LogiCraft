package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

public record PortSpec(GridPoint offset, int width) {
    public static final int FLEXIBLE_WIDTH = 0;

    public static PortSpec at(int offsetX, int offsetY, int width) {
        return new PortSpec(new GridPoint(offsetX, offsetY), width);
    }

    public static PortSpec at(GridPoint offset, int width) {
        return new PortSpec(offset, width);
    }

    public boolean hasFixedWidth() {
        return width != FLEXIBLE_WIDTH;
    }
}
