package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.catalog.MinimalVariant;
import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFileWriter;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.circ.LogisimVersion;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.SubcircuitPortLayout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CircuitDocument {
    public static final String DEFAULT_CIRCUIT_NAME = "main";
    private static final int HISTORY_LIMIT = 200;

    public record State(List<CircComponent> components, List<CircWire> wires) {
        public State {
            components = List.copyOf(components);
            wires = List.copyOf(wires);
        }
    }

    private final String originalXml;
    private CircProject baseProject;
    private String circuitName;
    private State state;
    private final Deque<State> undoHistory = new ArrayDeque<>();
    private final Deque<State> redoHistory = new ArrayDeque<>();
    private long revision;
    private long savedRevision;
    private final Map<CircComponent, List<GridPoint>> portCache = new HashMap<>();
    private final Map<CircComponent, Box> boundsCache = new HashMap<>();
    private CircProject cachedProject;
    private long cachedProjectRevision = -1;

    private CircuitDocument(String originalXml, CircProject baseProject, String circuitName, State state) {
        this.originalXml = originalXml;
        this.baseProject = baseProject;
        this.circuitName = circuitName;
        this.state = state;
    }

    public static CircuitDocument empty() {
        CircCircuit blank = new CircCircuit(DEFAULT_CIRCUIT_NAME, List.of(), List.of(), null);
        CircProject project = new CircProject(LogisimVersion.parse(CircFileWriter.WRITTEN_LOGISIM_VERSION), List.of(blank), DEFAULT_CIRCUIT_NAME, Map.of());
        return new CircuitDocument(null, project, DEFAULT_CIRCUIT_NAME, new State(List.of(), List.of()));
    }

    public static CircuitDocument forModule(CircProject project, String circuitName) {
        CircCircuit circuit = project.findCircuit(circuitName).orElse(new CircCircuit(circuitName, List.of(), List.of(), null));
        return new CircuitDocument(null, project, circuitName, new State(circuit.components(), circuit.wires()));
    }

    public void useContext(CircProject context) {
        boolean saved = !isModified();
        baseProject = context;
        portCache.clear();
        boundsCache.clear();
        cachedProject = null;
        cachedAllPorts = null;
        cachedWireGraph = null;
        revision++;
        if (saved) savedRevision = revision;
    }

    public void renameCircuit(String newName) {
        if (newName.equals(circuitName)) return;
        CircProject renamedBase = new CircProject(baseProject.sourceVersion(), renamedCircuits(baseProject.circuits(), circuitName, newName),
                newName, baseProject.options());
        circuitName = newName;
        useContext(renamedBase);
    }

    public void renameSubcircuit(String oldName, String newName) {
        if (!usesSubcircuit(state, oldName) && undoHistory.stream().noneMatch(past -> usesSubcircuit(past, oldName))
                && redoHistory.stream().noneMatch(next -> usesSubcircuit(next, oldName))) return;
        state = renamedPlacements(state, oldName, newName);
        List<State> undo = new ArrayList<>(undoHistory);
        undoHistory.clear();
        for (State past : undo) undoHistory.addLast(renamedPlacements(past, oldName, newName));
        List<State> redo = new ArrayList<>(redoHistory);
        redoHistory.clear();
        for (State next : redo) redoHistory.addLast(renamedPlacements(next, oldName, newName));
        revision++;
        trimCaches();
    }

    public void forgetSubcircuit(String name) {
        List<State> undo = new ArrayList<>(undoHistory);
        for (int index = 0; index < undo.size(); index++) {
            if (!usesSubcircuit(undo.get(index), name)) continue;
            while (undoHistory.size() > index) undoHistory.removeLast();
            break;
        }
        if (redoHistory.stream().anyMatch(next -> usesSubcircuit(next, name))) redoHistory.clear();
    }

    private static boolean usesSubcircuit(State state, String name) {
        for (CircComponent component : state.components()) if (component.isLocalSubcircuit() && component.name().equals(name)) return true;
        return false;
    }

    private static State renamedPlacements(State state, String oldName, String newName) {
        if (!usesSubcircuit(state, oldName)) return state;
        List<CircComponent> components = new ArrayList<>(state.components().size());
        for (CircComponent component : state.components()) {
            components.add(component.isLocalSubcircuit() && component.name().equals(oldName)
                    ? new CircComponent(null, newName, component.location(), component.attributes()) : component);
        }
        return new State(components, state.wires());
    }

    private static List<CircCircuit> renamedCircuits(List<CircCircuit> circuits, String oldName, String newName) {
        List<CircCircuit> renamed = new ArrayList<>();
        for (CircCircuit circuit : circuits) {
            renamed.add(circuit.name().equals(oldName) ? new CircCircuit(newName, circuit.components(), circuit.wires(), circuit.customAppearance()) : circuit);
        }
        return List.copyOf(renamed);
    }

    public static CircuitDocument open(String circXml) throws CircFormatException {
        if (circXml == null || circXml.isBlank()) return empty();
        CircProject project = CircFileReader.read(circXml);
        if (project.circuits().isEmpty()) return empty();
        CircCircuit main = project.mainCircuit();
        return new CircuitDocument(circXml, project, main.name(), new State(main.components(), main.wires()));
    }

    public String circuitName() {
        return circuitName;
    }

    public List<CircComponent> components() {
        return state.components();
    }

    public List<CircWire> wires() {
        return state.wires();
    }

    public State state() {
        return state;
    }

    public long revision() {
        return revision;
    }

    public boolean isModified() {
        return revision != savedRevision;
    }

    public void markSaved() {
        savedRevision = revision;
    }

    public void markUnsaved() {
        savedRevision = -1;
    }

    public LogisimVersion version() {
        return baseProject.sourceVersion();
    }

    public boolean canUndo() {
        return !undoHistory.isEmpty();
    }

    public boolean canRedo() {
        return !redoHistory.isEmpty();
    }

    public void undo() {
        if (undoHistory.isEmpty()) return;
        redoHistory.push(state);
        state = undoHistory.pop();
        revision++;
    }

    public void redo() {
        if (redoHistory.isEmpty()) return;
        undoHistory.push(state);
        state = redoHistory.pop();
        revision++;
    }

    public boolean apply(List<CircComponent> components, List<CircWire> wires) {
        List<GridPoint> ports = new ArrayList<>();
        CircProject context = projectWith(components, wires);
        for (CircComponent component : components) ports.addAll(portsOf(component, context));
        State next = new State(dedupe(components), WireNormalizer.normalize(wires, ports));
        if (sameContent(next, state)) return false;
        undoHistory.push(state);
        while (undoHistory.size() > HISTORY_LIMIT) undoHistory.removeLast();
        redoHistory.clear();
        state = next;
        revision++;
        trimCaches();
        return true;
    }

    public CircProject project() {
        if (cachedProject == null || cachedProjectRevision != revision) {
            cachedProject = projectWith(state.components(), state.wires());
            cachedProjectRevision = revision;
        }
        return cachedProject;
    }

    private CircProject projectWith(List<CircComponent> components, List<CircWire> wires) {
        List<CircCircuit> circuits = new ArrayList<>();
        boolean replaced = false;
        for (CircCircuit circuit : baseProject.circuits()) {
            if (circuit.name().equals(circuitName)) {
                boolean samePins = pinSignature(circuit.components()).equals(pinSignature(components));
                circuits.add(new CircCircuit(circuitName, components, wires, samePins ? circuit.customAppearance() : null));
                replaced = true;
            } else {
                circuits.add(circuit);
            }
        }
        if (!replaced) circuits.add(new CircCircuit(circuitName, components, wires, null));
        return new CircProject(baseProject.sourceVersion(), List.copyOf(circuits), circuitName, baseProject.options());
    }

    private static Set<String> pinSignature(List<CircComponent> components) {
        Set<String> signature = new HashSet<>();
        for (CircComponent component : components) {
            if ("#Wiring".equals(component.libraryDescriptor()) && component.name().equals("Pin")) {
                signature.add(component.location() + component.attributes().getOrDefault("facing", "east"));
            }
        }
        return signature;
    }

    public CircCircuit circuit() {
        return project().findCircuit(circuitName).orElseThrow();
    }

    public String toCircXml() throws CircFormatException {
        CircCircuit circuit = circuit();
        return originalXml == null ? CircFileWriter.writeNewProject(circuit) : CircFileWriter.replaceCircuit(originalXml, circuit);
    }

    public List<GridPoint> portsOf(CircComponent component) {
        List<GridPoint> cached = portCache.get(component);
        if (cached != null) return cached;
        List<GridPoint> computed = List.copyOf(ComponentGeometry.ports(component, project()));
        portCache.put(component, computed);
        return computed;
    }

    private List<GridPoint> portsOf(CircComponent component, CircProject context) {
        List<GridPoint> cached = portCache.get(component);
        if (cached != null) return cached;
        List<GridPoint> computed = List.copyOf(ComponentGeometry.ports(component, context));
        portCache.put(component, computed);
        return computed;
    }

    // Logisim's bounds widened to whole grid cells, so every edge runs through the grid dots; the .circ keeps Logisim's.
    public Box boundsOf(CircComponent component) {
        Box cached = boundsCache.get(component);
        if (cached != null) return cached;
        Box exact = ComponentGeometry.bounds(component, project());
        ComponentKind kind = ComponentPalette.kindOf(component);
        boolean keptExact = (kind != null && kind.shape() == ComponentKind.Shape.TEXT) || ComponentGeometry.isCompactGate(component)
                || ComponentGeometry.isCompactModule(component) || ComponentGeometry.isMinimal(component);
        Box computed = keptExact ? exact : onGrid(exact);
        boundsCache.put(component, computed);
        return computed;
    }

    static Box onGrid(Box box) {
        int left = Math.floorDiv(box.x(), 10) * 10;
        int top = Math.floorDiv(box.y(), 10) * 10;
        int right = -Math.floorDiv(-box.right(), 10) * 10;
        int bottom = -Math.floorDiv(-box.bottom(), 10) * 10;
        return new Box(left, top, right - left, bottom - top);
    }

    public static boolean takesRoom(CircComponent component) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        if (kind == null) return true;
        return switch (kind.shape()) {
            case TEXT, SPLITTER, PULL_RESISTOR, POWER, GROUND -> false;
            default -> true;
        };
    }

    public CircComponent findOverlap(Collection<CircComponent> candidates, Collection<CircComponent> ignoring) {
        Set<CircComponent> skipped = new HashSet<>(ignoring);
        for (CircComponent candidate : candidates) {
            if (!takesRoom(candidate)) continue;
            Box body = boundsOf(candidate);
            for (CircComponent other : state.components()) {
                if (skipped.contains(other) || !takesRoom(other)) continue;
                Box otherBody = boundsOf(other);
                if (body.x() < otherBody.right() && otherBody.x() < body.right() && body.y() < otherBody.bottom() && otherBody.y() < body.bottom()) {
                    return other;
                }
            }
        }
        return null;
    }

    private List<CircWire> cachedNormalizedWires;
    private WireGraph cachedWireGraph;
    private long cachedWiresRevision = -1;
    private GridPoint cachedSplitPoint;
    private long cachedSplitRevision = -1;
    private WireGraph cachedSplitGraph;

    public List<CircWire> normalizedWires() {
        refreshWireGraph();
        return cachedNormalizedWires;
    }

    WireGraph wireGraph() {
        refreshWireGraph();
        return cachedWireGraph;
    }

    private void refreshWireGraph() {
        if (cachedWireGraph != null && cachedWiresRevision == revision) return;
        Set<GridPoint> ports = allPorts();
        cachedNormalizedWires = List.copyOf(WireNormalizer.normalize(state.wires(), ports));
        cachedWireGraph = new WireGraph(cachedNormalizedWires, ports);
        cachedWiresRevision = revision;
    }

    private void trimCaches() {
        int limit = 4 * state.components().size() + 512;
        if (portCache.size() > limit) portCache.keySet().retainAll(new java.util.HashSet<>(state.components()));
        if (boundsCache.size() > limit) boundsCache.keySet().retainAll(new java.util.HashSet<>(state.components()));
    }

    private Set<GridPoint> cachedAllPorts;
    private Map<GridPoint, Integer> cachedPortCounts;
    private Map<GridPoint, TwoPointOutput> cachedTwoPointOutputs;
    private long cachedAllPortsRevision = -1;

    public Set<GridPoint> allPorts() {
        refreshPorts();
        return cachedAllPorts;
    }

    private void refreshPorts() {
        if (cachedAllPorts != null && cachedAllPortsRevision == revision) return;
        Map<GridPoint, Integer> counts = new LinkedHashMap<>();
        Map<GridPoint, TwoPointOutput> twoPointOutputs = new LinkedHashMap<>();
        for (CircComponent component : state.components()) {
            List<GridPoint> ports = portsOf(component);
            for (GridPoint port : ports) counts.merge(port, 1, Integer::sum);
            ComponentGeometry.twoPointOutput(component, ports).ifPresent(output -> {
                twoPointOutputs.put(output.first(), output);
                twoPointOutputs.put(output.second(), output);
            });
        }
        cachedAllPorts = java.util.Collections.unmodifiableSet(counts.keySet());
        cachedPortCounts = counts;
        cachedTwoPointOutputs = twoPointOutputs;
        cachedAllPortsRevision = revision;
    }

    /** Whether a wire, or the port of another component, meets the port that a component of the circuit has on this point. */
    public boolean isPortConnected(GridPoint port) {
        refreshPorts();
        return cachedPortCounts.getOrDefault(port, 0) > 1 || wireGraph().degree(port) > 0;
    }

    /** The output that a compact gate gives on this point and on a second one, or null when the point is not such a point. */
    public TwoPointOutput twoPointOutputAt(GridPoint point) {
        refreshPorts();
        return cachedTwoPointOutputs.get(point);
    }

    /** The point from which a wire takes the output whose tip is within the radius, the nearer of its two; null when no tip is that close. */
    public GridPoint outputPointByTipNear(double x, double y, double radius) {
        refreshPorts();
        for (TwoPointOutput output : cachedTwoPointOutputs.values()) {
            GridPoint tip = output.tip();
            if (Math.hypot(tip.x() - x, tip.y() - y) <= radius) return output.nearerTo(x, y, output.first());
        }
        return null;
    }

    /**
     * Where a wire dragged from an output point to the end really starts. While nothing takes the output of a compact
     * gate, either of its two points will do: the wire leaves from the one that is nearer to where it goes.
     */
    public GridPoint wireStartTowards(GridPoint pressed, GridPoint end) {
        TwoPointOutput output = twoPointOutputAt(pressed);
        if (output == null || isPortConnected(output.first()) || isPortConnected(output.second())) return pressed;
        return output.nearerTo(end.x(), end.y(), pressed);
    }

    public CircComponent addComponent(ComponentKind kind, GridPoint location, Map<String, String> overrides) {
        Map<String, String> attributes = new LinkedHashMap<>(overrides);
        if (kind.isPin() && attributes.getOrDefault("label", "").isEmpty()) attributes.put("label", nextPinLabel(kind == ComponentPalette.OUTPUT_PIN));
        CircComponent created = kind.create(location, attributes);
        List<CircComponent> components = new ArrayList<>(state.components());
        components.add(created);
        apply(components, state.wires());
        return created;
    }

    public CircComponent add(CircComponent component) {
        List<CircComponent> components = new ArrayList<>(state.components());
        components.add(component);
        apply(components, state.wires());
        return component;
    }

    public void addWirePath(List<GridPoint> path) {
        List<CircWire> wires = new ArrayList<>(state.wires());
        for (int index = 0; index + 1 < path.size(); index++) {
            GridPoint from = path.get(index);
            GridPoint to = path.get(index + 1);
            if (!from.equals(to) && (from.x() == to.x() || from.y() == to.y())) wires.add(new CircWire(from, to));
        }
        apply(state.components(), wires);
    }

    public void delete(Collection<CircComponent> components, Collection<CircWire> wires) {
        List<CircComponent> remainingComponents = new ArrayList<>(state.components());
        remainingComponents.removeAll(components);
        List<CircWire> remainingWires = new ArrayList<>(state.wires());
        remainingWires.removeAll(wires);
        apply(remainingComponents, remainingWires);
    }

    public record MovePlan(Map<CircComponent, CircComponent> components, List<CircWire> keptWires, List<CircWire> addedWires,
                           List<CircWire> movedSelectedWires, CircComponent collision, int unrouted) {
        public boolean blocked() {
            return collision != null;
        }
    }

    private record Reroute(GridPoint fixed, GridPoint moving, int network, List<CircWire> original) {
    }

    public MovePlan planMove(Collection<CircComponent> components, Collection<CircWire> selectedWires, int deltaX, int deltaY) {
        GridPoint delta = new GridPoint(deltaX, deltaY);
        Map<CircComponent, CircComponent> movedComponents = new LinkedHashMap<>();
        for (CircComponent component : components) movedComponents.put(component, withLocation(component, component.location().plus(delta)));
        if (deltaX == 0 && deltaY == 0) return new MovePlan(movedComponents, state.wires(), List.of(), List.of(), null, 0);
        CircComponent collision = findOverlap(movedComponents.values(), movedComponents.keySet());

        List<CircWire> wires = normalizedWires();
        WireGraph graph = wireGraph();
        Set<GridPoint> movingPoints = new HashSet<>();
        for (CircComponent component : movedComponents.keySet()) movingPoints.addAll(portsOf(component));
        Set<GridPoint> fixedPorts = new HashSet<>();
        for (CircComponent component : state.components()) if (!movedComponents.containsKey(component)) fixedPorts.addAll(portsOf(component));
        Set<CircWire> selectedPieces = new HashSet<>();
        for (CircWire piece : wires) {
            for (CircWire selected : selectedWires) {
                if (WireGeometry.covers(selected, piece)) {
                    selectedPieces.add(piece);
                    break;
                }
            }
        }
        for (CircWire piece : selectedPieces) {
            movingPoints.add(piece.from());
            movingPoints.add(piece.to());
        }

        Set<CircWire> translated = new LinkedHashSet<>(selectedPieces);
        for (Set<CircWire> network : graph.networks()) {
            boolean anchored = false;
            boolean touched = false;
            for (CircWire wire : network) {
                for (GridPoint end : new GridPoint[]{wire.from(), wire.to()}) {
                    anchored |= fixedPorts.contains(end);
                    touched |= movingPoints.contains(end);
                }
            }
            if (touched && !anchored) translated.addAll(network);
        }
        Set<CircWire> handled = new HashSet<>(translated);
        List<Reroute> reroutes = new ArrayList<>();
        for (GridPoint start : movingPoints) {
            for (CircWire first : graph.wiresAt(start)) {
                if (handled.contains(first)) continue;
                WireGraph.Run run = graph.follow(start, first, movingPoints);
                handled.addAll(run.wires());
                GridPoint end = run.end();
                if (movingPoints.contains(end) || graph.isDeadEnd(end)) translated.addAll(run.wires());
                else reroutes.add(new Reroute(end, start.plus(delta), graph.networkOf(first), run.wires()));
            }
        }

        Set<CircWire> removed = new HashSet<>(translated);
        for (Reroute reroute : reroutes) removed.addAll(reroute.original());
        List<CircWire> added = new ArrayList<>();
        List<Integer> addedNetworks = new ArrayList<>();
        List<CircWire> movedSelected = new ArrayList<>();
        for (CircWire wire : translated) {
            CircWire moved = new CircWire(wire.from().plus(delta), wire.to().plus(delta));
            added.add(moved);
            addedNetworks.add(graph.networkOf(wire));
            if (selectedPieces.contains(wire)) movedSelected.add(moved);
        }

        Map<GridPoint, Integer> finalPortNetworks = new HashMap<>();
        Map<GridPoint, Box> finalPortBodies = new HashMap<>();
        List<Box> bodies = new ArrayList<>();
        for (CircComponent component : state.components()) {
            boolean moving = movedComponents.containsKey(component);
            Box body = moving ? boundsOf(component).translate(delta) : boundsOf(component);
            if (takesRoom(component)) bodies.add(body);
            for (GridPoint port : portsOf(component)) {
                GridPoint placed = moving ? port.plus(delta) : port;
                finalPortNetworks.putIfAbsent(placed, graph.networkAt(port));
                finalPortBodies.putIfAbsent(placed, body);
            }
        }
        int unrouted = 0;
        for (Reroute reroute : reroutes) {
            List<CircWire> foreign = new ArrayList<>();
            for (CircWire wire : wires) if (!removed.contains(wire) && graph.networkOf(wire) != reroute.network()) foreign.add(wire);
            for (int index = 0; index < added.size(); index++) if (addedNetworks.get(index) != reroute.network()) foreign.add(added.get(index));
            Set<GridPoint> blocked = new HashSet<>();
            for (Map.Entry<GridPoint, Integer> port : finalPortNetworks.entrySet()) {
                if (port.getValue() != reroute.network() || port.getValue() < 0) blocked.add(port.getKey());
            }
            int leave = outward(reroute.fixed(), finalPortBodies.get(reroute.fixed()));
            int enter = WireRouter.opposite(outward(reroute.moving(), finalPortBodies.get(reroute.moving())));
            List<CircWire> route = WireRouter.route(new WireRouter.Request(reroute.fixed(), reroute.moving(), leave, enter, foreign, blocked, bodies));
            if (route == null) {
                unrouted++;
                removed.removeAll(reroute.original());
                continue;
            }
            for (CircWire wire : route) {
                added.add(wire);
                addedNetworks.add(reroute.network());
            }
        }
        return new MovePlan(movedComponents, keptAfterRemoving(removed), added, movedSelected, collision, unrouted);
    }

    private static int outward(GridPoint port, Box body) {
        if (body == null) return WireRouter.ANY;
        if (port.x() == body.x()) return WireRouter.WEST;
        if (port.x() == body.right()) return WireRouter.EAST;
        if (port.y() == body.y()) return WireRouter.NORTH;
        if (port.y() == body.bottom()) return WireRouter.SOUTH;
        return WireRouter.ANY;
    }

    private List<CircWire> keptAfterRemoving(Set<CircWire> removedPieces) {
        if (removedPieces.isEmpty()) return state.wires();
        List<CircWire> kept = new ArrayList<>();
        List<CircWire> pieces = normalizedWires();
        Set<CircWire> pieceSet = new HashSet<>(pieces);
        for (CircWire stored : state.wires()) {
            if (pieceSet.contains(stored)) {
                if (!removedPieces.contains(stored)) kept.add(stored);
                continue;
            }
            List<CircWire> covered = new ArrayList<>();
            boolean touched = false;
            for (CircWire piece : pieces) {
                if (!WireGeometry.covers(stored, piece)) continue;
                if (removedPieces.contains(piece)) touched = true;
                else covered.add(piece);
            }
            if (!touched) kept.add(stored);
            else kept.addAll(covered);
        }
        return kept;
    }

    public Moved move(Collection<CircComponent> components, Collection<CircWire> wires, int deltaX, int deltaY) {
        MovePlan plan = planMove(components, wires, deltaX, deltaY);
        List<CircComponent> nextComponents = new ArrayList<>();
        for (CircComponent component : state.components()) nextComponents.add(plan.components().getOrDefault(component, component));
        List<CircWire> nextWires = new ArrayList<>(plan.keptWires());
        nextWires.addAll(plan.addedWires());
        apply(nextComponents, nextWires);
        Set<CircWire> resultingWires = new LinkedHashSet<>();
        for (CircWire moved : plan.movedSelectedWires()) {
            for (CircWire candidate : state.wires()) if (WireGeometry.covers(moved, candidate)) resultingWires.add(candidate);
        }
        return new Moved(List.copyOf(plan.components().values()), List.copyOf(resultingWires));
    }

    public record Moved(List<CircComponent> components, List<CircWire> wires) {
    }

    /** What a wire drag erases, and the path it draws. */
    public record WireEdit(List<CircWire> erased, List<GridPoint> drawn) {
        static final WireEdit NOTHING = new WireEdit(List.of(), List.of());

        public boolean changesAnything() {
            return !erased.isEmpty() || drawn.size() >= 2;
        }
    }

    /**
     * What dragging a wire from start to end does. Going back over the wire the drag starts on erases it up to the
     * mouse, from an end as from the middle. From a free end or a port, going back and then turning moves the end.
     * From anywhere else on a wire, the new wire leaves across it rather than over it.
     */
    public WireEdit wireEdit(GridPoint start, GridPoint end, boolean horizontalFirst) {
        if (start.equals(end)) return WireEdit.NOTHING;
        WireGraph graph = wireGraphSplitAt(start);
        List<CircWire> backOver = graph.stretchAlongRun(start, end);
        if (!backOver.isEmpty()) return new WireEdit(backOver, List.of());
        List<GridPoint> path = route(start, end, horizontalFirst);
        List<GridPoint> otherPath = route(start, end, !horizontalFirst);
        GridPoint leaves = graph.leavesRunAt(path);
        GridPoint otherLeaves = graph.leavesRunAt(otherPath);
        boolean endOfWire = graph.isDeadEnd(start) || (allPorts().contains(start) && graph.degree(start) > 0);
        if (!endOfWire) return new WireEdit(List.of(), !leaves.equals(start) && otherLeaves.equals(start) ? otherPath : path);
        if (leaves.equals(start) && !otherLeaves.equals(start) && graph.isDeadEnd(start)) {
            path = otherPath;
            leaves = otherLeaves;
        }
        if (leaves.equals(start)) return new WireEdit(List.of(), path);
        return new WireEdit(graph.stretchAlongRun(start, leaves), remainderFrom(path, leaves));
    }

    public void applyWireEdit(WireEdit edit) {
        if (!edit.changesAnything()) return;
        List<CircWire> next = new ArrayList<>();
        for (CircWire wire : normalizedWires()) next.addAll(WireGeometry.minus(wire, edit.erased()));
        for (int index = 0; index + 1 < edit.drawn().size(); index++) {
            GridPoint from = edit.drawn().get(index);
            GridPoint to = edit.drawn().get(index + 1);
            if (!from.equals(to) && (from.x() == to.x() || from.y() == to.y())) next.add(new CircWire(from, to));
        }
        apply(state.components(), next);
    }

    public static List<GridPoint> route(GridPoint start, GridPoint end, boolean horizontalFirst) {
        if (end.equals(start)) return List.of(start);
        if (end.x() == start.x() || end.y() == start.y()) return List.of(start, end);
        GridPoint corner = horizontalFirst ? new GridPoint(end.x(), start.y()) : new GridPoint(start.x(), end.y());
        return List.of(start, corner, end);
    }

    private static List<GridPoint> remainderFrom(List<GridPoint> path, GridPoint from) {
        List<GridPoint> rest = new ArrayList<>(List.of(from));
        boolean reached = false;
        for (int index = 0; index + 1 < path.size(); index++) {
            GridPoint legEnd = path.get(index + 1);
            if (!reached) reached = WireGeometry.contains(new CircWire(path.get(index), legEnd), from);
            if (reached && !legEnd.equals(from)) rest.add(legEnd);
        }
        return rest.size() >= 2 ? rest : List.of();
    }

    public List<CircWire> retraction(GridPoint start, GridPoint end) {
        return wireGraphSplitAt(start).stretchAlongRun(start, end);
    }

    public boolean retract(GridPoint start, GridPoint end) {
        List<CircWire> erased = retraction(start, end);
        if (erased.isEmpty()) return false;
        applyWireEdit(new WireEdit(erased, List.of()));
        return true;
    }

    /** The wire graph, with the wire that passes through the point cut there so that a drag can start in its middle. */
    private WireGraph wireGraphSplitAt(GridPoint point) {
        WireGraph graph = wireGraph();
        if (graph.degree(point) > 0) return graph;
        if (point.equals(cachedSplitPoint) && cachedSplitRevision == revision) return cachedSplitGraph;
        List<CircWire> split = new ArrayList<>();
        boolean inside = false;
        for (CircWire wire : normalizedWires()) {
            if (WireGeometry.containsInInterior(wire, point)) {
                split.add(new CircWire(wire.from(), point));
                split.add(new CircWire(point, wire.to()));
                inside = true;
            } else {
                split.add(wire);
            }
        }
        cachedSplitPoint = point;
        cachedSplitRevision = revision;
        cachedSplitGraph = inside ? new WireGraph(split, allPorts()) : graph;
        return cachedSplitGraph;
    }

    public List<CircComponent> paste(Collection<CircComponent> components, Collection<CircWire> wires, int deltaX, int deltaY) {
        List<CircComponent> nextComponents = new ArrayList<>(state.components());
        List<CircComponent> pasted = new ArrayList<>();
        Set<String> usedLabels = pinLabels();
        for (CircComponent component : components) {
            CircComponent copy = withLocation(component, component.location().plus(new GridPoint(deltaX, deltaY)));
            ComponentKind kind = ComponentPalette.kindOf(copy);
            if (kind != null && kind.isPin()) {
                String label = copy.attributes().getOrDefault("label", "").trim();
                if (label.isEmpty() || usedLabels.contains(label)) {
                    label = freePinLabel(kind == ComponentPalette.OUTPUT_PIN, usedLabels);
                    copy = withAttribute(copy, "label", label);
                }
                usedLabels.add(label);
            }
            nextComponents.add(copy);
            pasted.add(copy);
        }
        List<CircWire> nextWires = new ArrayList<>(state.wires());
        for (CircWire wire : wires) {
            nextWires.add(new CircWire(wire.from().plus(new GridPoint(deltaX, deltaY)), wire.to().plus(new GridPoint(deltaX, deltaY))));
        }
        apply(nextComponents, nextWires);
        return pasted;
    }

    public GridPoint pasteOffset(Collection<CircComponent> components, Collection<CircWire> wires) {
        Box area = null;
        for (CircComponent component : components) area = area == null ? boundsOf(component) : area.union(boundsOf(component));
        for (CircWire wire : wires) area = area == null ? WireGeometry.bounds(wire) : area.union(WireGeometry.bounds(wire));
        if (area == null) return new GridPoint(20, 20);
        int firstStep = (area.height() + 19) / 10 * 10;
        for (int down = firstStep; down <= firstStep + 2000; down += 10) {
            List<CircComponent> shifted = new ArrayList<>();
            for (CircComponent component : components) shifted.add(withLocation(component, component.location().plus(new GridPoint(0, down))));
            if (findOverlap(shifted, List.of()) == null) return new GridPoint(0, down);
        }
        return new GridPoint(20, 20);
    }

    public Map<CircComponent, CircComponent> attributeChange(Collection<CircComponent> targets, String attribute, String value) {
        Map<CircComponent, CircComponent> replaced = new LinkedHashMap<>();
        for (CircComponent target : targets) replaced.put(target, adjusted(withAttribute(target, attribute, value), attribute));
        return replaced;
    }

    public Map<CircComponent, CircComponent> rotationChange(Collection<CircComponent> targets) {
        Map<CircComponent, CircComponent> replaced = new LinkedHashMap<>();
        for (CircComponent target : targets) {
            ComponentKind kind = ComponentPalette.editedKindOf(target);
            if (kind == null || kind.attribute("facing").isEmpty()) {
                replaced.put(target, target);
                continue;
            }
            Facing current = ComponentGeometry.facing(target, ComponentGeometry.logisimDefaultFacing(kind));
            replaced.put(target, withAttribute(target, "facing", clockwise(current).logisimName()));
        }
        return replaced;
    }

    public List<CircComponent> replaceComponents(Map<CircComponent, CircComponent> replaced) {
        List<CircComponent> next = new ArrayList<>();
        for (CircComponent component : state.components()) next.add(replaced.getOrDefault(component, component));
        apply(next, state.wires());
        return List.copyOf(replaced.values());
    }

    public List<CircComponent> setAttribute(Collection<CircComponent> targets, String attribute, String value) {
        return replaceComponents(attributeChange(targets, attribute, value));
    }

    public List<CircComponent> rotateClockwise(Collection<CircComponent> targets) {
        return replaceComponents(rotationChange(targets));
    }

    public void replaceAll(CircuitDocument source) {
        apply(source.components(), source.wires());
    }

    public Set<String> pinLabels() {
        Set<String> labels = new HashSet<>();
        for (CircComponent component : state.components()) {
            ComponentKind kind = ComponentPalette.kindOf(component);
            if (kind != null && kind.isPin()) labels.add(component.attributes().getOrDefault("label", "").trim());
        }
        return labels;
    }

    public String nextPinLabel(boolean output) {
        return freePinLabel(output, pinLabels());
    }

    private static String freePinLabel(boolean output, Set<String> used) {
        String[] preferred = output ? new String[]{"S", "T", "U", "V", "W", "X", "Y", "Z"} : new String[]{"A", "B", "C", "D", "E", "F", "G", "H"};
        for (String candidate : preferred) if (!used.contains(candidate)) return candidate;
        return uniqueLabel(output ? "S" : "A", used);
    }

    public CircComponent pinLabelledElsewhere(String label, Collection<CircComponent> ignoring) {
        String wanted = label.trim();
        if (wanted.isEmpty()) return null;
        for (CircComponent component : state.components()) {
            if (ignoring.contains(component)) continue;
            ComponentKind kind = ComponentPalette.kindOf(component);
            if (kind != null && kind.isPin() && wanted.equals(component.attributes().getOrDefault("label", "").trim())) return component;
        }
        return null;
    }

    private static String uniqueLabel(String base, Set<String> used) {
        String stem = base.replaceAll("\\d+$", "");
        if (stem.isEmpty()) stem = base;
        for (int suffix = 1; ; suffix++) {
            String candidate = stem + suffix;
            if (!used.contains(candidate)) return candidate;
        }
    }

    public static CircComponent withLocation(CircComponent component, GridPoint location) {
        return new CircComponent(component.libraryDescriptor(), component.name(), location, component.attributes());
    }

    public static CircComponent withAttribute(CircComponent component, String attribute, String value) {
        Map<String, String> attributes = new LinkedHashMap<>(component.attributes());
        attributes.put(attribute, value);
        return new CircComponent(component.libraryDescriptor(), component.name(), component.location(), attributes);
    }

    private static CircComponent adjusted(CircComponent component, String changedAttribute) {
        if (component.isLocalSubcircuit() && changedAttribute.equals("size")
                && SubcircuitPortLayout.compactLength(component.attributes().get("size")) == 0) {
            Map<String, String> attributes = new LinkedHashMap<>(component.attributes());
            attributes.remove("size");
            return new CircComponent(component.libraryDescriptor(), component.name(), component.location(), attributes);
        }
        ComponentKind kind = ComponentPalette.kindOf(component);
        if (kind == null) return component;
        if (changedAttribute.equals(MinimalVariant.ATTRIBUTE) && !MinimalVariant.isChosen(component.attributes())) {
            Map<String, String> attributes = new LinkedHashMap<>(component.attributes());
            attributes.remove(MinimalVariant.ATTRIBUTE);
            return new CircComponent(component.libraryDescriptor(), component.name(), component.location(), attributes);
        }
        if (kind.shape() == ComponentKind.Shape.SPLITTER && (changedAttribute.equals("fanout") || changedAttribute.equals("incoming"))) {
            return withSplitterDistribution(component);
        }
        return component;
    }

    static CircComponent withSplitterDistribution(CircComponent splitter) {
        int fanout = Math.max(1, Math.min(32, ComponentGeometry.integer(splitter, "fanout", 2)));
        int incoming = Math.max(1, Math.min(32, ComponentGeometry.integer(splitter, "incoming", 2)));
        Map<String, String> attributes = new LinkedHashMap<>();
        for (Map.Entry<String, String> attribute : splitter.attributes().entrySet()) {
            if (!attribute.getKey().matches("bit\\d+")) attributes.put(attribute.getKey(), attribute.getValue());
        }
        int[] endOfBit = logisimDistribution(fanout, incoming);
        for (int bit = 0; bit < incoming; bit++) attributes.put("bit" + bit, String.valueOf(endOfBit[bit] - 1));
        return new CircComponent(splitter.libraryDescriptor(), splitter.name(), splitter.location(), attributes);
    }

    // Logisim's SplitterAttributes.computeDistribution: the 1-based end of every bit, ascending.
    static int[] logisimDistribution(int fanout, int bits) {
        int[] endOfBit = new int[bits];
        if (fanout >= bits) {
            for (int bit = 0; bit < bits; bit++) endOfBit[bit] = bit + 1;
            return endOfBit;
        }
        int threadsPerEnd = bits / fanout;
        int endsWithExtra = bits % fanout;
        int currentEnd = -1;
        int leftInEnd = 0;
        for (int bit = 0; bit < bits; bit++) {
            if (leftInEnd == 0) {
                currentEnd++;
                leftInEnd = threadsPerEnd;
                if (endsWithExtra > 0) {
                    leftInEnd++;
                    endsWithExtra--;
                }
            }
            endOfBit[bit] = 1 + currentEnd;
            leftInEnd--;
        }
        return endOfBit;
    }

    private static Facing clockwise(Facing facing) {
        return switch (facing) {
            case EAST -> Facing.SOUTH;
            case SOUTH -> Facing.WEST;
            case WEST -> Facing.NORTH;
            case NORTH -> Facing.EAST;
        };
    }

    private static List<CircComponent> dedupe(List<CircComponent> components) {
        return List.copyOf(new LinkedHashSet<>(components));
    }

    private static boolean sameContent(State first, State second) {
        return first.components().equals(second.components()) && new HashSet<>(first.wires()).equals(new HashSet<>(second.wires()));
    }
}
