package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.catalog.AttributeReader;
import io.github.itgourmand.logicraft.engine.catalog.ComponentCatalog;
import io.github.itgourmand.logicraft.engine.catalog.ComponentModel;
import io.github.itgourmand.logicraft.engine.catalog.PortSpec;
import io.github.itgourmand.logicraft.engine.catalog.UnsupportedCircuitException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CompiledNetwork.ElementKind;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

final class NetworkBuilder {
    static final int MAXIMUM_ELEMENTS = 500_000;
    static final int MAXIMUM_DEPTH = 32;
    private static final int COORDINATE_OFFSET = 1 << 20;
    private static final int ROOT_INSTANCE = 0;

    private final CircProject project;
    private final SimulationOptions options;

    private final Map<Long, Integer> locationIdByKey = new HashMap<>();
    private final Map<Integer, Map<GridPoint, Integer>> locationsByInstance = new HashMap<>();
    private final GrowableInts locationParent = new GrowableInts();
    private final GrowableInts locationAttachments = new GrowableInts();
    private final GrowableInts locationWidthConstraint = new GrowableInts();
    private final GrowableInts locationWired = new GrowableInts();
    private final List<LogicValue> locationPull = new ArrayList<>();

    private final List<ElementDraft> elements = new ArrayList<>();
    private final List<SplitterDraft> splitters = new ArrayList<>();
    private final Deque<String> instantiationStack = new ArrayDeque<>();
    private int nextInstanceId;

    private static final class ElementDraft {
        ElementKind kind;
        int[] portLocations;
        int[] portWidths;
        Supplier<ComponentBehaviour> behaviourFactory;
        ComponentModel.Pin pinModel;
        GridPoint pinLocation;
        int ownerSubcircuit = -1;
        int[] childPins;
    }

    private record SplitterDraft(int[] endLocations, ComponentModel.Splitter model) {
    }

    private NetworkBuilder(CircProject project) {
        this.project = project;
        this.options = SimulationOptions.fromProjectOptions(project.options());
    }

    static CompiledNetwork build(CircProject project, CircCircuit topCircuit) throws CircuitLoadException {
        NetworkBuilder builder = new NetworkBuilder(project);
        try {
            builder.instantiate(topCircuit, 0, -1);
        } catch (UnsupportedCircuitException unsupported) {
            throw new CircuitLoadException(unsupported.getMessage());
        }
        return builder.compile();
    }

    private Map<GridPoint, Integer> instantiate(CircCircuit circuit, int depth, int ownerSubcircuit) throws CircuitLoadException {
        if (instantiationStack.contains(circuit.name())) {
            throw new CircuitLoadException("Circuit '" + circuit.name() + "' contains itself");
        }
        if (depth > MAXIMUM_DEPTH) throw new CircuitLoadException("Subcircuits are nested deeper than " + MAXIMUM_DEPTH + " levels");
        instantiationStack.push(circuit.name());
        int instanceId = nextInstanceId++;
        boolean isRoot = ownerSubcircuit < 0;
        Map<GridPoint, Integer> pinElementByLocation = new HashMap<>();
        Map<String, Integer> tunnelLocationByLabel = new HashMap<>();

        for (CircComponent component : circuit.components()) {
            ComponentModel model;
            try {
                model = ComponentCatalog.modelFor(component, project.sourceVersion());
            } catch (UnsupportedCircuitException unsupported) {
                throw new CircuitLoadException(unsupported.getMessage() + " in circuit '" + circuit.name() + "'");
            }
            GridPoint origin = component.location();
            switch (model) {
                case ComponentModel.Decoration decoration -> {
                }
                case ComponentModel.Passive passive -> attachPorts(instanceId, origin, passive.ports());
                case ComponentModel.Active active -> {
                    ElementDraft element = newElement(ElementKind.BEHAVIOUR);
                    element.portLocations = attachPorts(instanceId, origin, active.ports());
                    element.portWidths = widthsOf(active.ports());
                    element.behaviourFactory = active.behaviourFactory();
                }
                case ComponentModel.Pin pin -> {
                    ElementKind kind = isRoot
                            ? (pin.isOutput() ? ElementKind.ROOT_OUTPUT_PIN : ElementKind.ROOT_INPUT_PIN)
                            : (pin.isOutput() ? ElementKind.INNER_OUTPUT_PIN : ElementKind.INNER_INPUT_PIN);
                    ElementDraft element = newElement(kind);
                    element.portLocations = attachPorts(instanceId, origin, List.of(pin.port()));
                    element.portWidths = widthsOf(List.of(pin.port()));
                    element.pinModel = pin;
                    element.pinLocation = origin;
                    element.ownerSubcircuit = ownerSubcircuit;
                    pinElementByLocation.put(origin, elements.size() - 1);
                }
                case ComponentModel.Tunnel tunnel -> {
                    int location = locationId(instanceId, origin);
                    attachObject(location, tunnel.width());
                    locationWired.set(location, 1);
                    if (!tunnel.label().isEmpty()) {
                        Integer first = tunnelLocationByLabel.putIfAbsent(tunnel.label(), location);
                        if (first != null) union(first, location);
                    }
                }
                case ComponentModel.PullResistor pull -> {
                    int location = locationId(instanceId, origin);
                    attachObject(location, PortSpec.FLEXIBLE_WIDTH);
                    locationWired.set(location, 1);
                    LogicValue previous = locationPull.get(location);
                    locationPull.set(location, previous == LogicValue.UNKNOWN ? pull.pullValue() : previous.combine(pull.pullValue()));
                }
                case ComponentModel.Splitter splitter -> {
                    int[] endLocations = new int[splitter.endOffsets().size()];
                    Set<Integer> attached = new HashSet<>();
                    for (int endIndex = 0; endIndex < endLocations.length; endIndex++) {
                        int location = locationId(instanceId, origin.plus(splitter.endOffsets().get(endIndex)));
                        endLocations[endIndex] = location;
                        locationWired.set(location, 1);
                        constrainWidth(location, splitter.endWidths()[endIndex]);
                        if (attached.add(location)) locationAttachments.increment(location);
                    }
                    splitters.add(new SplitterDraft(endLocations, splitter));
                }
                case ComponentModel.Subcircuit subcircuit -> instantiateSubcircuit(subcircuit, component, instanceId, origin, depth);
            }
            if (elements.size() > MAXIMUM_ELEMENTS) {
                throw new CircuitLoadException("The circuit has more than " + MAXIMUM_ELEMENTS + " components once subcircuits are expanded");
            }
        }

        for (CircWire wire : circuit.wires()) {
            int from = locationId(instanceId, wire.from());
            int to = locationId(instanceId, wire.to());
            locationAttachments.increment(from);
            locationAttachments.increment(to);
            locationWired.set(from, 1);
            locationWired.set(to, 1);
            union(from, to);
        }
        connectLocationsLyingOnWires(instanceId, circuit.wires());
        instantiationStack.pop();
        return pinElementByLocation;
    }

    private void instantiateSubcircuit(ComponentModel.Subcircuit subcircuit, CircComponent component, int instanceId,
                                       GridPoint origin, int depth) throws CircuitLoadException {
        CircCircuit child = project.findCircuit(subcircuit.circuitName())
                .orElseThrow(() -> new CircuitLoadException("Unknown subcircuit '" + subcircuit.circuitName() + "' at " + origin));
        List<SubcircuitPortLayout.ChildPin> childPins = new ArrayList<>();
        Map<GridPoint, Integer> childPinWidths = new HashMap<>();
        for (CircComponent childComponent : child.components()) {
            if ("#Wiring".equals(childComponent.libraryDescriptor()) && childComponent.name().equals("Pin")) {
                AttributeReader pinAttributes = new AttributeReader(childComponent.attributes(), childComponent.describe());
                childPins.add(new SubcircuitPortLayout.ChildPin(childComponent.location(), pinAttributes.facing("facing", Facing.EAST)));
                childPinWidths.put(childComponent.location(), pinAttributes.bitWidth("width", 1));
            }
        }
        List<SubcircuitPortLayout.PlacedPort> placedPorts = SubcircuitPortLayout.portsFor(childPins, child.customAppearance(), subcircuit.facing(), subcircuit.compactLength());
        List<PortSpec> ports = new ArrayList<>(placedPorts.size());
        for (SubcircuitPortLayout.PlacedPort placed : placedPorts) {
            ports.add(PortSpec.at(placed.offset(), childPinWidths.get(placed.childPinLocation())));
        }
        ElementDraft element = newElement(ElementKind.SUBCIRCUIT);
        int elementIndex = elements.size() - 1;
        element.portLocations = attachPorts(instanceId, origin, ports);
        element.portWidths = widthsOf(ports);
        Map<GridPoint, Integer> childPinElements = instantiate(child, depth + 1, elementIndex);
        element.childPins = new int[placedPorts.size()];
        for (int portIndex = 0; portIndex < placedPorts.size(); portIndex++) {
            Integer childPin = childPinElements.get(placedPorts.get(portIndex).childPinLocation());
            if (childPin == null) throw new CircuitLoadException("Subcircuit '" + child.name() + "' lost a pin at " + component.location());
            element.childPins[portIndex] = childPin;
        }
    }

    private static int[] widthsOf(List<PortSpec> ports) {
        int[] widths = new int[ports.size()];
        for (int portIndex = 0; portIndex < widths.length; portIndex++) widths[portIndex] = ports.get(portIndex).width();
        return widths;
    }

    private ElementDraft newElement(ElementKind kind) {
        ElementDraft element = new ElementDraft();
        element.kind = kind;
        elements.add(element);
        return element;
    }

    private int[] attachPorts(int instanceId, GridPoint origin, List<PortSpec> ports) {
        int[] locations = new int[ports.size()];
        Set<Integer> attached = new HashSet<>();
        for (int portIndex = 0; portIndex < ports.size(); portIndex++) {
            PortSpec port = ports.get(portIndex);
            int location = locationId(instanceId, origin.plus(port.offset()));
            locations[portIndex] = location;
            constrainWidth(location, port.width());
            if (attached.add(location)) locationAttachments.increment(location);
        }
        return locations;
    }

    private void attachObject(int location, int width) {
        locationAttachments.increment(location);
        constrainWidth(location, width);
    }

    private void constrainWidth(int location, int width) {
        if (width == PortSpec.FLEXIBLE_WIDTH) return;
        int current = locationWidthConstraint.get(location);
        if (current == 0) locationWidthConstraint.set(location, width);
        else if (current != width) locationWidthConstraint.set(location, -1);
    }

    private void connectLocationsLyingOnWires(int instanceId, List<CircWire> wires) {
        Map<GridPoint, Integer> instanceLocations = locationsByInstance.getOrDefault(instanceId, Map.of());
        Map<Integer, java.util.TreeMap<Integer, Integer>> locationsByRow = new HashMap<>();
        Map<Integer, java.util.TreeMap<Integer, Integer>> locationsByColumn = new HashMap<>();
        for (Map.Entry<GridPoint, Integer> entry : instanceLocations.entrySet()) {
            GridPoint point = entry.getKey();
            locationsByRow.computeIfAbsent(point.y(), ignored -> new java.util.TreeMap<>()).put(point.x(), entry.getValue());
            locationsByColumn.computeIfAbsent(point.x(), ignored -> new java.util.TreeMap<>()).put(point.y(), entry.getValue());
        }
        for (CircWire wire : wires) {
            GridPoint from = wire.from();
            GridPoint to = wire.to();
            java.util.TreeMap<Integer, Integer> line;
            int low;
            int high;
            if (from.y() == to.y()) {
                line = locationsByRow.get(from.y());
                low = Math.min(from.x(), to.x());
                high = Math.max(from.x(), to.x());
            } else if (from.x() == to.x()) {
                line = locationsByColumn.get(from.x());
                low = Math.min(from.y(), to.y());
                high = Math.max(from.y(), to.y());
            } else {
                continue;
            }
            if (line == null) continue;
            int wireEnd = instanceLocations.get(from);
            for (int interiorLocation : line.subMap(low, false, high, false).values()) {
                locationAttachments.increment(interiorLocation);
                locationWired.set(interiorLocation, 1);
                union(wireEnd, interiorLocation);
            }
        }
    }

    private int locationId(int instanceId, GridPoint point) {
        long key = ((long) instanceId << 42) | ((long) (point.x() + COORDINATE_OFFSET) << 21) | (point.y() + COORDINATE_OFFSET);
        Integer existing = locationIdByKey.get(key);
        if (existing != null) return existing;
        int created = locationParent.size();
        locationIdByKey.put(key, created);
        locationsByInstance.computeIfAbsent(instanceId, ignored -> new HashMap<>()).put(point, created);
        locationParent.add(created);
        locationAttachments.add(0);
        locationWidthConstraint.add(0);
        locationWired.add(0);
        locationPull.add(LogicValue.UNKNOWN);
        return created;
    }

    private int find(int location) {
        int root = location;
        while (locationParent.get(root) != root) root = locationParent.get(root);
        int current = location;
        while (locationParent.get(current) != root) {
            int next = locationParent.get(current);
            locationParent.set(current, root);
            current = next;
        }
        return root;
    }

    private void union(int first, int second) {
        int firstRoot = find(first);
        int secondRoot = find(second);
        if (firstRoot != secondRoot) locationParent.set(secondRoot, firstRoot);
    }

    @SuppressWarnings("unchecked")
    private CompiledNetwork compile() {
        int locationCount = locationParent.size();
        int[] netOfLocation = new int[locationCount];
        Map<Integer, Integer> netByRoot = new LinkedHashMap<>();
        for (int location = 0; location < locationCount; location++) {
            int root = find(location);
            netOfLocation[location] = netByRoot.computeIfAbsent(root, ignored -> netByRoot.size());
        }
        int netCount = netByRoot.size();
        int[] netWidth = new int[netCount];
        boolean[] netValid = new boolean[netCount];
        boolean[] netWired = new boolean[netCount];
        int[] netLocationCount = new int[netCount];
        LogicValue[] netPull = new LogicValue[netCount];
        Arrays.fill(netValid, true);
        Arrays.fill(netPull, LogicValue.UNKNOWN);
        for (int location = 0; location < locationCount; location++) {
            int net = netOfLocation[location];
            netLocationCount[net]++;
            if (locationWired.get(location) != 0) netWired[net] = true;
            int constraint = locationWidthConstraint.get(location);
            if (constraint < 0) {
                netValid[net] = false;
            } else if (constraint > 0) {
                if (netWidth[net] == 0) netWidth[net] = constraint;
                else if (netWidth[net] != constraint) netValid[net] = false;
            }
            LogicValue pull = locationPull.get(location);
            if (pull != LogicValue.UNKNOWN) netPull[net] = netPull[net] == LogicValue.UNKNOWN ? pull : netPull[net].combine(pull);
        }
        for (int net = 0; net < netCount; net++) {
            if (netLocationCount[net] > 1) netWired[net] = true;
        }

        GrowableInts threadParent = new GrowableInts();
        int[][] provisionalThreads = new int[netCount][];
        for (int net = 0; net < netCount; net++) {
            int width = netValid[net] ? netWidth[net] : 0;
            provisionalThreads[net] = new int[width];
            for (int bit = 0; bit < width; bit++) {
                provisionalThreads[net][bit] = threadParent.size();
                threadParent.add(threadParent.size());
            }
        }
        for (SplitterDraft splitter : splitters) {
            int[] endWidths = splitter.model().endWidths();
            int[] endNets = new int[splitter.endLocations().length];
            for (int endIndex = 0; endIndex < endNets.length; endIndex++) {
                endNets[endIndex] = netOfLocation[splitter.endLocations()[endIndex]];
            }
            if (!netValid[endNets[0]] || netWidth[endNets[0]] != endWidths[0]) continue;
            int[] bitEnd = splitter.model().bitEnd();
            int[] bitThread = splitter.model().bitThread();
            for (int bit = 0; bit < bitEnd.length; bit++) {
                int end = bitEnd[bit];
                if (end <= 0) continue;
                int targetNet = endNets[end];
                if (!netValid[targetNet] || netWidth[targetNet] != endWidths[end]) continue;
                unionThreads(threadParent, provisionalThreads[endNets[0]][bit], provisionalThreads[targetNet][bitThread[bit]]);
            }
        }
        Map<Integer, Integer> threadByRoot = new HashMap<>();
        int[][] netThreads = new int[netCount][];
        for (int net = 0; net < netCount; net++) {
            netThreads[net] = new int[provisionalThreads[net].length];
            for (int bit = 0; bit < netThreads[net].length; bit++) {
                int root = findThread(threadParent, provisionalThreads[net][bit]);
                netThreads[net][bit] = threadByRoot.computeIfAbsent(root, ignored -> threadByRoot.size());
            }
        }
        int threadCount = threadByRoot.size();

        int elementCount = elements.size();
        ElementKind[] elementKinds = new ElementKind[elementCount];
        int[] elementSlotBase = new int[elementCount];
        int[][] elementPortNets = new int[elementCount][];
        boolean[][] elementPortConnected = new boolean[elementCount][];
        int[][] elementPortReadWidths = new int[elementCount][];
        Supplier<ComponentBehaviour>[] behaviourFactories = new Supplier[elementCount];
        ComponentModel.Pin[] pinModels = new ComponentModel.Pin[elementCount];
        int[] innerPinOwner = new int[elementCount];
        int[][] subcircuitChildPins = new int[elementCount][];
        int slotCount = 0;
        for (int elementIndex = 0; elementIndex < elementCount; elementIndex++) {
            ElementDraft draft = elements.get(elementIndex);
            elementKinds[elementIndex] = draft.kind;
            elementSlotBase[elementIndex] = slotCount;
            int portCount = draft.portLocations.length;
            elementPortNets[elementIndex] = new int[portCount];
            elementPortConnected[elementIndex] = new boolean[portCount];
            elementPortReadWidths[elementIndex] = new int[portCount];
            for (int portIndex = 0; portIndex < portCount; portIndex++) {
                int location = draft.portLocations[portIndex];
                int net = netOfLocation[location];
                elementPortNets[elementIndex][portIndex] = net;
                elementPortConnected[elementIndex][portIndex] = locationAttachments.get(location) > 1;
                int locationWidth = locationWidthConstraint.get(location);
                int readWidth = draft.portWidths[portIndex];
                if (readWidth == PortSpec.FLEXIBLE_WIDTH) readWidth = locationWidth > 0 ? locationWidth : (netValid[net] ? netWidth[net] : 0);
                elementPortReadWidths[elementIndex][portIndex] = readWidth;
            }
            slotCount += portCount;
            behaviourFactories[elementIndex] = draft.behaviourFactory;
            pinModels[elementIndex] = draft.pinModel;
            innerPinOwner[elementIndex] = draft.ownerSubcircuit;
            subcircuitChildPins[elementIndex] = draft.childPins;
        }

        int[] slotNet = new int[slotCount];
        List<List<Long>> contributions = new ArrayList<>(threadCount);
        for (int thread = 0; thread < threadCount; thread++) contributions.add(new ArrayList<>());
        List<Set<Integer>> elementsOfNet = new ArrayList<>(netCount);
        List<List<Integer>> slotsOfNet = new ArrayList<>(netCount);
        for (int net = 0; net < netCount; net++) {
            elementsOfNet.add(new java.util.LinkedHashSet<>());
            slotsOfNet.add(new ArrayList<>());
        }
        for (int elementIndex = 0; elementIndex < elementCount; elementIndex++) {
            for (int portIndex = 0; portIndex < elementPortNets[elementIndex].length; portIndex++) {
                int slot = elementSlotBase[elementIndex] + portIndex;
                int net = elementPortNets[elementIndex][portIndex];
                slotNet[slot] = net;
                elementsOfNet.get(net).add(elementIndex);
                slotsOfNet.get(net).add(slot);
                for (int bit = 0; bit < netThreads[net].length; bit++) {
                    contributions.get(netThreads[net][bit]).add(((long) slot << 6) | bit);
                }
            }
        }
        long[][] threadContributions = new long[threadCount][];
        for (int thread = 0; thread < threadCount; thread++) {
            List<Long> list = contributions.get(thread);
            threadContributions[thread] = new long[list.size()];
            for (int index = 0; index < list.size(); index++) threadContributions[thread][index] = list.get(index);
        }
        LogicValue[] threadPull = new LogicValue[threadCount];
        Arrays.fill(threadPull, LogicValue.UNKNOWN);
        List<Set<Integer>> netsOfThread = new ArrayList<>(threadCount);
        for (int thread = 0; thread < threadCount; thread++) netsOfThread.add(new java.util.LinkedHashSet<>());
        for (int net = 0; net < netCount; net++) {
            for (int thread : netThreads[net]) {
                netsOfThread.get(thread).add(net);
                if (netPull[net] != LogicValue.UNKNOWN) {
                    threadPull[thread] = threadPull[thread] == LogicValue.UNKNOWN ? netPull[net] : threadPull[thread].combine(netPull[net]);
                }
            }
        }
        int[][] threadNets = new int[threadCount][];
        for (int thread = 0; thread < threadCount; thread++) threadNets[thread] = toIntArray(netsOfThread.get(thread));
        int[][] netElements = new int[netCount][];
        int[][] netSlots = new int[netCount][];
        for (int net = 0; net < netCount; net++) {
            netElements[net] = toIntArray(elementsOfNet.get(net));
            netSlots[net] = toIntArray(slotsOfNet.get(net));
        }

        List<PinDescriptor> inputPins = new ArrayList<>();
        List<PinDescriptor> outputPins = new ArrayList<>();
        Map<String, Integer> labelUsage = new HashMap<>();
        for (ElementDraft draft : elements) {
            if (draft.kind == ElementKind.ROOT_INPUT_PIN || draft.kind == ElementKind.ROOT_OUTPUT_PIN) {
                labelUsage.merge(draft.pinModel.label(), 1, Integer::sum);
            }
        }
        for (int elementIndex = 0; elementIndex < elementCount; elementIndex++) {
            ElementDraft draft = elements.get(elementIndex);
            if (draft.kind != ElementKind.ROOT_INPUT_PIN && draft.kind != ElementKind.ROOT_OUTPUT_PIN) continue;
            String label = draft.pinModel.label();
            String positionSuffix = "@" + draft.pinLocation.x() + "," + draft.pinLocation.y();
            String name = label.isEmpty() ? "pin" + positionSuffix : labelUsage.get(label) > 1 ? label + positionSuffix : label;
            PinDescriptor descriptor = new PinDescriptor(name, draft.pinModel.width(), draft.kind == ElementKind.ROOT_INPUT_PIN, draft.pinLocation, elementIndex);
            (descriptor.isInput() ? inputPins : outputPins).add(descriptor);
        }

        Map<GridPoint, Integer> rootNetByLocation = new HashMap<>();
        for (Map.Entry<GridPoint, Integer> rootLocation : locationsByInstance.getOrDefault(ROOT_INSTANCE, Map.of()).entrySet()) {
            rootNetByLocation.put(rootLocation.getKey(), netOfLocation[rootLocation.getValue()]);
        }

        return new CompiledNetwork(elementCount, elementKinds, elementSlotBase, elementPortNets, elementPortConnected,
                elementPortReadWidths, behaviourFactories, pinModels, innerPinOwner, subcircuitChildPins, slotCount, slotNet,
                netCount, netWidth, netValid, netWired, netThreads, netElements, netSlots,
                threadCount, threadContributions, threadPull, threadNets,
                List.copyOf(inputPins), List.copyOf(outputPins), Map.copyOf(rootNetByLocation), options);
    }

    private static int[] toIntArray(java.util.Collection<Integer> values) {
        int[] array = new int[values.size()];
        int index = 0;
        for (int value : values) array[index++] = value;
        return array;
    }

    private static int findThread(GrowableInts parent, int thread) {
        int root = thread;
        while (parent.get(root) != root) root = parent.get(root);
        int current = thread;
        while (parent.get(current) != root) {
            int next = parent.get(current);
            parent.set(current, root);
            current = next;
        }
        return root;
    }

    private static void unionThreads(GrowableInts parent, int first, int second) {
        int firstRoot = findThread(parent, first);
        int secondRoot = findThread(parent, second);
        if (firstRoot != secondRoot) parent.set(secondRoot, firstRoot);
    }

    private static final class GrowableInts {
        private int[] values = new int[64];
        private int size;

        void add(int value) {
            if (size == values.length) values = Arrays.copyOf(values, size * 2);
            values[size++] = value;
        }

        int get(int index) {
            return values[index];
        }

        void set(int index, int value) {
            values[index] = value;
        }

        void increment(int index) {
            values[index]++;
        }

        int size() {
            return size;
        }
    }
}
