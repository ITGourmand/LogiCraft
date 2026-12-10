package io.github.itgourmand.logicraft.project;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.block.PortBlockEntity;
import io.github.itgourmand.logicraft.block.PortMode;
import io.github.itgourmand.logicraft.circuit.RedstoneEncoding;
import io.github.itgourmand.logicraft.component.PortLink;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.CoreStatus;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import io.github.itgourmand.logicraft.engine.project.ProjectStore;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitLoadException;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ProjectRuntime {
    private static final int MAXIMUM_LIVE_LOCATIONS_SENT = 20_000;

    private final UUID id;
    private String hash = "";
    private int moduleCount;
    private CircuitDefinition definition;
    private CircuitSimulation simulation;
    private final Map<String, PinDescriptor> pinsByName = new LinkedHashMap<>();
    private CoreStatus status = CoreStatus.EMPTY;
    private String failure = "";
    private long steps;
    private final Map<PortBlockEntity, Long> lastTickByLoadedPort = new IdentityHashMap<>();
    private final Map<String, Integer> strongestSignalByPin = new HashMap<>();
    long lastUsedTick;

    ProjectRuntime(UUID id) {
        this.id = id;
    }

    void load(ProjectStore store) {
        definition = null;
        simulation = null;
        pinsByName.clear();
        failure = "";
        try {
            Map<String, String> modules = store.readModules(id);
            hash = ProjectFiles.hash(modules);
            moduleCount = modules.size();
            ProjectFiles.Loaded loaded = ProjectFiles.assemble(modules);
            String loop = ProjectFiles.findLoop(ProjectFiles.dependencies(loaded.project()));
            if (loop != null) throw new CircuitLoadException("Module " + loop + " uses itself");
            definition = CircuitDefinition.fromProject(loaded.project(), ProjectFiles.MAIN);
            simulation = definition.newSimulation();
            for (PinDescriptor pin : definition.inputPins()) pinsByName.put(pin.name(), pin);
            for (PinDescriptor pin : definition.outputPins()) pinsByName.put(pin.name(), pin);
            status = definition.elementCount() == 0 ? CoreStatus.EMPTY : CoreStatus.RUNNING;
        } catch (ProjectStore.ProjectException unreadable) {
            fail(unreadable.argument().isEmpty() ? unreadable.messageKey() : unreadable.argument());
        } catch (CircFormatException | CircuitLoadException broken) {
            fail(String.valueOf(broken.getMessage()));
        } catch (RuntimeException unexpected) {
            fail(unexpected.toString());
            LogiCraft.LOG.error("Project {} cannot be loaded", id, unexpected);
        }
    }

    private void fail(String message) {
        definition = null;
        simulation = null;
        pinsByName.clear();
        failure = message;
        status = CoreStatus.FAILED;
        LogiCraft.LOG.warn("Project {} does not run: {}", id, message);
    }

    public UUID id() {
        return id;
    }

    public String hash() {
        return hash;
    }

    public int moduleCount() {
        return moduleCount;
    }

    public CoreStatus status() {
        return status;
    }

    public String failure() {
        return failure;
    }

    public boolean isLoaded() {
        return definition != null;
    }

    public PinDescriptor pin(String name) {
        return pinsByName.get(name);
    }

    public List<EditorMessages.PinChoice> pinChoices() {
        List<EditorMessages.PinChoice> choices = new ArrayList<>(pinsByName.size());
        for (PinDescriptor pin : pinsByName.values()) choices.add(new EditorMessages.PinChoice(pin.name(), pin.isInput(), pin.width()));
        return choices;
    }

    public int portCount() {
        return lastTickByLoadedPort.size();
    }

    boolean hasPorts() {
        return !lastTickByLoadedPort.isEmpty();
    }

    public static PortMode modeOf(PinDescriptor pin) {
        return pin.isInput() ? PortMode.INPUT : PortMode.OUTPUT;
    }

    void attach(PortBlockEntity port, long tick) {
        lastTickByLoadedPort.put(port, tick);
        PortLink link = port.link().orElse(null);
        if (link == null) {
            port.showBlank();
        } else if (!link.hasPin()) {
            port.showDisconnected();
        } else if (definition != null && !pinsByName.containsKey(link.pinName())) {
            port.setLink(link.withoutPin());
        }
    }

    void detach(PortBlockEntity port) {
        lastTickByLoadedPort.remove(port);
    }

    void step(long tick, int clockTicksPerStep) {
        steps++;
        strongestSignalByPin.clear();
        Iterator<Map.Entry<PortBlockEntity, Long>> entries = lastTickByLoadedPort.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<PortBlockEntity, Long> entry = entries.next();
            PortBlockEntity port = entry.getKey();
            if (port.isRemoved() || entry.getValue() < tick - 1 || !(port.getLevel() instanceof ServerLevel level)) {
                entries.remove();
                continue;
            }
            PinDescriptor pin = pinOf(port);
            if (pin != null && pin.isInput()) strongestSignalByPin.merge(pin.name(), port.readSignal(level), Math::max);
        }
        if (simulation != null) {
            for (PinDescriptor pin : simulation.inputPins()) {
                simulation.setInput(pin, RedstoneEncoding.signalToLogic(strongestSignalByPin.getOrDefault(pin.name(), 0), pin.width()));
            }
            CircuitSimulation.PropagationOutcome outcome = simulation.propagate();
            for (int clock = 0; clock < clockTicksPerStep && outcome == CircuitSimulation.PropagationOutcome.STABLE; clock++) {
                simulation.tickClocks();
                outcome = simulation.propagate();
            }
            if (status != CoreStatus.EMPTY) status = outcome == CircuitSimulation.PropagationOutcome.STABLE ? CoreStatus.RUNNING : CoreStatus.OSCILLATING;
        }
        for (PortBlockEntity port : lastTickByLoadedPort.keySet()) {
            PortLink link = port.link().orElse(null);
            if (link == null || !link.hasPin()) continue;
            PinDescriptor pin = pinsByName.get(link.pinName());
            if (pin == null) {
                port.showDisconnected();
            } else if (pin.isInput()) {
                port.showConnected(PortMode.INPUT, strongestSignalByPin.getOrDefault(pin.name(), 0));
            } else {
                port.showConnected(PortMode.OUTPUT, simulation == null ? 0 : RedstoneEncoding.logicToSignal(simulation.readPin(pin), pin.width()));
            }
        }
    }

    private PinDescriptor pinOf(PortBlockEntity port) {
        PortLink link = port.link().orElse(null);
        return link == null || !link.hasPin() ? null : pinsByName.get(link.pinName());
    }

    public EditorMessages.LiveSnapshot liveSnapshot() {
        Map<GridPoint, LocationReading> readings = new HashMap<>();
        if (simulation != null) {
            for (GridPoint location : definition.rootLocations()) {
                if (readings.size() >= MAXIMUM_LIVE_LOCATIONS_SENT) break;
                readings.put(location, simulation.readLocation(location));
            }
        }
        return new EditorMessages.LiveSnapshot(hash, status, failure, steps, readings);
    }

    void stop() {
        for (PortBlockEntity port : lastTickByLoadedPort.keySet()) if (!port.isRemoved()) port.showUnpowered();
        lastTickByLoadedPort.clear();
    }
}
