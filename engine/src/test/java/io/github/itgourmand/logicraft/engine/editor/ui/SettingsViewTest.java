package io.github.itgourmand.logicraft.engine.editor.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsViewTest {
    static final class RecordingHost implements SettingsView.Host {
        final EditorPreferences preferences = new EditorPreferences();
        final List<String> savedColorFiles = new ArrayList<>();
        int preferenceChanges;
        int reloads;
        boolean closed;

        @Override public String translate(String key, Object... arguments) { return key; }
        @Override public EditorPreferences preferences() { return preferences; }
        @Override public void preferencesChanged(EditorPreferences changed) { preferenceChanges++; }
        @Override public void reloadColors() { reloads++; }
        @Override public void saveColors(String colorFileText) { savedColorFiles.add(colorFileText); }
        @Override public void close() { closed = true; }
    }

    static final class TextPainter implements Painter {
        final Map<String, int[]> positions = new HashMap<>();
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { }
        @Override public void text(String text, int x, int y, int argb) { positions.putIfAbsent(text, new int[]{x, y}); }
        @Override public void blockTexture(String textureName, int x, int y, int size) { }
        @Override public int textWidth(String text) { return text.length() * 5; }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { }
        @Override public void popClip() { }
        @Override public void pushTransform(float translateX, float translateY, float scale) { }
        @Override public void popTransform() { }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { }
    }

    private static SettingsView openSettings(RecordingHost host) {
        EditorColors.load(null);
        SettingsView view = new SettingsView(host);
        view.resize(480, 300);
        view.render(new TextPainter(), 0, 0, 0);
        return view;
    }

    private static void click(SettingsView view, double x, double y) {
        view.mousePressed(x, y, EditorInput.BUTTON_LEFT, 0, false);
        view.mouseReleased(x, y, EditorInput.BUTTON_LEFT, 0);
    }

    private static int[] textPosition(SettingsView view, String text) {
        TextPainter painter = new TextPainter();
        view.render(painter, 0, 0, 0);
        int[] position = painter.positions.get(text);
        assertTrue(position != null, "nothing shows " + text);
        return position;
    }

    @Test
    void hueSaturationAndBrightnessGoBackToTheSameColor() {
        for (int color : new int[]{0xFF000000, 0xFFFFFFFF, 0xFF2F80ED, 0xFF00D200, 0xFFC00000, 0xFF1E1F24, 0xFFFFB347, 0xFF808080}) {
            float[] read = SettingsView.toHsv(color);
            assertEquals(color, SettingsView.hsv(read[0], read[1], read[2]), Integer.toHexString(color));
        }
        assertEquals(0xFFFF0000, SettingsView.hsv(0, 1, 1));
        assertEquals(0xFF00FF00, SettingsView.hsv(1 / 3f, 1, 1));
        assertEquals(0xFF0000FF, SettingsView.hsv(2 / 3f, 1, 1));
    }

    @Test
    void colorsChangeInThePreviewAndReachTheEditorOnlyWhenApplied() {
        RecordingHost host = new RecordingHost();
        SettingsView view = openSettings(host);
        assertEquals(1, host.reloads, "the color file is read again when the settings open");
        String key = view.selectedColor();
        int before = EditorColors.color(key);
        int[] square = view.square();
        view.mousePressed(square[0], square[3] - 1, EditorInput.BUTTON_LEFT, 0, false);
        view.mouseDragged(square[2] - 1, square[1], EditorInput.BUTTON_LEFT, 0);
        view.mouseReleased(square[2] - 1, square[1], EditorInput.BUTTON_LEFT, 0);
        int picked = view.chosenColors()[0];
        float[] read = SettingsView.toHsv(picked);
        assertTrue(read[1] > 0.99f && read[2] > 0.99f, "top right: full saturation and brightness " + Integer.toHexString(picked));
        assertEquals(before, EditorColors.color(key), "not in the editor before Apply");
        assertTrue(view.hasUnappliedColors());
        assertTrue(host.savedColorFiles.isEmpty());

        int[] apply = view.applyButton();
        click(view, apply[0] + 2, apply[1] + 2);
        assertEquals(picked, EditorColors.color(key));
        assertTrue(!view.hasUnappliedColors());
        assertEquals(1, host.savedColorFiles.size());
        click(view, apply[0] + 2, apply[1] + 2);
        assertEquals(1, host.savedColorFiles.size(), "nothing to apply twice");
        EditorColors.load(null);
        EditorColors.load(host.savedColorFiles.get(0));
        assertEquals(picked, EditorColors.color(key), "the saved file gives the color back");
        EditorColors.load(null);
    }

    static final class CheckingPainter implements Painter {
        int depth;
        int clips;
        int fills;
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { fills++; assertTrue((argb >>> 24) != 0, "invisible fill"); }
        @Override public void text(String text, int x, int y, int argb) { assertTrue((argb >>> 24) != 0, "text without alpha: " + text); }
        @Override public void blockTexture(String textureName, int x, int y, int size) { }
        @Override public int textWidth(String text) { return text.length() * 5; }
        @Override public int lineHeight() { return 9; }
        @Override public void pushClip(int x0, int y0, int x1, int y1) { clips++; }
        @Override public void popClip() { clips--; }
        @Override public void pushTransform(float translateX, float translateY, float scale) { depth++; }
        @Override public void popTransform() { depth--; }
        @Override public void tooltip(List<String> lines, int mouseX, int mouseY) { }
    }

    @Test
    void thePreviewDrawsWithTheChosenColorsAndLeavesTheAppliedOnes() {
        RecordingHost host = new RecordingHost();
        SettingsView view = openSettings(host);
        int[] bar = view.opacityBar();
        click(view, bar[2] - 1, (bar[1] + bar[3]) / 2.0);
        int[] hueBar = view.hueBar();
        click(view, (hueBar[0] + hueBar[2]) / 2.0, (hueBar[1] + hueBar[3]) / 2.0);
        int[] before = EditorColors.values();
        CheckingPainter painter = new CheckingPainter();
        for (int height : new int[]{240, 180, 400}) {
            view.resize(480, height);
            view.render(painter, 0, 0, 0);
        }
        assertEquals(0, painter.depth);
        assertEquals(0, painter.clips);
        assertTrue(painter.fills > 0);
        assertTrue(Arrays.equals(before, EditorColors.values()), "the applied colors come back after the preview");
        int[] preview = view.preview();
        assertTrue(preview[3] < view.square()[1] && view.defaultButton()[3] <= view.applyButton()[1], "preview above the picker, Apply at the bottom");
        EditorColors.load(null);
    }

    @Test
    void theOpacityBarMakesAColorTranslucent() {
        RecordingHost host = new RecordingHost();
        SettingsView view = openSettings(host);
        int[] bar = view.opacityBar();
        click(view, bar[0], (bar[1] + bar[3]) / 2.0);
        int chosen = view.chosenColors()[0];
        assertEquals(0, chosen >>> 24);
        assertEquals(EditorColors.slots().get(0).defaultColor() & 0xFFFFFF, chosen & 0xFFFFFF, "the hue stays");
    }

    @Test
    void aColorCanBeTypedAndTheDefaultGivesItBack() {
        RecordingHost host = new RecordingHost();
        SettingsView view = openSettings(host);
        int defaultColor = EditorColors.slots().get(0).defaultColor();
        int[] field = view.hexField();
        click(view, field[0] + 2, field[1] + 2);
        assertTrue(view.isEditingText());
        for (int erase = 0; erase < 10; erase++) view.keyPressed(EditorInput.KEY_BACKSPACE, 0);
        for (char typed : "#123456".toCharArray()) view.charTyped(typed);
        view.keyPressed(EditorInput.KEY_ENTER, 0);
        assertTrue(!view.isEditingText());
        assertEquals((defaultColor & 0xFF000000) | 0x123456, view.chosenColors()[0], "#RRGGBB keeps the opacity");

        click(view, field[0] + 2, field[1] + 2);
        for (int erase = 0; erase < 10; erase++) view.keyPressed(EditorInput.KEY_BACKSPACE, 0);
        for (char typed : "blue".toCharArray()) view.charTyped(typed);
        view.keyPressed(EditorInput.KEY_ENTER, 0);
        assertEquals((defaultColor & 0xFF000000) | 0x123456, view.chosenColors()[0], "a wrong value changes nothing");

        view.keyPressed(EditorInput.KEY_ENTER, 0);
        assertEquals((defaultColor & 0xFF000000) | 0x123456, EditorColors.color(view.selectedColor()), "Enter applies");
        int[] reset = view.defaultButton();
        click(view, reset[0] + 2, reset[1] + 2);
        assertEquals(defaultColor, view.chosenColors()[0]);
        EditorColors.load(null);
    }

    @Test
    void rowsChooseTheColorAndToggleThePreferences() {
        RecordingHost host = new RecordingHost();
        SettingsView view = openSettings(host);
        int[] wire = textPosition(view, "logicraft.settings.color.value_true");
        click(view, wire[0] + 2, wire[1] + 2);
        assertEquals("value_true", view.selectedColor());
        view.keyPressed(EditorInput.KEY_DOWN, 0);
        assertEquals("value_false", view.selectedColor());

        boolean autosave = host.preferences.autosave();
        int[] toggle = textPosition(view, autosave ? "logicraft.editor.settings.on" : "logicraft.editor.settings.off");
        click(view, toggle[0] + 2, toggle[1] + 2);
        assertEquals(!autosave, host.preferences.autosave());
        assertEquals(1, host.preferenceChanges);
    }

    @Test
    void resetAllGivesEveryDefaultBackAndLeavingUnappliedColorsAsksTwice() {
        RecordingHost host = new RecordingHost();
        EditorColors.load("ink=#123456\npanel=#654321\n");
        SettingsView view = new SettingsView(host);
        view.resize(480, 300);
        assertEquals(0xFF123456, view.chosenColors()[3], "the settings start from the colors in use");
        for (int scrolls = 0; scrolls < 40; scrolls++) view.mouseScrolled(100, 100, -1, 0);
        int[] resetAll = textPosition(view, "logicraft.settings.colors.reset_all");
        click(view, resetAll[0] + 2, resetAll[1] + 2);
        assertTrue(Arrays.equals(EditorColors.defaults(), view.chosenColors()));
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0));
        assertTrue(!host.closed, "unapplied colors: the first Escape warns");
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0));
        assertTrue(host.closed, "the second leaves them");
        assertEquals(0xFF123456, EditorColors.color("ink"), "left unapplied");
        assertTrue(host.savedColorFiles.isEmpty());
        EditorColors.load(null);
    }

    @Test
    void escapeClosesAtOnceWhenEverythingIsApplied() {
        RecordingHost host = new RecordingHost();
        SettingsView view = openSettings(host);
        assertTrue(view.keyPressed(EditorInput.KEY_ESCAPE, 0));
        assertTrue(host.closed);
    }
}
