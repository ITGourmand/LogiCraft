package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

public record PinDescriptor(String name, int width, boolean isInput, GridPoint location, int elementIndex) {
}
