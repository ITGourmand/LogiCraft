package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;

import java.util.List;
import java.util.Optional;

public final class CircuitDefinition {
    private final String circuitName;
    private final CompiledNetwork network;

    private CircuitDefinition(String circuitName, CompiledNetwork network) {
        this.circuitName = circuitName;
        this.network = network;
    }

    public static CircuitDefinition load(String circXml) throws CircuitLoadException {
        return load(circXml, null);
    }

    public static CircuitDefinition load(String circXml, String circuitNameOrNull) throws CircuitLoadException {
        CircProject project;
        try {
            project = CircFileReader.read(circXml);
        } catch (CircFormatException badFormat) {
            throw new CircuitLoadException(badFormat.getMessage());
        }
        return fromProject(project, circuitNameOrNull);
    }

    public static CircuitDefinition fromProject(CircProject project, String circuitNameOrNull) throws CircuitLoadException {
        CircCircuit top;
        if (circuitNameOrNull == null) {
            if (project.circuits().isEmpty()) throw new CircuitLoadException("The file contains no circuit");
            top = project.mainCircuit();
        } else {
            Optional<CircCircuit> named = project.findCircuit(circuitNameOrNull);
            top = named.orElseThrow(() -> new CircuitLoadException("No circuit named '" + circuitNameOrNull + "' in the file"));
        }
        return new CircuitDefinition(top.name(), NetworkBuilder.build(project, top));
    }

    public String circuitName() {
        return circuitName;
    }

    public List<PinDescriptor> inputPins() {
        return network.inputPins;
    }

    public List<PinDescriptor> outputPins() {
        return network.outputPins;
    }

    public Optional<PinDescriptor> findPin(String name) {
        for (PinDescriptor pin : network.inputPins) if (pin.name().equals(name)) return Optional.of(pin);
        for (PinDescriptor pin : network.outputPins) if (pin.name().equals(name)) return Optional.of(pin);
        return Optional.empty();
    }

    public java.util.Set<io.github.itgourmand.logicraft.engine.geometry.GridPoint> rootLocations() {
        return network.rootNetByLocation.keySet();
    }

    public int elementCount() {
        return network.elementCount;
    }

    public CircuitSimulation newSimulation() {
        return new CircuitSimulation(network);
    }
}
