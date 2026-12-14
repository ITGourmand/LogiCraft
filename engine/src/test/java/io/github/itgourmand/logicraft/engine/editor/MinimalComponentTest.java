package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinimalComponentTest {
    private static final GridPoint LOCATION = new GridPoint(200, 100);
    private static final Map<String, Integer> KEPT_PORTS = Map.of(
            "d_flip_flop", 3, "t_flip_flop", 2, "jk_flip_flop", 4, "sr_flip_flop", 4,
            "register", 3, "counter", 2,
            "adder", 3, "subtractor", 3, "multiplier", 3, "divider", 3);

    private static Map<String, String> minimal() {
        return Map.of("minimal", "true");
    }

    @Test
    void aMinimalComponentKeepsItsPinsWhereLogisimPutsThemAndHoldsThemOnItsEdges() throws Exception {
        for (Map.Entry<String, Integer> expected : KEPT_PORTS.entrySet()) {
            ComponentKind kind = ComponentPalette.byId(expected.getKey());
            assertTrue(kind.attribute("minimal").isPresent(), expected.getKey());
            CircuitDocument fullDocument = CircuitDocument.empty();
            List<GridPoint> fullPorts = fullDocument.portsOf(fullDocument.addComponent(kind, LOCATION, Map.of()));
            CircuitDocument minimalDocument = CircuitDocument.empty();
            CircComponent component = minimalDocument.addComponent(kind, LOCATION, minimal());
            List<GridPoint> kept = minimalDocument.portsOf(component);
            assertEquals(expected.getValue(), kept.size(), expected.getKey());
            assertTrue(fullPorts.containsAll(kept), expected.getKey() + " " + kept + " within " + fullPorts);
            Box bounds = minimalDocument.boundsOf(component);
            Box fullBounds = fullDocument.boundsOf(fullDocument.components().get(0));
            assertTrue(bounds.height() < fullBounds.height(), expected.getKey() + " is smaller: " + bounds);
            for (GridPoint port : kept) {
                boolean onEdge = port.x() == bounds.x() || port.x() == bounds.right() || port.y() == bounds.y() || port.y() == bounds.bottom();
                assertTrue(onEdge && bounds.contains(port.x(), port.y(), 0), expected.getKey() + " " + port + " on " + bounds);
            }
        }
        assertTrue(ComponentPalette.byId("negator").attribute("minimal").isEmpty());
    }

    private record Running(CircuitDefinition definition, CircuitSimulation simulation) {
    }

    private static Running simulate(CircuitDocument document) throws Exception {
        CircuitDefinition definition = CircuitDefinition.fromProject(document.project(), document.circuitName());
        return new Running(definition, definition.newSimulation());
    }

    private static void set(Running running, String pin, int width, int value) {
        running.simulation().setInput(running.definition().findPin(pin).orElseThrow(), LogicValue.known(width, value));
        assertEquals(CircuitSimulation.PropagationOutcome.STABLE, running.simulation().propagate());
    }

    private static LogicValue read(Running running, String pin) {
        return running.simulation().readPin(running.definition().findPin(pin).orElseThrow());
    }

    private static void input(CircuitDocument document, GridPoint at, String label, int width, String facing) {
        document.addComponent(ComponentPalette.INPUT_PIN, at, Map.of("width", String.valueOf(width), "label", label, "facing", facing));
    }

    private static void output(CircuitDocument document, GridPoint at, String label, int width) {
        document.addComponent(ComponentPalette.OUTPUT_PIN, at, Map.of("width", String.valueOf(width), "label", label, "facing", "west"));
    }

    @Test
    void aMinimalDFlipFlopStoresDOnTheClockEdge() throws Exception {
        CircuitDocument document = CircuitDocument.empty();
        document.addComponent(ComponentPalette.byId("d_flip_flop"), LOCATION, minimal());
        input(document, new GridPoint(160, 120), "D", 1, "east");
        input(document, new GridPoint(160, 100), "CLK", 1, "east");
        output(document, LOCATION, "Q", 1);
        Running simulation = simulate(document);
        set(simulation, "CLK", 1, 0);
        set(simulation, "D", 1, 1);
        assertEquals(LogicValue.FALSE, read(simulation, "Q"));
        set(simulation, "CLK", 1, 1);
        assertEquals(LogicValue.TRUE, read(simulation, "Q"));
        set(simulation, "D", 1, 0);
        assertEquals(LogicValue.TRUE, read(simulation, "Q"), "held until the next edge");
        set(simulation, "CLK", 1, 0);
        set(simulation, "CLK", 1, 1);
        assertEquals(LogicValue.FALSE, read(simulation, "Q"));
    }

    @Test
    void aMinimalTFlipFlopTogglesOnEachEdgeOfItsOnlyInput() throws Exception {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent flipFlop = document.addComponent(ComponentPalette.byId("t_flip_flop"), LOCATION, minimal());
        assertEquals(List.of(new GridPoint(160, 100), LOCATION), document.portsOf(flipFlop));
        input(document, new GridPoint(160, 100), "IN", 1, "east");
        output(document, LOCATION, "Q", 1);
        Running simulation = simulate(document);
        set(simulation, "IN", 1, 0);
        int expected = 0;
        for (int edge = 0; edge < 4; edge++) {
            set(simulation, "IN", 1, 1);
            expected ^= 1;
            assertEquals(LogicValue.known(1, expected), read(simulation, "Q"), "edge " + edge);
            set(simulation, "IN", 1, 0);
            assertEquals(LogicValue.known(1, expected), read(simulation, "Q"), "after edge " + edge);
        }
    }

    @Test
    void minimalArithmeticGivesOnlyTheResult() throws Exception {
        int[][] cases = {{200, 100, 44}, {7, 9, 254}, {13, 11, 143}, {200, 7, 28}};
        String[] kinds = {"adder", "subtractor", "multiplier", "divider"};
        for (int index = 0; index < kinds.length; index++) {
            CircuitDocument document = CircuitDocument.empty();
            document.addComponent(ComponentPalette.byId(kinds[index]), LOCATION, minimal());
            input(document, new GridPoint(160, 90), "A", 8, "east");
            input(document, new GridPoint(160, 110), "B", 8, "east");
            output(document, LOCATION, "OUT", 8);
            Running simulation = simulate(document);
            set(simulation, "A", 8, cases[index][0]);
            set(simulation, "B", 8, cases[index][1]);
            assertEquals(LogicValue.known(8, cases[index][2]), read(simulation, "OUT"), kinds[index]);
        }
    }

    @Test
    void aMinimalRegisterAndCounterKeepOnlyTheirClockAndValue() throws Exception {
        CircuitDocument document = CircuitDocument.empty();
        document.addComponent(ComponentPalette.byId("register"), LOCATION, minimal());
        input(document, new GridPoint(170, 100), "D", 8, "east");
        input(document, new GridPoint(180, 120), "CLK", 1, "north");
        output(document, LOCATION, "Q", 8);
        GridPoint counterAt = new GridPoint(200, 200);
        document.addComponent(ComponentPalette.byId("counter"), counterAt, minimal());
        input(document, new GridPoint(180, 220), "TICK", 1, "north");
        output(document, counterAt, "COUNT", 8);
        Running simulation = simulate(document);
        set(simulation, "CLK", 1, 0);
        set(simulation, "TICK", 1, 0);
        set(simulation, "D", 8, 0x5A);
        assertEquals(LogicValue.known(8, 0), read(simulation, "Q"));
        set(simulation, "CLK", 1, 1);
        assertEquals(LogicValue.known(8, 0x5A), read(simulation, "Q"));
        for (int tick = 1; tick <= 3; tick++) {
            set(simulation, "TICK", 1, 1);
            set(simulation, "TICK", 1, 0);
            assertEquals(LogicValue.known(8, tick), read(simulation, "COUNT"));
        }
    }

    @Test
    void theFullFormTakesTheAttributeOutOfTheFile() throws Exception {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent flipFlop = document.addComponent(ComponentPalette.byId("d_flip_flop"), LOCATION, minimal());
        assertTrue(document.toCircXml().contains("<a name=\"minimal\" val=\"true\"/>"), document.toCircXml());
        CircComponent full = document.attributeChange(List.of(flipFlop), "minimal", "false").get(flipFlop);
        assertTrue(!full.attributes().containsKey("minimal"), full.attributes().toString());
        assertEquals(7, CircuitDocument.empty().portsOf(full).size());
    }
}
