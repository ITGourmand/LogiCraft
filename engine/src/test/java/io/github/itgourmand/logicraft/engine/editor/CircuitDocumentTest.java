package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CircuitDocumentTest {
    public static CircuitDocument halfAdder() {
        CircuitDocument document = CircuitDocument.empty();
        Map<String, String> oneBit = Map.of("width", "1");
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 90), oneBit);
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 210), oneBit);
        document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(340, 110), Map.of("width", "1", "label", "S"));
        document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(340, 190), Map.of("width", "1", "label", "C"));
        document.addComponent(ComponentPalette.byId("xor_gate"), new GridPoint(260, 110), Map.of());
        document.addComponent(ComponentPalette.byId("and_gate"), new GridPoint(260, 190), Map.of());
        document.addWirePath(List.of(new GridPoint(100, 90), new GridPoint(200, 90)));
        document.addWirePath(List.of(new GridPoint(150, 90), new GridPoint(150, 170), new GridPoint(210, 170)));
        document.addWirePath(List.of(new GridPoint(100, 210), new GridPoint(210, 210)));
        document.addWirePath(List.of(new GridPoint(130, 210), new GridPoint(130, 130), new GridPoint(200, 130)));
        document.addWirePath(List.of(new GridPoint(260, 110), new GridPoint(340, 110)));
        document.addWirePath(List.of(new GridPoint(260, 190), new GridPoint(340, 190)));
        return document;
    }

    @Test
    void aDrawnHalfAdderAddsAndSurvivesTheCircFile() throws Exception {
        CircuitDocument document = halfAdder();
        for (String xml : new String[]{null, document.toCircXml()}) {
            CircuitDefinition definition = xml == null
                    ? CircuitDefinition.fromProject(document.project(), document.circuitName())
                    : CircuitDefinition.load(xml);
            CircuitSimulation simulation = definition.newSimulation();
            PinDescriptor a = definition.findPin("A").orElseThrow();
            PinDescriptor b = definition.findPin("B").orElseThrow();
            for (int first = 0; first <= 1; first++) {
                for (int second = 0; second <= 1; second++) {
                    simulation.setInput(a, LogicValue.known(1, first));
                    simulation.setInput(b, LogicValue.known(1, second));
                    assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
                    assertEquals(LogicValue.known(1, first ^ second), simulation.readPin(definition.findPin("S").orElseThrow()));
                    assertEquals(LogicValue.known(1, first & second), simulation.readPin(definition.findPin("C").orElseThrow()));
                    LocationReading onWire = simulation.readLocation(new GridPoint(150, 170));
                    assertEquals(LocationReading.of(LogicValue.known(1, second)), simulation.readLocation(new GridPoint(130, 130)));
                    assertEquals(LocationReading.of(LogicValue.known(1, first)), onWire);
                }
            }
        }
    }

    @Test
    void pinsAreLabelledInOrderAndUndoRedoWalkTheHistory() {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent first = document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(0, 0), Map.of());
        CircComponent second = document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(0, 40), Map.of());
        CircComponent output = document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(100, 0), Map.of());
        assertEquals("A", first.attributes().get("label"));
        assertEquals("B", second.attributes().get("label"));
        assertEquals("S", output.attributes().get("label"));
        assertEquals("4", first.attributes().get("width"));
        assertTrue(document.isModified());
        document.undo();
        assertEquals(2, document.components().size());
        document.redo();
        assertEquals(3, document.components().size());
        document.markSaved();
        assertTrue(!document.isModified());
        document.undo();
        assertTrue(document.isModified());
    }

    @Test
    void moveKeepsWiresAttachedWhenSelectedTogether() {
        CircuitDocument document = halfAdder();
        CircuitDocument.Moved moved = document.move(document.components(), document.wires(), 30, -20);
        assertEquals(6, moved.components().size());
        assertEquals(document.wires().size(), moved.wires().size());
        assertTrue(document.components().stream().anyMatch(component -> component.location().equals(new GridPoint(130, 70))));
    }

    @Test
    void movingAGateDragsItsWiresAndTheCircuitStillWorks() throws Exception {
        CircuitDocument document = halfAdder();
        CircComponent xor = document.components().stream().filter(component -> component.name().equals("XOR Gate")).findFirst().orElseThrow();
        document.move(List.of(xor), List.of(), 20, -30);
        assertTrue(document.components().stream().anyMatch(component -> component.location().equals(new GridPoint(280, 80))));
        for (GridPoint port : document.portsOf(document.components().stream().filter(component -> component.name().equals("XOR Gate")).findFirst().orElseThrow())) {
            assertTrue(document.wires().stream().anyMatch(wire -> wire.from().equals(port) || wire.to().equals(port)), "port " + port + " lost its wire");
        }
        for (var wire : document.wires()) assertTrue(wire.from().x() == wire.to().x() || wire.from().y() == wire.to().y(), "diagonal wire " + wire);
        CircuitDefinition definition = CircuitDefinition.fromProject(document.project(), document.circuitName());
        CircuitSimulation simulation = definition.newSimulation();
        for (int first = 0; first <= 1; first++) {
            for (int second = 0; second <= 1; second++) {
                simulation.setInput(definition.findPin("A").orElseThrow(), LogicValue.known(1, first));
                simulation.setInput(definition.findPin("B").orElseThrow(), LogicValue.known(1, second));
                assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
                assertEquals(LogicValue.known(1, first ^ second), simulation.readPin(definition.findPin("S").orElseThrow()));
                assertEquals(LogicValue.known(1, first & second), simulation.readPin(definition.findPin("C").orElseThrow()));
            }
        }
    }

    @Test
    void reroutedWiresNeverJoinSeparateNets() throws Exception {
        for (String gate : new String[]{"XOR Gate", "AND Gate", "Pin"})
        for (int deltaX = -60; deltaX <= 80; deltaX += 10) {
            for (int deltaY = -80; deltaY <= 80; deltaY += 10) {
                CircuitDocument document = halfAdder();
                CircComponent xor = document.components().stream().filter(component -> component.name().equals(gate)).findFirst().orElseThrow();
                boolean droppedOnForeignWire = false;
                for (GridPoint port : document.portsOf(xor)) {
                    GridPoint target = port.plus(new GridPoint(deltaX, deltaY));
                    for (var wire : document.wires()) {
                        boolean attached = wire.from().equals(port) || wire.to().equals(port);
                        if (!attached && WireGeometry.contains(wire, target)) droppedOnForeignWire = true;
                    }
                }
                if (droppedOnForeignWire) continue;
                document.move(List.of(xor), List.of(), deltaX, deltaY);
                CircuitDefinition definition = CircuitDefinition.fromProject(document.project(), document.circuitName());
                CircuitSimulation simulation = definition.newSimulation();
                for (int first = 0; first <= 1; first++) {
                    for (int second = 0; second <= 1; second++) {
                        simulation.setInput(definition.findPin("A").orElseThrow(), LogicValue.known(1, first));
                        simulation.setInput(definition.findPin("B").orElseThrow(), LogicValue.known(1, second));
                        simulation.propagate();
                        String where = gate + " moved (" + deltaX + "," + deltaY + ") A=" + first + " B=" + second;
                        assertEquals(LogicValue.known(1, first & second), simulation.readPin(definition.findPin("C").orElseThrow()), where);
                        assertEquals(LogicValue.known(1, first ^ second), simulation.readPin(definition.findPin("S").orElseThrow()), where);
                    }
                }
            }
        }
    }

    @Test
    void aStraightMoveOnlyStretchesTheWire() {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent pin = document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1"));
        document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(300, 100), Map.of("width", "1"));
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(300, 100)));
        document.move(List.of(pin), List.of(), -40, 0);
        assertEquals(List.of(new CircWire(new GridPoint(60, 100), new GridPoint(300, 100))), document.wires());
        document.undo();
        assertEquals(new GridPoint(100, 100), document.wires().get(0).from());
    }

    @Test
    void draggingBackAlongAWireShortensOrRemovesIt() {
        CircuitDocument document = CircuitDocument.empty();
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(200, 100)));
        assertTrue(document.retraction(new GridPoint(200, 100), new GridPoint(240, 100)).isEmpty());
        assertTrue(document.retract(new GridPoint(200, 100), new GridPoint(150, 100)));
        assertEquals(List.of(new CircWire(new GridPoint(100, 100), new GridPoint(150, 100))), document.wires());
        assertTrue(document.retract(new GridPoint(100, 100), new GridPoint(180, 100)));
        assertTrue(document.wires().isEmpty());
    }

    @Test
    void draggingAlongTheMiddleOfAWireCutsThatPartOut() {
        CircuitDocument document = CircuitDocument.empty();
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(300, 100)));
        CircuitDocument.WireEdit edit = document.wireEdit(new GridPoint(150, 100), new GridPoint(220, 100), true);
        assertEquals(List.of(new CircWire(new GridPoint(150, 100), new GridPoint(220, 100))), edit.erased());
        assertTrue(edit.drawn().isEmpty(), "nothing is drawn over the wire");
        document.applyWireEdit(edit);
        assertEquals(Set.of(new CircWire(new GridPoint(100, 100), new GridPoint(150, 100)), new CircWire(new GridPoint(220, 100), new GridPoint(300, 100))),
                Set.copyOf(document.wires()));
    }

    @Test
    void goingBackFromAFreeEndThenTurningMovesTheEnd() {
        for (boolean horizontalFirst : new boolean[]{true, false}) {
            CircuitDocument document = CircuitDocument.empty();
            document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(300, 100)));
            CircuitDocument.WireEdit edit = document.wireEdit(new GridPoint(300, 100), new GridPoint(250, 40), horizontalFirst);
            assertEquals(List.of(new CircWire(new GridPoint(300, 100), new GridPoint(250, 100))), edit.erased(), "never a hook back over the wire");
            assertEquals(List.of(new GridPoint(250, 100), new GridPoint(250, 40)), edit.drawn());
            document.applyWireEdit(edit);
            assertEquals(Set.of(new CircWire(new GridPoint(100, 100), new GridPoint(250, 100)), new CircWire(new GridPoint(250, 40), new GridPoint(250, 100))),
                    Set.copyOf(document.wires()));
        }
    }

    @Test
    void goingBackFromAPortThenTurningMovesTheWireOffThePort() {
        CircuitDocument document = CircuitDocument.empty();
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1"));
        document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(300, 100), Map.of("width", "1"));
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(300, 100)));
        CircuitDocument.WireEdit edit = document.wireEdit(new GridPoint(300, 100), new GridPoint(220, 30), true);
        document.applyWireEdit(edit);
        assertEquals(Set.of(new CircWire(new GridPoint(100, 100), new GridPoint(220, 100)), new CircWire(new GridPoint(220, 30), new GridPoint(220, 100))),
                Set.copyOf(document.wires()));

        CircuitDocument.WireEdit fromThePortUpFirst = document.wireEdit(new GridPoint(100, 100), new GridPoint(160, 40), false);
        assertTrue(fromThePortUpFirst.erased().isEmpty(), "leaving a port away from its wire draws a new wire");
        assertEquals(List.of(new GridPoint(100, 100), new GridPoint(100, 40), new GridPoint(160, 40)), fromThePortUpFirst.drawn());
    }

    @Test
    void aWireDrawnFromTheMiddleOfAnotherLeavesItAcross() {
        CircuitDocument document = CircuitDocument.empty();
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(300, 100)));
        CircuitDocument.WireEdit edit = document.wireEdit(new GridPoint(200, 100), new GridPoint(250, 40), true);
        assertTrue(edit.erased().isEmpty());
        assertEquals(List.of(new GridPoint(200, 100), new GridPoint(200, 40), new GridPoint(250, 40)), edit.drawn());
        document.applyWireEdit(edit);
        assertEquals(4, document.normalizedWires().size(), "the branch joins the wire in its middle: " + document.normalizedWires());
    }

    @Test
    void goingBackOverABendErasesBothLegs() {
        CircuitDocument document = CircuitDocument.empty();
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(200, 100), new GridPoint(200, 160)));
        GridPoint bottom = new GridPoint(200, 160);
        assertEquals(2, document.retraction(bottom, new GridPoint(150, 100)).size());
        assertEquals(1, document.retraction(bottom, new GridPoint(200, 120)).size());
        assertTrue(document.retraction(bottom, new GridPoint(150, 160)).isEmpty());
        assertTrue(document.retract(bottom, new GridPoint(150, 100)));
        assertEquals(List.of(new CircWire(new GridPoint(100, 100), new GridPoint(150, 100))), document.wires());
        assertTrue(document.retract(new GridPoint(150, 100), new GridPoint(100, 100)));
        assertTrue(document.wires().isEmpty());
    }

    @Test
    void movingAGateAwayAndBackLeavesNoDetour() {
        CircuitDocument document = CircuitDocument.empty();
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1"));
        CircComponent gate = document.addComponent(ComponentPalette.byId("and_gate"), new GridPoint(300, 120), Map.of());
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(250, 100)));
        int[][] moves = {{20, -40}, {30, 50}, {-50, 30}, {0, -40}};
        for (int[] move : moves) {
            gate = document.move(List.of(gate), List.of(), move[0], move[1]).components().get(0);
            for (CircWire wire : document.wires()) assertTrue(wire.from().x() == wire.to().x() || wire.from().y() == wire.to().y());
            assertTrue(document.wires().size() <= 3, "a run is redrawn, not patched: " + document.wires());
        }
        assertEquals(new GridPoint(300, 120), gate.location());
        assertEquals(List.of(new CircWire(new GridPoint(100, 100), new GridPoint(250, 100))), document.wires());
    }

    @Test
    void aRerouteLeavesAndEntersPortsStraight() {
        CircuitDocument document = CircuitDocument.empty();
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1"));
        CircComponent gate = document.addComponent(ComponentPalette.byId("and_gate"), new GridPoint(300, 120), Map.of());
        document.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(250, 100)));
        document.move(List.of(gate), List.of(), 0, 60);
        List<CircWire> wires = document.wires();
        assertEquals(3, wires.size(), "a Z with its bend in the middle: " + wires);
        assertTrue(wires.stream().anyMatch(wire -> wire.equals(new CircWire(new GridPoint(100, 100), new GridPoint(170, 100)))
                || wire.equals(new CircWire(new GridPoint(100, 100), new GridPoint(180, 100)))), wires.toString());
    }

    @Test
    void splitterFanoutRewritesItsBitMapLikeLogisim() {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent splitter = document.addComponent(ComponentPalette.byId("splitter"), new GridPoint(50, 50), Map.of());
        CircComponent wider = document.setAttribute(List.of(splitter), "incoming", "8").get(0);
        CircComponent spread = document.setAttribute(List.of(wider), "fanout", "3").get(0);
        assertEquals("0", spread.attributes().get("bit0"));
        assertEquals("0", spread.attributes().get("bit2"));
        assertEquals("1", spread.attributes().get("bit3"));
        assertEquals("2", spread.attributes().get("bit7"));
        assertEquals(4, document.portsOf(spread).size());
    }

    @Test
    void pastedPinsGetFreshLabels() {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent pin = document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(0, 0), Map.of());
        List<CircComponent> pasted = document.paste(List.of(pin), List.of(), 20, 20);
        assertEquals("B", pasted.get(0).attributes().get("label"));
        CircComponent output = document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(100, 0), Map.of());
        assertEquals("U", document.paste(List.of(output, output), List.of(), 0, 40).get(1).attributes().get("label"));
    }

    @Test
    void everyPaletteComponentHasPortsAndBounds() {
        CircuitDocument document = CircuitDocument.empty();
        for (ComponentKind kind : ComponentPalette.placeableKinds()) {
            CircComponent component = kind.create(new GridPoint(200, 200), Map.of());
            Box bounds = document.boundsOf(component);
            assertTrue(bounds.width() > 0 && bounds.height() > 0, kind.id());
            assertTrue(bounds.x() % 10 == 0 && bounds.y() % 10 == 0 && bounds.width() % 10 == 0 && bounds.height() % 10 == 0,
                    kind.id() + " body off the grid: " + bounds);
            for (GridPoint port : document.portsOf(component)) assertTrue(bounds.contains(port, 1), kind.id() + " port " + port + " outside " + bounds);
        }
    }
}
