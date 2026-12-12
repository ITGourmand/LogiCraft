package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record ComponentKind(
        String id,
        Category category,
        String libraryDescriptor,
        String logisimName,
        Shape shape,
        String symbol,
        Map<String, String> defaultAttributes,
        List<AttributeSpec> editableAttributes) {
    public enum Category {WIRING, GATES, PLEXERS, ARITHMETIC, MEMORY, INPUT_OUTPUT}

    public enum Shape {
        PIN, CONSTANT, CLOCK, DELAY, PROBE, TUNNEL, SPLITTER, PULL_RESISTOR, POWER, GROUND, BIT_EXTENDER,
        GATE, NOT_GATE, BUFFER, CONTROLLED_BUFFER,
        MULTIPLEXER, DEMULTIPLEXER, DECODER,
        BOX, FLIP_FLOP, LED, HEX_DIGIT, SEVEN_SEGMENT, BUTTON, TEXT, SUBCIRCUIT, UNKNOWN
    }

    public String translationKey() {
        return "logicraft.component." + id;
    }

    public CircComponent create(GridPoint location, Map<String, String> overrides) {
        Map<String, String> attributes = new LinkedHashMap<>(defaultAttributes);
        attributes.putAll(overrides);
        return new CircComponent(libraryDescriptor, logisimName, location, attributes);
    }

    public Optional<AttributeSpec> attribute(String name) {
        for (AttributeSpec spec : editableAttributes) if (spec.name().equals(name)) return Optional.of(spec);
        return Optional.empty();
    }

    public boolean isPin() {
        return shape == Shape.PIN;
    }
}
