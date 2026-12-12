package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.catalog.ComponentModel;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CompiledNetwork.ElementKind;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

public final class CircuitSimulation {
    public enum PropagationOutcome {STABLE, OSCILLATING}

    private record ScheduledChange(int time, int serial, int slot, LogicValue value) implements Comparable<ScheduledChange> {
        @Override
        public int compareTo(ScheduledChange other) {
            int byTime = time - other.time;
            if (byTime != 0) return byTime;
            return serial - other.serial;
        }
    }

    private final CompiledNetwork network;
    private final ComponentBehaviour[] behaviours;
    private final LogicValue[] pinIntendedValues;
    private final LogicValue[] slotValues;
    private final LogicValue[] threadValues;
    private final boolean[] unwiredNetHasValue;

    private final PriorityQueue<ScheduledChange> pendingChanges = new PriorityQueue<>();
    private int simulationTime;
    private int nextSerial;
    private final int[] slotHandledInStep;
    private int stepNumber;

    private final boolean[] threadDirty;
    private int[] dirtyThreads;
    private int dirtyThreadCount;
    private final boolean[] elementDirty;
    private int[] dirtyElements;
    private int dirtyElementCount;
    private int[] elementsToProcess;

    private final int[] elementsAdvancingWithTicks;
    private long tickCount;
    private boolean oscillating;
    private final PropagationContext context = new PropagationContext();

    CircuitSimulation(CompiledNetwork network) {
        this.network = network;
        int elementCount = network.elementCount;
        behaviours = new ComponentBehaviour[elementCount];
        pinIntendedValues = new LogicValue[elementCount];
        int advancingCount = 0;
        for (int element = 0; element < elementCount; element++) {
            if (network.elementKinds[element] == ElementKind.BEHAVIOUR) {
                behaviours[element] = network.behaviourFactories[element].get();
                if (behaviours[element].advancesWithTicks()) advancingCount++;
            }
            ComponentModel.Pin pin = network.pinModels[element];
            if (pin != null) {
                pinIntendedValues[element] = LogicValue.repeat(pin.threeState() ? LogicValue.UNKNOWN : LogicValue.FALSE, pin.width());
            }
        }
        elementsAdvancingWithTicks = new int[advancingCount];
        int advancingIndex = 0;
        for (int element = 0; element < elementCount; element++) {
            if (behaviours[element] != null && behaviours[element].advancesWithTicks()) elementsAdvancingWithTicks[advancingIndex++] = element;
        }
        slotValues = new LogicValue[network.slotCount];
        slotHandledInStep = new int[network.slotCount];
        threadValues = new LogicValue[network.threadCount];
        Arrays.fill(threadValues, LogicValue.UNKNOWN);
        unwiredNetHasValue = new boolean[network.netCount];
        threadDirty = new boolean[network.threadCount];
        dirtyThreads = new int[Math.max(16, network.threadCount)];
        elementDirty = new boolean[elementCount];
        dirtyElements = new int[Math.max(16, elementCount)];
        elementsToProcess = new int[Math.max(16, elementCount)];
        for (int thread = 0; thread < network.threadCount; thread++) markThreadDirty(thread);
        for (int element = 0; element < elementCount; element++) markElementDirty(element);
    }

    public List<PinDescriptor> inputPins() {
        return network.inputPins;
    }

    public List<PinDescriptor> outputPins() {
        return network.outputPins;
    }

    public boolean isOscillating() {
        return oscillating;
    }

    public long tickCount() {
        return tickCount;
    }

    public void setInput(PinDescriptor pin, LogicValue value) {
        if (!pin.isInput()) throw new IllegalArgumentException(pin.name() + " is not an input pin");
        int element = pin.elementIndex();
        LogicValue previous = pinIntendedValues[element];
        assignPinValue(element, value);
        if (!pinIntendedValues[element].equals(previous)) markElementDirty(element);
    }

    public LogicValue readPin(PinDescriptor pin) {
        return portValue(pin.elementIndex(), 0);
    }

    public LocationReading readLocation(GridPoint point) {
        Integer net = network.rootNetByLocation.get(point);
        if (net == null) return LocationReading.ABSENT;
        if (!network.netValid[net]) return LocationReading.WIDTH_CONFLICT;
        if (network.netWidth[net] == 0) return LocationReading.UNDETERMINED_WIDTH;
        return LocationReading.of(netValue(net));
    }

    /** One tick of a circuit run by hand, as in the editor's test: clocks turn and delays count. */
    public boolean advanceOneTick() {
        tickCount++;
        return letTickedElementsAct();
    }

    /**
     * One step of the world, once its inputs are set. Those inputs are part of the step's first tick, so a component
     * that waits N ticks answers N steps after the world changed, exactly as it does after a clock of the circuit.
     */
    public PropagationOutcome advanceOneStepOfTheWorld(int ticksInStep) {
        if (ticksInStep > 0) tickCount++;
        PropagationOutcome outcome = propagate();
        for (int tick = 0; tick < ticksInStep && outcome == PropagationOutcome.STABLE; tick++) {
            if (tick > 0) tickCount++;
            letTickedElementsAct();
            outcome = propagate();
        }
        return outcome;
    }

    private boolean letTickedElementsAct() {
        boolean anyChanged = false;
        for (int element : elementsAdvancingWithTicks) {
            if (behaviours[element].advanceToTick(tickCount)) {
                markElementDirty(element);
                anyChanged = true;
            }
        }
        return anyChanged;
    }

    public PropagationOutcome propagate() {
        processDirtyThreads();
        processDirtyElements();
        int oscillationLimit = network.options.oscillationStepLimit();
        int steps = 0;
        while (!pendingChanges.isEmpty()) {
            steps++;
            if (steps >= oscillationLimit) {
                oscillating = true;
                return PropagationOutcome.OSCILLATING;
            }
            step();
        }
        oscillating = false;
        return PropagationOutcome.STABLE;
    }

    public void discardPendingChanges() {
        pendingChanges.clear();
        oscillating = false;
    }

    private void step() {
        simulationTime = pendingChanges.peek().time();
        stepNumber++;
        while (!pendingChanges.isEmpty() && pendingChanges.peek().time() == simulationTime) {
            ScheduledChange change = pendingChanges.poll();
            int slot = change.slot();
            if (slotHandledInStep[slot] == stepNumber) continue;
            slotHandledInStep[slot] = stepNumber;
            LogicValue previous = slotValues[slot];
            if (change.value().equals(previous)) continue;
            slotValues[slot] = change.value();
            int net = network.slotNet[slot];
            if (!network.netWired[net] && !unwiredNetHasValue[net]) {
                unwiredNetHasValue[net] = true;
                wakeNet(net);
            }
            for (int thread : network.netThreads[net]) markThreadDirty(thread);
        }
        processDirtyThreads();
        processDirtyElements();
    }

    private void processDirtyThreads() {
        int count = dirtyThreadCount;
        dirtyThreadCount = 0;
        for (int index = 0; index < count; index++) {
            int thread = dirtyThreads[index];
            threadDirty[thread] = false;
            LogicValue recomputed = computeThreadValue(thread);
            if (recomputed != threadValues[thread]) {
                threadValues[thread] = recomputed;
                for (int net : network.threadNets[thread]) wakeNet(net);
            }
        }
    }

    private LogicValue computeThreadValue(int thread) {
        LogicValue result = LogicValue.UNKNOWN;
        for (long contribution : network.threadContributions[thread]) {
            LogicValue driven = slotValues[(int) (contribution >>> 6)];
            if (driven == null || driven.isNothing()) continue;
            LogicValue bit = driven.bit((int) (contribution & 63));
            if (result == LogicValue.UNKNOWN) {
                result = bit;
            } else if (bit != LogicValue.UNKNOWN && bit != result) {
                result = LogicValue.ERROR;
            }
        }
        LogicValue pull = network.threadPull[thread];
        if (result == LogicValue.UNKNOWN && pull != LogicValue.UNKNOWN) result = pull;
        return result;
    }

    private void wakeNet(int net) {
        for (int element : network.netElements[net]) markElementDirty(element);
    }

    private void processDirtyElements() {
        int count = dirtyElementCount;
        if (count == 0) return;
        if (elementsToProcess.length < count) elementsToProcess = new int[count];
        System.arraycopy(dirtyElements, 0, elementsToProcess, 0, count);
        dirtyElementCount = 0;
        for (int index = 0; index < count; index++) elementDirty[elementsToProcess[index]] = false;
        for (int index = 0; index < count; index++) {
            int element = elementsToProcess[index];
            propagateElement(element);
            ElementKind kind = network.elementKinds[element];
            if (kind == ElementKind.INNER_INPUT_PIN || kind == ElementKind.INNER_OUTPUT_PIN) {
                propagateSubcircuit(network.innerPinOwnerSubcircuit[element]);
            }
        }
    }

    private void propagateElement(int element) {
        switch (network.elementKinds[element]) {
            case BEHAVIOUR -> {
                context.element = element;
                behaviours[element].propagate(context);
            }
            case ROOT_INPUT_PIN, INNER_INPUT_PIN -> propagateInputPin(element);
            case ROOT_OUTPUT_PIN, INNER_OUTPUT_PIN -> {
                LogicValue found = portValue(element, 0);
                pinIntendedValues[element] = found;
                schedule(element, 0, LogicValue.unknown(network.pinModels[element].width()), 1);
            }
            case SUBCIRCUIT -> propagateSubcircuit(element);
        }
    }

    private void propagateInputPin(int element) {
        ComponentModel.Pin pin = network.pinModels[element];
        boolean isRoot = network.elementKinds[element] == ElementKind.ROOT_INPUT_PIN;
        LogicValue found = portValue(element, 0);
        LogicValue toSend = pinIntendedValues[element];
        LogicValue pullTo = switch (pin.pull()) {
            case "down" -> LogicValue.FALSE;
            case "up" -> LogicValue.TRUE;
            default -> (!pin.threeState() && !isRoot) ? LogicValue.FALSE : null;
        };
        if (pullTo != null) {
            toSend = pullUnknownBits(toSend, pin.width(), pullTo);
            if (isRoot) pinIntendedValues[element] = toSend;
        }
        if (!toSend.equals(found)) schedule(element, 0, toSend, 1);
    }

    private void propagateSubcircuit(int subcircuitElement) {
        int[] childPins = network.subcircuitChildPins[subcircuitElement];
        for (int portIndex = 0; portIndex < childPins.length; portIndex++) {
            int childPin = childPins[portIndex];
            if (network.elementKinds[childPin] == ElementKind.INNER_INPUT_PIN) {
                LogicValue fromParent = portValue(subcircuitElement, portIndex);
                if (!fromParent.equals(pinIntendedValues[childPin])) {
                    assignPinValue(childPin, fromParent);
                    propagateInputPin(childPin);
                }
            } else {
                schedule(subcircuitElement, portIndex, portValue(childPin, 0), 1);
            }
        }
    }

    private void assignPinValue(int element, LogicValue value) {
        ComponentModel.Pin pin = network.pinModels[element];
        if (value.isNothing()) {
            pinIntendedValues[element] = LogicValue.unknown(pin.width());
            return;
        }
        if (pin.pull().equals("none") || value.isFullyDefined()) {
            pinIntendedValues[element] = value;
            return;
        }
        LogicValue[] bits = value.bits();
        for (int bitIndex = 0; bitIndex < bits.length; bitIndex++) {
            if (pin.pull().equals("up") && bits[bitIndex] != LogicValue.FALSE) bits[bitIndex] = LogicValue.TRUE;
            if (pin.pull().equals("down") && bits[bitIndex] != LogicValue.TRUE) bits[bitIndex] = LogicValue.FALSE;
        }
        pinIntendedValues[element] = LogicValue.fromBits(bits);
    }

    private static LogicValue pullUnknownBits(LogicValue value, int expectedWidth, LogicValue pullTo) {
        if (value.width() != expectedWidth) return LogicValue.known(expectedWidth, 0);
        LogicValue[] bits = value.bits();
        for (int bitIndex = 0; bitIndex < bits.length; bitIndex++) {
            if (bits[bitIndex] == LogicValue.UNKNOWN) bits[bitIndex] = pullTo;
        }
        return LogicValue.fromBits(bits);
    }

    private LogicValue portValue(int element, int portIndex) {
        int net = network.elementPortNets[element][portIndex];
        int width = network.netWidth[net];
        if (!network.netValid[net] || width == 0 || (!network.netWired[net] && !unwiredNetHasValue[net])) {
            return LogicValue.unknown(network.elementPortReadWidths[element][portIndex]);
        }
        return netValue(net);
    }

    private LogicValue netValue(int net) {
        int width = network.netWidth[net];
        int[] threads = network.netThreads[net];
        int errorBits = 0;
        int unknownBits = 0;
        int valueBits = 0;
        for (int bit = 0; bit < width; bit++) {
            LogicValue threadValue = threadValues[threads[bit]];
            if (threadValue == LogicValue.TRUE) valueBits |= 1 << bit;
            else if (threadValue == LogicValue.UNKNOWN) unknownBits |= 1 << bit;
            else if (threadValue == LogicValue.ERROR) errorBits |= 1 << bit;
        }
        return LogicValue.of(width, errorBits, unknownBits, valueBits);
    }

    private void schedule(int element, int portIndex, LogicValue value, int delay) {
        int slot = network.elementSlotBase[element] + portIndex;
        pendingChanges.add(new ScheduledChange(simulationTime + Math.max(1, delay), nextSerial++, slot, value));
    }

    private void markThreadDirty(int thread) {
        if (threadDirty[thread]) return;
        threadDirty[thread] = true;
        if (dirtyThreadCount == dirtyThreads.length) dirtyThreads = Arrays.copyOf(dirtyThreads, dirtyThreadCount * 2);
        dirtyThreads[dirtyThreadCount++] = thread;
    }

    private void markElementDirty(int element) {
        if (elementDirty[element]) return;
        elementDirty[element] = true;
        if (dirtyElementCount == dirtyElements.length) dirtyElements = Arrays.copyOf(dirtyElements, dirtyElementCount * 2);
        dirtyElements[dirtyElementCount++] = element;
    }

    private final class PropagationContext implements ElementContext {
        int element;

        @Override
        public LogicValue port(int portIndex) {
            return portValue(element, portIndex);
        }

        @Override
        public boolean isPortConnected(int portIndex) {
            return network.elementPortConnected[element][portIndex];
        }

        @Override
        public void drive(int portIndex, LogicValue value, int delay) {
            schedule(element, portIndex, value, delay);
        }

        @Override
        public long currentTick() {
            return tickCount;
        }

        @Override
        public SimulationOptions options() {
            return network.options;
        }
    }
}
