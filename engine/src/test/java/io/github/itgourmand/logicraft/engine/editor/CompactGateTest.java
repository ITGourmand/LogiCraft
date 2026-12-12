package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorInput;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorView;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompactGateTest {
    private static final GridPoint FIRST_OUTPUT_POINT = new GridPoint(200, 100);
    private static final GridPoint SECOND_OUTPUT_POINT = new GridPoint(200, 110);

    private static Map<String, String> compact(int inputs, String facing) {
        return Map.of("size", "20", "inputs", String.valueOf(inputs), "facing", facing);
    }

    private static CircComponent compactAndGate(CircuitDocument document) {
        return document.addComponent(ComponentPalette.byId("and_gate"), FIRST_OUTPUT_POINT, compact(2, "east"));
    }

    private static boolean facesAlongTheRows(String facing) {
        return facing.equals("east") || facing.equals("west");
    }

    @Test
    void theInputsOfACompactGateFollowEachOtherOnTheGridWhateverItFaces() {
        int checked = 0;
        for (ComponentKind kind : ComponentPalette.kindsIn(ComponentKind.Category.GATES)) {
            if (kind.shape() != ComponentKind.Shape.GATE) continue;
            for (String facing : List.of("east", "west", "north", "south")) {
                for (int inputs : new int[]{2, 3, 4, 5, 8, 32}) {
                    CircuitDocument document = CircuitDocument.empty();
                    CircComponent gate = document.addComponent(kind, FIRST_OUTPUT_POINT, compact(inputs, facing));
                    List<GridPoint> ports = document.portsOf(gate);
                    assertEquals(FIRST_OUTPUT_POINT, ports.get(0));
                    for (int input = 1; input < inputs; input++) {
                        GridPoint here = ports.get(input);
                        GridPoint next = ports.get(input + 1);
                        GridPoint expected = facesAlongTheRows(facing) ? new GridPoint(here.x(), here.y() + 10) : new GridPoint(here.x() + 10, here.y());
                        assertEquals(expected, next, kind.id() + " " + facing + " " + inputs + ": input " + (input + 1) + " is the next grid point");
                    }
                    Box body = document.boundsOf(gate);
                    for (GridPoint port : ports) assertTrue(body.contains(port, 0), kind.id() + " " + facing + ": " + port + " outside " + body);
                    int across = facesAlongTheRows(facing) ? body.height() : body.width();
                    assertEquals(10 * inputs, across, kind.id() + " " + facing + ": one grid point a input");
                    checked++;
                }
            }
        }
        assertTrue(checked >= 8 * 4 * 6, "the eight gates of the palette are checked");
    }

    @Test
    void theSizesOfLogisimKeepAFreePointBetweenTwoInputs() {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent narrow = document.addComponent(ComponentPalette.byId("and_gate"), FIRST_OUTPUT_POINT, Map.of("size", "30", "inputs", "2"));
        assertEquals(List.of(FIRST_OUTPUT_POINT, new GridPoint(170, 90), new GridPoint(170, 110)), document.portsOf(narrow));
        assertEquals(new Box(170, 80, 30, 40), document.boundsOf(narrow));
        CircComponent wide = document.addComponent(ComponentPalette.byId("or_gate"), new GridPoint(400, 100), Map.of("size", "70", "inputs", "4"));
        assertEquals(List.of(new GridPoint(400, 100), new GridPoint(330, 80), new GridPoint(330, 100), new GridPoint(330, 120), new GridPoint(330, 140)),
                document.portsOf(wide));
    }

    @Test
    void anEvenNumberOfInputsPutsTheTipBetweenTwoGridPointsThatBothGiveTheOutput() {
        for (String facing : List.of("east", "west", "north", "south")) {
            CircuitDocument document = CircuitDocument.empty();
            CircComponent even = document.addComponent(ComponentPalette.byId("xor_gate"), FIRST_OUTPUT_POINT, compact(4, facing));
            List<GridPoint> ports = document.portsOf(even);
            assertEquals(6, ports.size(), "four inputs and two output points");
            GridPoint second = facesAlongTheRows(facing) ? SECOND_OUTPUT_POINT : new GridPoint(210, 100);
            assertEquals(second, ports.get(5));
            TwoPointOutput output = document.twoPointOutputAt(second);
            assertEquals(new TwoPointOutput(FIRST_OUTPUT_POINT, second), output);
            assertEquals(output, document.twoPointOutputAt(FIRST_OUTPUT_POINT));
            GridPoint tip = output.tip();
            GridPoint secondInput = ports.get(2);
            GridPoint thirdInput = ports.get(3);
            assertEquals(facesAlongTheRows(facing) ? tip.y() : tip.x(),
                    facesAlongTheRows(facing) ? (secondInput.y() + thirdInput.y()) / 2 : (secondInput.x() + thirdInput.x()) / 2,
                    facing + ": the tip is in the middle of the inputs");

            CircComponent odd = document.addComponent(ComponentPalette.byId("xor_gate"), new GridPoint(400, 300), compact(3, facing));
            assertEquals(4, document.portsOf(odd).size(), "with an odd number of inputs the tip is on the grid, and is the only output point");
            assertEquals(document.portsOf(odd).get(0), facesAlongTheRows(facing)
                    ? new GridPoint(400, document.portsOf(odd).get(2).y()) : new GridPoint(document.portsOf(odd).get(2).x(), 300));
            assertTrue(document.twoPointOutputAt(new GridPoint(400, 300)) == null);
        }
    }

    /** A and B into a compact gate, S on its first output point and T on its second. */
    private static CircuitDocument gateBetweenPins(String kindId) {
        CircuitDocument document = CircuitDocument.empty();
        Map<String, String> oneBit = Map.of("width", "1");
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), oneBit);
        document.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 140), oneBit);
        List<GridPoint> ports = document.portsOf(document.addComponent(ComponentPalette.byId(kindId), FIRST_OUTPUT_POINT, compact(2, "east")));
        document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(260, 100), Map.of("width", "1", "label", "S"));
        document.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(260, 140), Map.of("width", "1", "label", "T"));
        document.addWirePath(List.of(new GridPoint(100, 100), ports.get(1)));
        document.addWirePath(List.of(new GridPoint(100, 140), new GridPoint(140, 140), new GridPoint(140, 110), ports.get(2)));
        document.addWirePath(List.of(FIRST_OUTPUT_POINT, new GridPoint(260, 100)));
        document.addWirePath(List.of(SECOND_OUTPUT_POINT, new GridPoint(230, 110), new GridPoint(230, 140), new GridPoint(260, 140)));
        return document;
    }

    @Test
    void bothOutputPointsCarryTheOutputAndTheCircFileKeepsTheSize() throws Exception {
        Map<String, int[]> truthTables = new HashMap<>();
        truthTables.put("and_gate", new int[]{0, 0, 0, 1});
        truthTables.put("nand_gate", new int[]{1, 1, 1, 0});
        truthTables.put("or_gate", new int[]{0, 1, 1, 1});
        truthTables.put("nor_gate", new int[]{1, 0, 0, 0});
        truthTables.put("xor_gate", new int[]{0, 1, 1, 0});
        truthTables.put("xnor_gate", new int[]{1, 0, 0, 1});
        for (Map.Entry<String, int[]> gate : truthTables.entrySet()) {
            CircuitDocument document = gateBetweenPins(gate.getKey());
            String file = document.toCircXml();
            assertTrue(file.contains("<a name=\"size\" val=\"20\"/>"), "the compact size is written");
            for (CircuitDefinition definition : List.of(CircuitDefinition.fromProject(document.project(), document.circuitName()), CircuitDefinition.load(file))) {
                CircuitSimulation simulation = definition.newSimulation();
                for (int a = 0; a <= 1; a++) {
                    for (int b = 0; b <= 1; b++) {
                        simulation.setInput(definition.findPin("A").orElseThrow(), LogicValue.known(1, a));
                        simulation.setInput(definition.findPin("B").orElseThrow(), LogicValue.known(1, b));
                        assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
                        LogicValue expected = LogicValue.known(1, gate.getValue()[2 * a + b]);
                        assertEquals(expected, simulation.readPin(definition.findPin("S").orElseThrow()), gate.getKey() + " on its first output point");
                        assertEquals(expected, simulation.readPin(definition.findPin("T").orElseThrow()), gate.getKey() + " on its second output point");
                    }
                }
            }
            CircuitDocument reopened = CircuitDocument.open(file);
            CircComponent gateAgain = reopened.components().stream().filter(component -> component.location().equals(FIRST_OUTPUT_POINT)).findFirst().orElseThrow();
            assertEquals(document.portsOf(document.components().get(2)), reopened.portsOf(gateAgain), "the file gives the gate back as it was");
            assertEquals(SECOND_OUTPUT_POINT, reopened.portsOf(gateAgain).get(3));
        }
    }

    @Test
    void movingACompactGateKeepsEachWireOnThePointItTookAndNeverJoinsTheTwo() throws Exception {
        int moved = 0;
        for (int deltaX = -20; deltaX <= 20; deltaX += 10) {
            for (int deltaY = -40; deltaY <= 40; deltaY += 10) {
                CircuitDocument document = gateBetweenPins("xor_gate");
                CircComponent gate = document.components().get(2);
                CircuitDocument.MovePlan plan = document.planMove(List.of(gate), List.of(), deltaX, deltaY);
                if (plan.blocked() || plan.unrouted() > 0) continue;
                document.move(List.of(gate), List.of(), deltaX, deltaY);
                moved++;
                CircComponent gateNow = document.components().stream().filter(component -> component.name().equals("XOR Gate")).findFirst().orElseThrow();
                for (GridPoint port : document.portsOf(gateNow)) assertTrue(document.isPortConnected(port), "after " + deltaX + "," + deltaY + " port " + port + " lost its wire");
                for (CircWire wire : document.wires()) {
                    assertTrue(wire.from().x() == wire.to().x() || wire.from().y() == wire.to().y(), "diagonal wire " + wire);
                    assertTrue(wire.from().x() % 10 == 0 && wire.from().y() % 10 == 0 && wire.to().x() % 10 == 0 && wire.to().y() % 10 == 0, "wire off the grid " + wire);
                }
                CircuitDefinition definition = CircuitDefinition.fromProject(document.project(), document.circuitName());
                CircuitSimulation simulation = definition.newSimulation();
                for (int a = 0; a <= 1; a++) {
                    for (int b = 0; b <= 1; b++) {
                        simulation.setInput(definition.findPin("A").orElseThrow(), LogicValue.known(1, a));
                        simulation.setInput(definition.findPin("B").orElseThrow(), LogicValue.known(1, b));
                        assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
                        assertEquals(LogicValue.known(1, a ^ b), simulation.readPin(definition.findPin("S").orElseThrow()), "S after " + deltaX + "," + deltaY);
                        assertEquals(LogicValue.known(1, a ^ b), simulation.readPin(definition.findPin("T").orElseThrow()), "T after " + deltaX + "," + deltaY);
                    }
                }
            }
        }
        assertTrue(moved >= 30, "most of the moves find their way: " + moved);
    }

    @Test
    void compactGatesStackWithNoFreeRowBetweenThem() {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent upper = compactAndGate(document);
        assertEquals(new Box(180, 95, 20, 20), document.boundsOf(upper), "two grid points wide and two tall, around its two inputs");
        CircComponent lower = ComponentPalette.byId("or_gate").create(new GridPoint(200, 120), compact(2, "east"));
        assertTrue(document.findOverlap(List.of(lower), List.of()) == null, "the next gate takes the next two rows");
        CircComponent across = ComponentPalette.byId("or_gate").create(new GridPoint(200, 110), compact(2, "east"));
        assertEquals(upper, document.findOverlap(List.of(across), List.of()), "but never a row of the first one");
        CircComponent three = ComponentPalette.byId("or_gate").create(new GridPoint(200, 130), compact(3, "east"));
        assertEquals(new Box(180, 115, 20, 30), document.boundsOf(three));
        assertTrue(document.findOverlap(List.of(three), List.of()) == null);
    }

    @Test
    void aWireFromAnOutputNobodyTakesLeavesByThePointNearerToWhereItGoes() {
        CircuitDocument document = CircuitDocument.empty();
        compactAndGate(document);
        assertEquals(FIRST_OUTPUT_POINT, document.wireStartTowards(FIRST_OUTPUT_POINT, new GridPoint(260, 100)));
        assertEquals(SECOND_OUTPUT_POINT, document.wireStartTowards(FIRST_OUTPUT_POINT, new GridPoint(260, 110)));
        assertEquals(SECOND_OUTPUT_POINT, document.wireStartTowards(FIRST_OUTPUT_POINT, new GridPoint(240, 160)));
        assertEquals(FIRST_OUTPUT_POINT, document.wireStartTowards(SECOND_OUTPUT_POINT, new GridPoint(240, 60)));
        assertEquals(new GridPoint(180, 100), document.wireStartTowards(new GridPoint(180, 100), new GridPoint(100, 110)), "an input is one point");

        assertTrue(!document.isPortConnected(FIRST_OUTPUT_POINT) && !document.isPortConnected(SECOND_OUTPUT_POINT));
        document.addWirePath(List.of(SECOND_OUTPUT_POINT, new GridPoint(260, 110)));
        assertTrue(document.isPortConnected(SECOND_OUTPUT_POINT) && !document.isPortConnected(FIRST_OUTPUT_POINT));
        assertEquals(SECOND_OUTPUT_POINT, document.wireStartTowards(SECOND_OUTPUT_POINT, new GridPoint(260, 60)),
                "once the output is taken, a wire starts where it is pressed, so that the wire in place can be pulled back");
        assertEquals(FIRST_OUTPUT_POINT, document.wireStartTowards(FIRST_OUTPUT_POINT, new GridPoint(260, 160)));

        CircuitDocument touching = CircuitDocument.empty();
        compactAndGate(touching);
        touching.addComponent(ComponentPalette.OUTPUT_PIN, SECOND_OUTPUT_POINT, Map.of("width", "1", "facing", "west"));
        assertTrue(touching.isPortConnected(SECOND_OUTPUT_POINT), "a port that touches the point takes the output as a wire does");
        assertEquals(FIRST_OUTPUT_POINT, touching.wireStartTowards(FIRST_OUTPUT_POINT, new GridPoint(260, 160)));
    }

    private static EditorView editorWithACompactGate() {
        EditorViewTest.RecordingHost host = new EditorViewTest.RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        view.resize(640, 360);
        compactAndGate(view.document());
        view.render(new EditorViewTest.CountingPainter(), 0, 0, System.currentTimeMillis());
        return view;
    }

    private static void drag(EditorView view, double fromX, double fromY, double toX, double toY) {
        view.mousePressed(view.screenX(fromX), view.screenY(fromY), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX((fromX + toX) / 2), view.screenY((fromY + toY) / 2), EditorInput.BUTTON_LEFT, 0);
        view.mouseDragged(view.screenX(toX), view.screenY(toY), EditorInput.BUTTON_LEFT, 0);
        view.render(new EditorViewTest.CountingPainter(), (int) view.screenX(toX), (int) view.screenY(toY), System.currentTimeMillis());
        view.mouseReleased(view.screenX(toX), view.screenY(toY), EditorInput.BUTTON_LEFT, 0);
    }

    @Test
    void aWireDraggedFromTheTipGoesStraightToTheRowItIsTakenTo() {
        for (int zoomSteps : new int[]{0, 4, 8}) {
            for (int[] target : new int[][]{{260, 100}, {260, 110}}) {
                EditorView view = editorWithACompactGate();
                float gridStepOnScreen = view.screenX(210) - view.screenX(200);
                for (int step = 0; step < zoomSteps; step++) view.mouseScrolled(view.screenX(200), view.screenY(105), 1, 0);
                assertTrue(zoomSteps == 0 || view.screenX(210) - view.screenX(200) > gridStepOnScreen, "the view is zoomed in");
                drag(view, 200, 105, target[0], target[1]);
                assertEquals(List.of(new CircWire(new GridPoint(200, target[1]), new GridPoint(target[0], target[1]))), view.document().wires(),
                        "from the tip to row " + target[1] + " after " + zoomSteps + " steps of zoom: one straight wire");
                assertEquals(1, view.document().components().size(), "and the gate has not moved");
            }
        }
    }

    @Test
    void aSecondWireCanStillLeaveFromTheOtherOutputPoint() {
        EditorView view = editorWithACompactGate();
        drag(view, 200, 100, 260, 100);
        drag(view, 200, 110, 260, 110);
        assertEquals(Set.of(new CircWire(FIRST_OUTPUT_POINT, new GridPoint(260, 100)), new CircWire(SECOND_OUTPUT_POINT, new GridPoint(260, 110))),
                Set.copyOf(view.document().wires()));
    }

    @Test
    void aWireEndedNextToTheTipTakesTheOutputOfTheGate() {
        EditorView view = editorWithACompactGate();
        view.document().addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(300, 150), Map.of("width", "1", "facing", "west"));
        view.render(new EditorViewTest.CountingPainter(), 0, 0, System.currentTimeMillis());
        drag(view, 300, 150, 200, 108);
        assertTrue(view.document().isPortConnected(SECOND_OUTPUT_POINT), "the wire ends on the output point nearest to the mouse");
        assertTrue(view.document().wires().stream().allMatch(wire -> wire.from().x() % 10 == 0 && wire.from().y() % 10 == 0
                && wire.to().x() % 10 == 0 && wire.to().y() % 10 == 0), "and every wire stays on the grid");
    }
}
