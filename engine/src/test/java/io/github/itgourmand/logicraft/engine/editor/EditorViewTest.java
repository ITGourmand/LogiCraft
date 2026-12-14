package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorHost;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorInput;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorPreferences;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorView;
import io.github.itgourmand.logicraft.engine.editor.ui.Painter;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorViewTest {
    static final class RecordingHost implements EditorHost {
        final List<String> calls = new ArrayList<>();
        Map<String, String> savedFiles;

        @Override public String translate(String key, Object... arguments) { return key; }
        @Override public void saveProject(Map<String, String> files) { calls.add("save"); savedFiles = files; }
        @Override public void close() { calls.add("close"); }
        @Override public List<String> localCircuitFiles() { return List.of(); }
        @Override public String readLocalCircuit(String fileName) { return ""; }
        @Override public String localCircuitFolder() { return "circuits"; }

        final EditorPreferences preferences = new EditorPreferences();
        { preferences.setAutosave(false); }
        @Override public EditorPreferences preferences() { return preferences; }
    }

    static final class CountingPainter implements Painter {
        int depth;
        int clips;
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { assertTrue((argb >>> 24) != 0 || argb == 0); }
        @Override public void text(String text, int x, int y, int argb) { assertTrue((argb >>> 24) != 0, "text without alpha: " + text); }
        @Override public void blockTexture(String textureName, int x, int y, int size) { assertTrue(size > 0, "empty texture " + textureName); }
        @Override public int textWidth(String text) { return text.length() * 6; }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { clips++; }
        @Override public void popClip() { clips--; }
        @Override public void pushTransform(float translateX, float translateY, float scale) { depth++; }
        @Override public void popTransform() { depth--; }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { }
    }

    static final class TextPainter implements Painter {
        final Map<String, int[]> positions = new HashMap<>();
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { }
        @Override public void text(String text, int x, int y, int argb) { positions.putIfAbsent(text, new int[]{x, y}); }
        @Override public void blockTexture(String textureName, int x, int y, int size) { }
        @Override public int textWidth(String text) { return text.length() * 2; }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { }
        @Override public void popClip() { }
        @Override public void pushTransform(float translateX, float translateY, float scale) { }
        @Override public void popTransform() { }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { }
    }

    private static void clickText(EditorView view, String text, boolean doubleClick) {
        TextPainter painter = new TextPainter();
        view.resize(427, 240);
        view.render(painter, 0, 0, System.currentTimeMillis());
        int[] position = painter.positions.get(text);
        assertTrue(position != null, "no row shows " + text);
        view.mousePressed(position[0] + 2, position[1] + 4, EditorInput.BUTTON_LEFT, 0, doubleClick);
        view.mouseReleased(position[0] + 2, position[1] + 4, EditorInput.BUTTON_LEFT, 0);
    }

    static final class TooltipPainter implements Painter {
        final List<List<String>> tooltips = new ArrayList<>();
        final List<int[]> anchors = new ArrayList<>();
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { }
        @Override public void text(String text, int x, int y, int argb) { }
        @Override public void blockTexture(String textureName, int x, int y, int size) { }
        @Override public int textWidth(String text) { return text.length() * 6; }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { }
        @Override public void popClip() { }
        @Override public void pushTransform(float translateX, float translateY, float scale) { }
        @Override public void popTransform() { }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { tooltips.add(lines); anchors.add(new int[]{mouseX, mouseY}); }
    }

    @Test
    void theEditorFloatsOverTheWorldUntilFullScreenIsChosen() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Calc", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 427, 240, 0, 0);
        assertTrue(!view.isFullscreen(), "a window over the world by default");
        view.choosePlacing(ComponentPalette.INPUT_PIN);
        view.mousePressed(1, 1, EditorInput.BUTTON_LEFT, 0, false);
        view.mouseReleased(1, 1, EditorInput.BUTTON_LEFT, 0);
        assertTrue(view.document().components().isEmpty(), "a click on the dimmed world does nothing");
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        assertEquals(new GridPoint(100, 100), view.document().components().get(0).location());

        int fullscreenX = -1;
        for (int x = 426; x > 200 && fullscreenX < 0; x -= 2) {
            TooltipPainter painter = new TooltipPainter();
            view.render(painter, x, 20, System.currentTimeMillis());
            if (!painter.tooltips.isEmpty() && painter.tooltips.get(0).contains("logicraft.editor.button.fullscreen")) {
                fullscreenX = x;
                assertTrue(painter.anchors.get(0)[1] >= 16 + 18, "a toolbar tooltip opens below the toolbar");
            }
        }
        assertTrue(fullscreenX > 0, "the toolbar has a full screen button");
        view.mousePressed(fullscreenX, 20, EditorInput.BUTTON_LEFT, 0, false);
        view.mouseReleased(fullscreenX, 20, EditorInput.BUTTON_LEFT, 0);
        assertTrue(view.isFullscreen() && host.preferences.fullscreen(), "the choice is kept for the next time");
        render(view, 427, 240, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 200);
        assertTrue(view.document().components().stream().anyMatch(component -> component.location().equals(new GridPoint(100, 200))),
                "screen coordinates follow the editor out of its window");
        assertTrue(EditorPreferences.parse(host.preferences.serialize()).fullscreen());
    }

    @Test
    void aNewModuleIsNamedFilledPlacedEnteredAndNeverPlacedInItself() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Calc", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 427, 240, 0, 0);
        clickText(view, "logicraft.editor.module.new", false);
        assertTrue(!view.currentModule().equals("main"), "a new module opens at once");
        assertTrue(view.isEditingText(), "and asks for its name");
        for (int index = 0; index < 60; index++) view.keyPressed(EditorInput.KEY_BACKSPACE, 0);
        for (char letter : "half".toCharArray()) view.charTyped(letter);
        view.keyPressed(EditorInput.KEY_ENTER, 0);
        assertEquals("half", view.currentModule());
        render(view, 427, 240, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        placeAt(view, ComponentPalette.OUTPUT_PIN, 300, 100);
        clickText(view, "half", false);
        assertTrue(view.document().components().stream().noneMatch(CircComponent::isLocalSubcircuit));
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0), "the first Escape drops the selection");
        assertEquals("half", view.currentModule());
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0), "the next one goes back up");
        assertEquals("main", view.currentModule());

        clickText(view, "half", false);
        click(view, 200, 200, EditorInput.BUTTON_LEFT);
        CircComponent placed = view.document().components().stream().filter(CircComponent::isLocalSubcircuit).findFirst().orElseThrow();
        assertEquals("half", placed.name());
        Box body = view.document().boundsOf(placed);
        view.mousePressed(view.screenX(body.centerX()), view.screenY(body.centerY()), EditorInput.BUTTON_LEFT, 0, true);
        view.mouseReleased(view.screenX(body.centerX()), view.screenY(body.centerY()), EditorInput.BUTTON_LEFT, 0);
        assertEquals("half", view.currentModule(), "a double-click on a placed module enters it");
        clickText(view, "half", false);
        assertTrue(view.document().components().stream().noneMatch(CircComponent::isLocalSubcircuit), "a module is never placed in itself");
        view.keyPressed(EditorInput.KEY_ESCAPE, 0);
        assertEquals("main", view.currentModule());

        view.keyPressed('s', EditorInput.CONTROL);
        assertEquals(java.util.Set.of("main", "half"), host.savedFiles.keySet());
        assertTrue(host.savedFiles.get("main").contains("file#half.circ"), "main uses the module as a Logisim library");
    }

    private static void render(EditorView view, int width, int height, double mouseX, double mouseY) {
        CountingPainter painter = new CountingPainter();
        view.resize(width, height);
        view.render(painter, (int) mouseX, (int) mouseY, System.currentTimeMillis());
        assertEquals(0, painter.depth);
        assertEquals(0, painter.clips);
    }

    private static void click(EditorView view, double gridX, double gridY, int button) {
        view.mousePressed(view.screenX(gridX), view.screenY(gridY), button, 0, false);
        view.mouseReleased(view.screenX(gridX), view.screenY(gridY), button, 0);
    }

    /** The mouse holds a component by its middle, so the click that puts its anchor somewhere is off by that much. */
    private static void placeAt(EditorView view, ComponentKind kind, int anchorX, int anchorY) {
        view.choosePlacing(kind);
        Box offsets = ComponentGeometry.bounds(kind.create(GridPoint.ORIGIN, Map.of()), view.document().project());
        click(view, anchorX + offsets.x() + offsets.width() / 2.0, anchorY + offsets.y() + offsets.height() / 2.0, EditorInput.BUTTON_LEFT);
    }

    @Test
    void theMouseHoldsAComponentByItsMiddleWhilePlacingIt() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 960, 540, 0, 0);
        List<String> kinds = List.of("and_gate", "xnor_gate", "not_gate", "input_pin", "adder");
        for (int index = 0; index < kinds.size(); index++) {
            int mouseX = 100 + 100 * (index % 3);
            int mouseY = 100 + 100 * (index / 3);
            view.choosePlacing(ComponentPalette.byId(kinds.get(index)));
            click(view, mouseX, mouseY, EditorInput.BUTTON_LEFT);
            assertEquals(index + 1, view.document().components().size(), kinds.get(index) + " is placed");
            Box bounds = ComponentGeometry.bounds(view.document().components().get(index), view.document().project());
            assertTrue(Math.abs(bounds.x() + bounds.width() / 2.0 - mouseX) <= 5 && Math.abs(bounds.y() + bounds.height() / 2.0 - mouseY) <= 5,
                    kinds.get(index) + " is placed around the mouse, not beside it");
        }
    }

    @Test
    void theCoreStateShowsUntilAnEditThenTheLocalTestTakesOver() throws Exception {
        String xml = CircuitDocumentTest.halfAdder().toCircXml();
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "half", Map.of("main", xml), "hash1", EditorMessages.CoreStatus.RUNNING, ""));
        render(view, 427, 240, 200, 100);
        Map<GridPoint, LocationReading> readings = new HashMap<>();
        readings.put(new GridPoint(100, 90), LocationReading.of(LogicValue.TRUE));
        view.acceptLiveSnapshot(new EditorMessages.LiveSnapshot("hash1", EditorMessages.CoreStatus.RUNNING, "", 5, readings));
        render(view, 427, 240, 200, 100);
        assertTrue(view.isShowingWorld());

        view.keyPressed(EditorInput.KEY_TAB, 0);
        assertEquals(EditorView.Tool.POKE, view.tool());
        click(view, 90, 90, EditorInput.BUTTON_LEFT);
        render(view, 427, 240, 200, 100);
        assertTrue(!view.isShowingWorld());

        view.keyPressed(EditorInput.KEY_TAB, 0);
        placeAt(view, ComponentPalette.byId("not_gate"), 300, 150);
        view.keyPressed(EditorInput.KEY_ESCAPE, 0);
        assertEquals(7, view.document().components().size());
        assertTrue(view.document().isModified());

        view.keyPressed('z', EditorInput.CONTROL);
        assertEquals(6, view.document().components().size());
        view.keyPressed('s', EditorInput.CONTROL);
        assertTrue(host.calls.contains("save"));
        assertEquals(2, CircuitDefinition.load(host.savedFiles.get("main")).inputPins().size());
        view.acceptSaveResult(true, "hash2", "");
        assertTrue(!view.document().isModified());
    }

    @Test
    void wiresAreDrawnByDraggingFromAPortAndEscapeAsksBeforeLosingWork() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 640, 360, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        click(view, 100, 100, EditorInput.BUTTON_RIGHT);
        view.mousePressed(view.screenX(100), view.screenY(100), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(140), view.screenY(102), EditorInput.BUTTON_LEFT, 0);
        view.mouseDragged(view.screenX(180), view.screenY(160), EditorInput.BUTTON_LEFT, 0);
        render(view, 640, 360, view.screenX(180), view.screenY(160));
        view.mouseReleased(view.screenX(180), view.screenY(160), EditorInput.BUTTON_LEFT, 0);
        assertEquals(2, view.document().wires().size());
        assertTrue(view.document().wires().stream().anyMatch(wire -> wire.from().equals(new GridPoint(100, 100)) || wire.to().equals(new GridPoint(100, 100))));

        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0), "the first Escape only warns about unsaved work");
        assertTrue(!view.keyPressed(EditorInput.KEY_ESCAPE, 0), "the second Escape lets the screen close");
        for (int[] size : new int[][]{{320, 180}, {427, 240}, {960, 540}, {1920, 1080}}) render(view, size[0], size[1], size[0] / 2.0, size[1] / 2.0);
    }

    @Test
    void goingBackOverAWireWhileDrawingRemovesIt() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 640, 360, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        view.keyPressed(EditorInput.KEY_ESCAPE, 0);
        view.mousePressed(view.screenX(100), view.screenY(100), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(200), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        view.mouseReleased(view.screenX(200), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        assertEquals(1, view.document().wires().size());

        view.mousePressed(view.screenX(200), view.screenY(100), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(160), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        render(view, 640, 360, view.screenX(160), view.screenY(100));
        view.mouseReleased(view.screenX(140), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        assertEquals(new GridPoint(140, 100), view.document().wires().get(0).to());

        view.mousePressed(view.screenX(140), view.screenY(100), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(100), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        view.mouseReleased(view.screenX(100), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        assertTrue(view.document().wires().isEmpty());
    }

    private static void dragWire(EditorView view, int fromX, int fromY, int firstX, int firstY, int toX, int toY) {
        view.mousePressed(view.screenX(fromX), view.screenY(fromY), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(firstX), view.screenY(firstY), EditorInput.BUTTON_LEFT, 0);
        view.mouseDragged(view.screenX(toX), view.screenY(toY), EditorInput.BUTTON_LEFT, 0);
        render(view, 640, 360, view.screenX(toX), view.screenY(toY));
        view.mouseReleased(view.screenX(toX), view.screenY(toY), EditorInput.BUTTON_LEFT, 0);
    }

    @Test
    void draggingAlongAWireFromItsMiddleCutsItAndFromItsEndThenAsideMovesTheEnd() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 640, 360, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        placeAt(view, ComponentPalette.OUTPUT_PIN, 300, 100);
        view.keyPressed(EditorInput.KEY_ESCAPE, 0);
        dragWire(view, 100, 100, 150, 100, 300, 100);
        assertEquals(1, view.document().wires().size());

        dragWire(view, 180, 101, 200, 101, 240, 102);
        assertEquals(Set.of(new CircWire(new GridPoint(100, 100), new GridPoint(180, 100)), new CircWire(new GridPoint(240, 100), new GridPoint(300, 100))),
                Set.copyOf(view.document().wires()), "a drag along the middle of a wire cuts it, it does not draw over it");
        view.document().undo();
        assertEquals(1, view.document().wires().size());

        dragWire(view, 300, 100, 280, 100, 220, 40);
        assertEquals(Set.of(new CircWire(new GridPoint(100, 100), new GridPoint(220, 100)), new CircWire(new GridPoint(220, 40), new GridPoint(220, 100))),
                Set.copyOf(view.document().wires()), "going back from the end and then up moves the end of the wire");
    }

    @Test
    void movingAPinWithTheMouseDragsItsWire() {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 640, 360, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        placeAt(view, ComponentPalette.OUTPUT_PIN, 300, 100);
        view.keyPressed(EditorInput.KEY_ESCAPE, 0);
        view.mousePressed(view.screenX(100), view.screenY(100), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(300), view.screenY(100), EditorInput.BUTTON_LEFT, 0);
        view.mouseReleased(view.screenX(300), view.screenY(100), EditorInput.BUTTON_LEFT, 0);

        view.mousePressed(view.screenX(75), view.screenY(100), EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(view.screenX(75), view.screenY(130), EditorInput.BUTTON_LEFT, 0);
        view.mouseDragged(view.screenX(75), view.screenY(160), EditorInput.BUTTON_LEFT, 0);
        render(view, 640, 360, view.screenX(75), view.screenY(160));
        view.mouseReleased(view.screenX(75), view.screenY(160), EditorInput.BUTTON_LEFT, 0);
        assertTrue(view.document().components().stream().anyMatch(component -> component.location().equals(new GridPoint(100, 160))));
        assertTrue(view.document().wires().stream().anyMatch(wire -> wire.from().equals(new GridPoint(100, 160)) || wire.to().equals(new GridPoint(100, 160))));
        assertTrue(view.document().wires().stream().anyMatch(wire -> wire.from().equals(new GridPoint(300, 100)) || wire.to().equals(new GridPoint(300, 100))));
    }

    static final class TexturePainter implements Painter {
        final List<String> textures = new ArrayList<>();
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { }
        @Override public void text(String text, int x, int y, int argb) { }
        @Override public void blockTexture(String textureName, int x, int y, int size) { textures.add(textureName); }
        @Override public int textWidth(String text) { return text.length() * 6; }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { }
        @Override public void popClip() { }
        @Override public void pushTransform(float translateX, float translateY, float scale) { }
        @Override public void popTransform() { }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { }
    }

    @Test
    void ioRowsShowTheIoTextureOfTheirVariableAndClickingThemChangesNothing() {
        RecordingHost host = new RecordingHost();
        host.preferences.setFullscreen(true);
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 427, 240, 0, 0);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        placeAt(view, ComponentPalette.OUTPUT_PIN, 200, 100);
        TexturePainter painter = new TexturePainter();
        view.resize(427, 240);
        view.render(painter, 0, 0, System.currentTimeMillis());
        assertEquals(List.of("io_input", "io_output"), painter.textures);
        int componentsBefore = view.document().components().size();
        view.mousePressed(10, 18 + 13 + 5, EditorInput.BUTTON_LEFT, 0, false);
        view.mouseReleased(10, 18 + 13 + 5, EditorInput.BUTTON_LEFT, 0);
        assertEquals(List.of(), host.calls);
        assertEquals(componentsBefore, view.document().components().size());
        assertEquals("A", view.document().components().get(0).attributes().get("label"));
    }

    @Test
    void theGearOpensTheSettingsOverTheEditorAndEscapeClosesOnlyThem() {
        RecordingHost host = new RecordingHost();
        EditorView view = emptyEditor(host);
        int gearX = -1;
        for (int x = 426; x > 150 && gearX < 0; x -= 2) {
            TooltipPainter painter = new TooltipPainter();
            view.render(painter, x, 20, System.currentTimeMillis());
            if (!painter.tooltips.isEmpty() && painter.tooltips.get(0).contains("logicraft.editor.button.settings")) gearX = x;
        }
        assertTrue(gearX > 0, "the toolbar has a settings button");
        view.mousePressed(gearX, 20, EditorInput.BUTTON_LEFT, 0, false);
        assertTrue(view.openedSettings() != null, "opened by the press at " + gearX);
        view.mouseReleased(gearX, 20, EditorInput.BUTTON_LEFT, 0);
        assertTrue(view.openedSettings() != null, "still open after the release");
        render(view, 427, 240, 0, 0);
        assertTrue(view.openedSettings() != null, "still open after a frame");
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0), "Escape is used");
        assertTrue(view.openedSettings() == null, "Escape closes the settings");
        assertTrue(!host.calls.contains("close"), "and not the editor");
    }

    private static EditorView emptyEditor(RecordingHost host) {
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 427, 240, 0, 0);
        return view;
    }

    @Test
    void placingReturnsToEditingUnlessControlIsHeldAndNeverOverlaps() {
        RecordingHost host = new RecordingHost();
        EditorView view = emptyEditor(host);
        placeAt(view, ComponentPalette.byId("and_gate"), 200, 100);
        assertEquals(1, view.document().components().size());
        assertEquals(1, view.selectedComponents().size(), "the placed gate is selected");
        click(view, 300, 100, EditorInput.BUTTON_LEFT);
        assertEquals(1, view.document().components().size(), "back to editing: a second click places nothing");

        view.choosePlacing(ComponentPalette.byId("and_gate"));
        view.mousePressed(view.screenX(210), view.screenY(110), EditorInput.BUTTON_LEFT, EditorInput.CONTROL, false);
        assertEquals(1, view.document().components().size(), "on top of the first gate: refused");
        view.mousePressed(view.screenX(300), view.screenY(100), EditorInput.BUTTON_LEFT, EditorInput.CONTROL, false);
        view.mousePressed(view.screenX(100), view.screenY(200), EditorInput.BUTTON_LEFT, EditorInput.CONTROL, false);
        assertEquals(3, view.document().components().size(), "Ctrl keeps placing");
    }

    @Test
    void theNextComponentRemembersTheLastSettings() {
        RecordingHost host = new RecordingHost();
        EditorView view = emptyEditor(host);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        view.keyPressed(EditorInput.KEY_UP, 0);
        CircComponent first = view.selectedComponents().iterator().next();
        view.document().setAttribute(List.of(first), "width", "1");
        assertEquals("north", view.document().components().get(0).attributes().get("facing"));
        assertEquals("north", host.preferences.attributesFor(ComponentPalette.INPUT_PIN).get("facing"));
        placeAt(view, ComponentPalette.INPUT_PIN, 200, 100);
        CircComponent second = view.document().components().get(1);
        assertEquals("north", second.attributes().get("facing"));
        assertEquals("B", second.attributes().get("label"), "labels are never remembered");
        assertEquals(host.preferences.serialize(), EditorPreferences.parse(host.preferences.serialize()).serialize());
    }

    @Test
    void duplicatesLandBelowAndPinLabelsStayUnique() {
        RecordingHost host = new RecordingHost();
        EditorView view = emptyEditor(host);
        placeAt(view, ComponentPalette.byId("multiplexer"), 200, 100);
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        view.keyPressed('a', EditorInput.CONTROL);
        view.keyPressed('d', EditorInput.CONTROL);
        view.keyPressed('d', EditorInput.CONTROL);
        List<CircComponent> components = view.document().components();
        assertEquals(6, components.size());
        for (CircComponent component : components) {
            assertTrue(view.document().findOverlap(List.of(component), List.of(component)) == null, component + " overlaps another part");
        }
        java.util.Set<String> labels = new java.util.HashSet<>();
        for (CircComponent component : components) {
            if (component.name().equals("Pin")) assertTrue(labels.add(component.attributes().get("label")), "label reused: " + labels);
        }
        assertEquals(3, labels.size());
    }

    @Test
    void autosaveSendsTheCircuitShortlyAfterAnEdit() {
        RecordingHost host = new RecordingHost();
        host.preferences.setAutosave(true);
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Auto", Map.of(), "", EditorMessages.CoreStatus.EMPTY, ""));
        CountingPainter painter = new CountingPainter();
        view.resize(427, 240);
        view.render(painter, 0, 0, 1_000);
        placeAt(view, ComponentPalette.byId("not_gate"), 200, 100);
        view.render(painter, 0, 0, 1_200);
        assertTrue(!host.calls.contains("save"), "not while the player is still working");
        view.render(painter, 0, 0, 2_000);
        assertTrue(host.calls.contains("save"));
        view.acceptSaveResult(true, "hash", "");
        assertTrue(!view.document().isModified());
    }

    @Test
    void aProjectThatCannotBeReadIsNeverSavedOver() throws Exception {
        Map<String, String> files = new HashMap<>(ProjectModelTest.adderProject().toFiles());
        files.put("broken", "<project source=\"2.7.1\"><circuit name=\"broken\"><comp lib=\"0\" loc=\"nowhere\" name=\"Pin\"/>");
        RecordingHost host = new RecordingHost();
        host.preferences.setAutosave(true);
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", files, "hash", EditorMessages.CoreStatus.FAILED, ""));
        TextPainter painter = new TextPainter();
        view.resize(640, 360);
        long start = System.currentTimeMillis();
        for (long elapsed = 0; elapsed <= 12_000; elapsed += 500) view.render(painter, 0, 0, start + elapsed);
        assertTrue(host.calls.isEmpty(), "opening it sends nothing back: " + host.calls);
        assertTrue(painter.positions.keySet().stream().anyMatch(shown -> shown.startsWith("logicraft.project.error.unreadable")), "the reason stays on screen");
        placeAt(view, ComponentPalette.INPUT_PIN, 100, 100);
        for (long elapsed = 12_500; elapsed <= 15_000; elapsed += 500) view.render(painter, 0, 0, start + elapsed);
        view.keyPressed('s', EditorInput.CONTROL);
        assertTrue(host.calls.isEmpty(), "neither autosave nor Ctrl+S writes the empty circuit over the project: " + host.calls);
    }

    @Test
    void pastingNeverPutsAModuleInsideItself() throws Exception {
        RecordingHost host = new RecordingHost();
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Test", ProjectModelTest.adderProject().toFiles(), "", EditorMessages.CoreStatus.EMPTY, ""));
        render(view, 640, 360, 0, 0);
        view.keyPressed('a', EditorInput.CONTROL);
        view.keyPressed('c', EditorInput.CONTROL);
        view.enterModule("adder");
        int before = view.document().components().size();
        view.keyPressed('v', EditorInput.CONTROL);
        assertTrue(view.document().components().stream().noneMatch(component -> component.isLocalSubcircuit() && component.name().equals("adder")),
                "the copy of adder stays out of adder");
        assertEquals(before + 4, view.document().components().size(), "the four pins copied with it are pasted");
        assertTrue(ProjectFiles.findLoop(view.project().dependencies()) == null);
        view.enterModule(ProjectModel.MAIN);
        view.keyPressed('v', EditorInput.CONTROL);
        assertEquals(2L, view.document().components().stream().filter(component -> component.isLocalSubcircuit() && component.name().equals("adder")).count(),
                "back in main the same clipboard still holds the module");
    }

    @Test
    void theTestClockKeepsTheGamePaceWhateverTheFrameRate() {
        for (int frameMillis : new int[]{7, 16, 33, 90}) {
            RecordingHost host = new RecordingHost();
            EditorView view = emptyEditor(host);
            view.document().addComponent(ComponentPalette.byId("clock"), new GridPoint(100, 100), Map.of("highDuration", "5", "lowDuration", "5"));
            view.document().addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(100, 100), Map.of("width", "1", "label", "S", "facing", "west"));
            long start = 1_000_000;
            TexturePainter painter = new TexturePainter();
            view.resize(640, 360);
            view.render(painter, 0, 0, start);
            view.keyPressed('k', EditorInput.CONTROL);
            int toggles = 0;
            String previous = null;
            for (long elapsed = 0; elapsed <= 2000; elapsed += frameMillis) {
                painter.textures.clear();
                view.render(painter, 0, 0, start + elapsed);
                String shown = painter.textures.get(0);
                if (previous != null && !shown.equals(previous)) toggles++;
                previous = shown;
            }
            int ticksOfTheGameInTwoSeconds = 40;
            int expected = ticksOfTheGameInTwoSeconds / 5;
            assertTrue(Math.abs(toggles - expected) <= 1,
                    "two seconds at " + frameMillis + " ms a frame show " + toggles + " edges of a clock that turns every 5 ticks, the game makes " + expected);
        }
    }

    @Test
    void modulesArePlacedEnteredAndNeverLoop() throws Exception {
        RecordingHost host = new RecordingHost();
        String main = ProjectModelTest.adderProject().toFiles().get("main");
        String adder = ProjectModelTest.adderProject().toFiles().get("adder");
        EditorView view = new EditorView(host, new EditorMessages.OpenProject("p1", "Calc", Map.of("main", main, "adder", adder), "h",
                EditorMessages.CoreStatus.RUNNING, ""));
        render(view, 427, 240, 0, 0);
        assertEquals(List.of("main", "adder"), view.project().modules());
        CircComponent instance = view.document().components().stream().filter(CircComponent::isLocalSubcircuit).findFirst().orElseThrow();
        Box body = view.document().boundsOf(instance);
        view.mousePressed(view.screenX(body.centerX()), view.screenY(body.centerY()), EditorInput.BUTTON_LEFT, EditorInput.SHIFT, false);
        view.mouseReleased(view.screenX(body.centerX()), view.screenY(body.centerY()), EditorInput.BUTTON_LEFT, EditorInput.SHIFT);
        assertEquals("adder", view.currentModule(), "Shift+click on a placed module enters it");
        render(view, 427, 240, 0, 0);
        assertTrue(!view.project().canPlace("adder", "adder"));
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0));
        assertEquals("main", view.currentModule(), "Escape comes back up");

        view.keyPressed('a', EditorInput.CONTROL);
        view.keyPressed(EditorInput.KEY_DELETE, 0);
        assertTrue(view.project().usersOf("adder").isEmpty());
        view.keyPressed('s', EditorInput.CONTROL);
        assertEquals(java.util.Set.of("main", "adder"), host.savedFiles.keySet());
        assertTrue(!host.savedFiles.get("main").contains("file#adder.circ"), "an unused module is no longer a library of main");
    }

    @Test
    void theGuideSaysWhichComponentsLogisimDoesNotHave() {
        for (String id : List.of("delay", "clock")) {
            EditorView view = emptyEditor(new RecordingHost());
            view.choosePlacing(ComponentPalette.byId(id));
            view.keyPressed('h', 0);
            TextPainter painter = new TextPainter();
            view.resize(640, 360);
            view.render(painter, 0, 0, System.currentTimeMillis());
            boolean ownComponent = id.equals("delay");
            assertTrue(painter.positions.containsKey("logicraft.guide." + id), "the page of " + id + " is shown");
            assertEquals(ownComponent, painter.positions.containsKey("logicraft.editor.guide.only_logicraft"));
            assertEquals(!ownComponent, painter.positions.keySet().stream().anyMatch(shown -> shown.startsWith("Logisim: ")));
        }
    }

    @Test
    void aDelayPlacedInTheEditorWaitsForTheTicksOfTheTest() {
        EditorView view = emptyEditor(new RecordingHost());
        view.document().addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1", "label", "A"));
        view.document().addComponent(ComponentPalette.byId("delay"), new GridPoint(160, 100), Map.of("onDelay", "3", "offDelay", "1"));
        view.document().addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(200, 100), Map.of("width", "1", "label", "S", "facing", "west"));
        view.document().addWirePath(List.of(new GridPoint(100, 100), new GridPoint(130, 100)));
        view.document().addWirePath(List.of(new GridPoint(160, 100), new GridPoint(200, 100)));
        TexturePainter painter = new TexturePainter();
        view.resize(640, 360);
        long now = 5_000_000;
        view.render(painter, 0, 0, now);
        view.keyPressed('2', EditorInput.CONTROL);
        click(view, 95, 100, EditorInput.BUTTON_LEFT);
        List<String> shown = new ArrayList<>();
        for (int tick = 0; tick < 4; tick++) {
            painter.textures.clear();
            view.render(painter, 0, 0, now);
            shown.add(painter.textures.stream().filter(texture -> texture.startsWith("io_output")).findFirst().orElse("none"));
            view.keyPressed('t', EditorInput.CONTROL);
        }
        assertEquals(List.of("io_output", "io_output", "io_output", "io_output_powered"), shown, "lit at the third tick asked with Ctrl+T, not before");
    }

    @Test
    void theGuideOpensOnTheSelectedComponent() {
        RecordingHost host = new RecordingHost();
        EditorView view = emptyEditor(host);
        view.keyPressed('h', 0);
        assertTrue(view.isGuideOpen());
        render(view, 427, 240, 300, 120);
        view.keyPressed(EditorInput.KEY_ESCAPE, 0);
        assertTrue(!view.isGuideOpen());
    }
}
