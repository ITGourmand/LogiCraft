package io.github.itgourmand.logicraft.engine.circ;

import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public record CircProject(
        LogisimVersion sourceVersion,
        List<CircCircuit> circuits,
        String mainCircuitName,
        Map<String, String> options) {
    /** The library of the components Logisim does not have. A file that uses one no longer opens whole in Logisim. */
    public static final String LOGICRAFT_LIBRARY = "#LogiCraft";

    public Optional<CircCircuit> findCircuit(String name) {
        for (CircCircuit circuit : circuits) {
            if (circuit.name().equals(name)) return Optional.of(circuit);
        }
        return Optional.empty();
    }

    public CircCircuit mainCircuit() {
        if (mainCircuitName != null) {
            Optional<CircCircuit> declared = findCircuit(mainCircuitName);
            if (declared.isPresent()) return declared.get();
        }
        if (circuits.isEmpty()) throw new IllegalStateException("The project contains no circuit");
        return circuits.get(0);
    }

    public record CircCircuit(String name, List<CircComponent> components, List<CircWire> wires, CircAppearance customAppearance) {
    }

    public record CircComponent(String libraryDescriptor, String name, GridPoint location, Map<String, String> attributes) {
        public CircComponent {
            attributes = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(attributes));
        }

        public boolean isLocalSubcircuit() {
            return libraryDescriptor == null;
        }

        public String describe() {
            return name + location;
        }
    }

    public record CircWire(GridPoint from, GridPoint to) {
    }

    public record CircAppearance(GridPoint anchor, Facing anchorFacing, List<CircAppearancePort> ports) {
    }

    public record CircAppearancePort(GridPoint location, GridPoint pinLocation) {
    }
}
