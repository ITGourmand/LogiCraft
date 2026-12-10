package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentGeometry;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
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
                Map.of("size", "20"), Map.of("control", "left"), Map.of("inputs", "32", "negate0", "true"));
        int checked = 0;
        for (ComponentKind kind : ComponentPalette.kindsIn(ComponentKind.Category.GATES)) {
            for (String facing : List.of("east", "west", "north", "south")) {
                for (Map<String, String> variant : variants) {
                    Map<String, String> attributes = new HashMap<>(variant);
                    attributes.put("facing", facing);
                    CircuitDocument document = CircuitDocument.empty();
                    CircComponent gate = document.addComponent(kind, new GridPoint(400, 400), attributes);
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

    @Test
    void everyGateOfThePaletteHasAnIconInTheComponentList() {
        for (ComponentKind kind : ComponentPalette.kindsIn(ComponentKind.Category.GATES)) {
            assertTrue(Icons.has(kind.id()), kind.id() + " has an icon");
        }
    }
}
