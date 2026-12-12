package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitLoadException;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LiveCircuit {
    public enum Status {STABLE, OSCILLATING, FAILED}

    private CircuitDefinition definition;
    private CircuitSimulation simulation;
    private final Map<GridPoint, LogicValue> pokedInputs = new HashMap<>();
    private Status status = Status.FAILED;
    private String failure = "";
    private long builtRevision = -1;

    public void rebuildIfNeeded(CircuitDocument document) {
        if (document.revision() == builtRevision && builtRevision >= 0) return;
        builtRevision = document.revision();
        rebuild(document.project(), document.circuitName());
    }

    public void rebuild(CircProject project, String circuitName) {
        try {
            definition = CircuitDefinition.fromProject(project, circuitName);
            simulation = definition.newSimulation();
            for (PinDescriptor pin : definition.inputPins()) {
                LogicValue poked = pokedInputs.get(pin.location());
                if (poked != null && poked.width() == pin.width()) simulation.setInput(pin, poked);
            }
            failure = "";
            propagate();
        } catch (CircuitLoadException | RuntimeException failed) {
            definition = null;
            simulation = null;
            status = Status.FAILED;
            failure = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
        }
    }

    public Status status() {
        return status;
    }

    public String failure() {
        return failure;
    }

    public boolean isRunning() {
        return simulation != null;
    }

    public List<PinDescriptor> inputPins() {
        return definition == null ? List.of() : definition.inputPins();
    }

    public List<PinDescriptor> outputPins() {
        return definition == null ? List.of() : definition.outputPins();
    }

    public PinDescriptor pinAt(GridPoint location) {
        if (definition == null) return null;
        for (PinDescriptor pin : definition.inputPins()) if (pin.location().equals(location)) return pin;
        for (PinDescriptor pin : definition.outputPins()) if (pin.location().equals(location)) return pin;
        return null;
    }

    public LocationReading readLocation(GridPoint point) {
        return simulation == null ? LocationReading.ABSENT : simulation.readLocation(point);
    }

    public LogicValue readPin(PinDescriptor pin) {
        return simulation == null ? LogicValue.unknown(pin.width()) : simulation.readPin(pin);
    }

    public void setInput(PinDescriptor pin, LogicValue value) {
        if (simulation == null || !pin.isInput()) return;
        pokedInputs.put(pin.location(), value);
        simulation.setInput(pin, value);
        propagate();
    }

    public void tick() {
        if (simulation == null) return;
        simulation.advanceOneTick();
        propagate();
    }

    private void propagate() {
        if (simulation == null) return;
        status = simulation.propagate() == CircuitSimulation.PropagationOutcome.STABLE ? Status.STABLE : Status.OSCILLATING;
        if (status == Status.OSCILLATING) simulation.discardPendingChanges();
    }
}
