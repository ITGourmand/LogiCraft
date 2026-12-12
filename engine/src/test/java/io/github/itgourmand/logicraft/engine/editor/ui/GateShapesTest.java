package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentGeometry;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
import io.github.itgourmand.logicraft.engine.editor.TwoPointOutput;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GateShapesTest {
    private static final class RectanglePainter implements Painter {
        final List<float[]> rectangles = new ArrayList<>();

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { rectangles.add(new float[]{x0, y0, x1, y1}); }
        @Override public void fill(float x0, float y0, float x1, float y1, int argb) { rectangles.add(new float[]{x0, y0, x1, y1}); }
        @Override public void text(String text, int x, int y, int argb) { }
        @Override public int textWidth(String text) { return text.length() * 6; }
        @Override public void blockTexture(String textureName, int x, int y, int size) { }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { }
        @Override public void popClip() { }
        @Override public void pushTransform(float translateX, float translateY, float scale) { }
        @Override public void popTransform() { }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { }
    }

    @Test
    void everyShapedGateIsDrawnWithinItsBoundsAndPortsWhateverItsFacingSizeAndInputs() {
        List<Map<String, String>> variants = List.of(
                Map.of(), Map.of("size", "30", "inputs", "7"), Map.of("size", "70", "inputs", "4", "negate1", "true"),
                Map.of("size", "20"), Map.of("control", "left"), Map.of("inputs", "32", "negate0", "true"),
                Map.of("size", "20", "inputs", "2"), Map.of("size", "20", "inputs", "3", "negate2", "true"),
                Map.of("size", "20", "inputs", "4", "negate1", "true"), Map.of("size", "20", "inputs", "32"));
        int checked = 0;
        for (ComponentKind kind : ComponentPalette.kindsIn(ComponentKind.Category.GATES)) {
            for (String facing : List.of("east", "west", "north", "south")) {
                for (Map<String, String> variant : variants) {
                    Map<String, String> attributes = new HashMap<>(variant);
                    attributes.put("facing", facing);
                    CircuitDocument document = CircuitDocument.empty();
                    CircComponent gate = document.addComponent(kind, new GridPoint(400, 400), attributes);
                    takeTheOutputFromBothPoints(document, gate);
                    Box shape = ComponentGeometry.bounds(gate, document.project());
                    for (GridPoint port : document.portsOf(gate)) shape = shape.include(port);
                    Box allowed = shape.expand(2);
                    for (float pixel : new float[]{0.33f, 1f, 3f}) {
                        RectanglePainter painter = new RectanglePainter();
                        new CircuitPainter(painter, point -> LocationReading.ABSENT, pixel).component(document, gate, false, gate.name());
                        assertTrue(!painter.rectangles.isEmpty(), kind.id() + " is drawn");
                        for (float[] rectangle : painter.rectangles) {
                            boolean inside = rectangle[0] >= allowed.x() - 0.01f && rectangle[1] >= allowed.y() - 0.01f
                                    && rectangle[2] <= allowed.right() + 0.01f && rectangle[3] <= allowed.bottom() + 0.01f;
                            assertTrue(inside, kind.id() + " " + attributes + " at " + pixel + " draws outside its bounds: "
                                    + rectangle[0] + "," + rectangle[1] + " " + rectangle[2] + "," + rectangle[3] + " not in " + allowed);
                        }
                        checked++;
                    }
                }
            }
        }
        assertTrue(checked > 200);
    }

    /** Wires on the two output points of a compact gate, so that it draws the way from its tip to each. */
    private static void takeTheOutputFromBothPoints(CircuitDocument document, CircComponent gate) {
        TwoPointOutput output = document.twoPointOutputAt(gate.location());
        if (output == null) return;
        GridPoint first = output.first();
        GridPoint second = output.second();
        document.addWirePath(List.of(first, new GridPoint(2 * first.x() - second.x(), 2 * first.y() - second.y())));
        document.addWirePath(List.of(second, new GridPoint(2 * second.x() - first.x(), 2 * second.y() - first.y())));
    }

    private static RectanglePainter paintedGate(CircuitDocument document) {
        RectanglePainter painter = new RectanglePainter();
        new CircuitPainter(painter, point -> LocationReading.ABSENT, 0.5f).component(document, document.components().get(0), false, "");
        return painter;
    }

    private static boolean paints(RectanglePainter painter, float x, float y) {
        for (float[] rectangle : painter.rectangles) {
            if (x >= rectangle[0] && x <= rectangle[2] && y >= rectangle[1] && y <= rectangle[3]) return true;
        }
        return false;
    }

    @Test
    void aCompactGateJoinsItsTipToTheOutputPointsInUseAndLeavesTheOtherOneOut() {
        GridPoint first = new GridPoint(400, 400);
        GridPoint second = new GridPoint(400, 410);
        float besideTheNose = 401.2f;
        float pastThePortDot = 401.8f;
        for (String kind : List.of("and_gate", "nor_gate", "xor_gate")) {
            CircuitDocument document = CircuitDocument.empty();
            document.addComponent(ComponentPalette.byId(kind), first, Map.of("size", "20", "inputs", "2"));
            RectanglePainter nothingTaken = paintedGate(document);
            assertTrue(paints(nothingTaken, pastThePortDot, 400) && paints(nothingTaken, pastThePortDot, 410), kind + ": both output points are shown");
            assertTrue(!paints(nothingTaken, besideTheNose, 402.5f) && !paints(nothingTaken, besideTheNose, 407.5f), kind + ": and the tip is left alone");

            document.addWirePath(List.of(second, new GridPoint(440, 410)));
            RectanglePainter takenBelow = paintedGate(document);
            assertTrue(paints(takenBelow, besideTheNose, 407.5f), kind + ": the tip goes down to the point that is wired");
            assertTrue(!paints(takenBelow, besideTheNose, 402.5f) && !paints(takenBelow, pastThePortDot, 400), kind + ": the other point is left out");

            document.addWirePath(List.of(first, new GridPoint(440, 400)));
            RectanglePainter takenFromBoth = paintedGate(document);
            assertTrue(paints(takenFromBoth, besideTheNose, 402.5f) && paints(takenFromBoth, besideTheNose, 407.5f), kind + ": the tip goes to both");
        }
        CircuitDocument odd = CircuitDocument.empty();
        odd.addComponent(ComponentPalette.byId("and_gate"), first, Map.of("size", "20", "inputs", "3"));
        odd.addWirePath(List.of(first, new GridPoint(440, 400)));
        RectanglePainter onTheGrid = paintedGate(odd);
        assertTrue(!paints(onTheGrid, besideTheNose, 396f) && !paints(onTheGrid, besideTheNose, 404f), "a tip on the grid needs no way to it");
    }

    @Test
    void compactGatesStackedWithNoFreeRowStillShowApart() {
        for (ComponentKind kind : ComponentPalette.kindsIn(ComponentKind.Category.GATES)) {
            if (kind.shape() != ComponentKind.Shape.GATE) continue;
            for (String facing : List.of("east", "west", "north", "south")) {
                for (String inputs : List.of("2", "3", "4", "7")) {
                    CircuitDocument document = CircuitDocument.empty();
                    CircComponent gate = document.addComponent(kind, new GridPoint(400, 400), Map.of("size", "20", "inputs", inputs, "facing", facing));
                    Box cell = document.boundsOf(gate);
                    boolean stacksDownwards = facing.equals("east") || facing.equals("west");
                    RectanglePainter painter = new RectanglePainter();
                    new CircuitPainter(painter, point -> LocationReading.ABSENT, 0.5f).component(document, gate, false, "");
                    for (float[] rectangle : painter.rectangles) {
                        float start = stacksDownwards ? rectangle[1] - cell.y() : rectangle[0] - cell.x();
                        float end = stacksDownwards ? cell.bottom() - rectangle[3] : cell.right() - rectangle[2];
                        assertTrue(start >= 0.99f && end >= 0.99f, kind.id() + " " + facing + " " + inputs
                                + " leaves no room for a gap before the next gate: " + rectangle[0] + "," + rectangle[1] + " " + rectangle[2] + "," + rectangle[3] + " in " + cell);
                    }
                }
            }
        }
    }

    @Test
    void theDelayIsDrawnWithinItsBoundsWhateverItsFacing() {
        for (String facing : List.of("east", "west", "north", "south")) {
            CircuitDocument document = CircuitDocument.empty();
            CircComponent delay = document.addComponent(ComponentPalette.byId("delay"), new GridPoint(400, 400), Map.of("facing", facing));
            Box allowed = ComponentGeometry.bounds(delay, document.project()).expand(2);
            for (float pixel : new float[]{0.33f, 1f, 3f}) {
                RectanglePainter painter = new RectanglePainter();
                new CircuitPainter(painter, point -> LocationReading.ABSENT, pixel).component(document, delay, false, delay.name());
                assertTrue(painter.rectangles.size() > 8, "the box, the dial and the arrow are drawn");
                for (float[] rectangle : painter.rectangles) {
                    boolean inside = rectangle[0] >= allowed.x() - 0.01f && rectangle[1] >= allowed.y() - 0.01f
                            && rectangle[2] <= allowed.right() + 0.01f && rectangle[3] <= allowed.bottom() + 0.01f;
                    assertTrue(inside, "facing " + facing + " at " + pixel + " draws outside its bounds: "
                            + rectangle[0] + "," + rectangle[1] + " " + rectangle[2] + "," + rectangle[3] + " not in " + allowed);
                }
            }
        }
    }

    @Test
    void everyGateOfThePaletteHasAnIconInTheComponentList() {
        for (ComponentKind kind : ComponentPalette.kindsIn(ComponentKind.Category.GATES)) {
            assertTrue(Icons.has(kind.id()), kind.id() + " has an icon");
        }
    }
}
