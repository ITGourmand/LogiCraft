package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * LogiCraft's settings: the editor's preferences and its colors. A color is picked on a saturation and brightness
 * square with a hue bar and an opacity bar, or typed as #RRGGBB or #AARRGGBB. The colors chosen show on a preview of a
 * circuit and reach the editor and the color file once applied.
 */
public final class SettingsView implements ScreenView {
    public interface Host {
        String translate(String key, Object... arguments);

        EditorPreferences preferences();

        void preferencesChanged(EditorPreferences preferences);

        /** Reads the color file again, so a file edited by hand shows in the settings. */
        void reloadColors();

        /** Keeps the colors: the whole color file, every color written out. */
        void saveColors(String colorFileText);

        void close();
    }

    private static final int HEADER_HEIGHT = 18;
    private static final int MAXIMUM_PANEL_WIDTH = 480;
    private static final int MAXIMUM_PANEL_HEIGHT = 380;
    private static final int PICKER_WIDTH = 150;
    private static final int PICKER_MARGIN = 8;
    private static final int PREVIEW_HEIGHT = 50;
    private static final int PREVIEW_TOOLBAR_HEIGHT = 11;
    private static final int SMALLEST_SQUARE = 24;
    private static final int LARGEST_SQUARE = 72;
    private static final int BAR_HEIGHT = 8;
    private static final int GAP = 6;
    private static final int FIELD_HEIGHT = 13;
    private static final int APPLY_HEIGHT = 16;
    private static final int BELOW_SQUARE = GAP + BAR_HEIGHT + GAP + BAR_HEIGHT + GAP + 2 + FIELD_HEIGHT + 4 + FIELD_HEIGHT + GAP;
    private static final int CHECKER_CELL = 4;
    private static final int SWATCH_WIDTH = 16;
    private static final int HEX_MAXIMUM_LENGTH = 10;
    private static final long BANNER_MILLIS = 4000;
    private static final CircuitDocument PREVIEW_CIRCUIT = CircuitDocument.empty();
    private static final Map<GridPoint, LogicValue> PREVIEW_VALUES = new HashMap<>();
    private static final CircComponent PREVIEW_GATE = previewCircuit();
    private static final Box PREVIEW_SCENE = previewScene();

    private enum RowType {
        HEADING(13), TOGGLE(14), COLOR(14), RESET_ALL(18);

        private final int height;

        RowType(int height) {
            this.height = height;
        }
    }

    private record Row(RowType type, String key) {
    }

    private enum Dragging {NONE, SQUARE, HUE, OPACITY}

    private final Host host;
    private final List<Row> rows = new ArrayList<>();
    private final List<EditorColors.ColorSlot> slots = EditorColors.slots();
    private int[] draft;
    private int[] appliedThisFrame;
    private int width;
    private int height;
    private int scroll;
    private int selected;
    private float hue;
    private float saturation;
    private float brightness;
    private Dragging dragging = Dragging.NONE;
    private TextInput hexInput;
    private String banner = "";
    private int bannerColor;
    private long bannerUntil;
    private long leaveWithoutApplyingUntil = Long.MIN_VALUE;
    private long now;

    public SettingsView(Host host) {
        this.host = host;
        host.reloadColors();
        draft = EditorColors.values();
        rows.add(new Row(RowType.HEADING, "logicraft.settings.section.editor"));
        rows.add(new Row(RowType.TOGGLE, "autosave"));
        rows.add(new Row(RowType.TOGGLE, "fullscreen"));
        String group = null;
        for (EditorColors.ColorSlot slot : slots) {
            if (!slot.group().equals(group)) {
                group = slot.group();
                rows.add(new Row(RowType.HEADING, "logicraft.settings.colors." + group));
            }
            rows.add(new Row(RowType.COLOR, slot.key()));
        }
        rows.add(new Row(RowType.RESET_ALL, "logicraft.settings.colors.reset_all"));
        select(0);
    }

    // An OR gate fed by a wire at 1 and a wire at 0, selected: most colors of the canvas in a few grid steps.
    private static CircComponent previewCircuit() {
        CircComponent gate = PREVIEW_CIRCUIT.addComponent(ComponentPalette.byId("or_gate"), new GridPoint(70, 20), Map.of("size", "30", "inputs", "2"));
        List<GridPoint> ports = PREVIEW_CIRCUIT.portsOf(gate);
        LogicValue[] inputs = {LogicValue.TRUE, LogicValue.FALSE};
        for (int input = 0; input < 2; input++) {
            GridPoint end = ports.get(input + 1);
            GridPoint start = new GridPoint(end.x() - 20, end.y());
            PREVIEW_CIRCUIT.addWirePath(List.of(start, end));
            PREVIEW_VALUES.put(start, inputs[input]);
            PREVIEW_VALUES.put(end, inputs[input]);
        }
        GridPoint output = ports.get(0);
        GridPoint outputEnd = new GridPoint(output.x() + 15, output.y());
        PREVIEW_CIRCUIT.addWirePath(List.of(output, outputEnd));
        PREVIEW_VALUES.put(output, LogicValue.TRUE);
        PREVIEW_VALUES.put(outputEnd, LogicValue.TRUE);
        return gate;
    }

    private static Box previewScene() {
        Box scene = PREVIEW_CIRCUIT.boundsOf(PREVIEW_GATE);
        for (GridPoint end : PREVIEW_VALUES.keySet()) scene = scene.include(end);
        return scene.expand(4);
    }

    public String selectedColor() {
        return slots.get(selected).key();
    }

    /** The colors as chosen, applied or not, in the order of {@link EditorColors#slots()}. */
    public int[] chosenColors() {
        return draft.clone();
    }

    public boolean hasUnappliedColors() {
        return !Arrays.equals(draft, EditorColors.values());
    }

    @Override
    public void resize(int newWidth, int newHeight) {
        width = newWidth;
        height = newHeight;
    }

    private int[] panel() {
        int panelWidth = Math.min(MAXIMUM_PANEL_WIDTH, width - 16);
        int panelHeight = Math.min(MAXIMUM_PANEL_HEIGHT, height - 16);
        int left = (width - panelWidth) / 2;
        int top = (height - panelHeight) / 2;
        return new int[]{left, top, left + panelWidth, top + panelHeight};
    }

    private int listLeft() {
        return panel()[0];
    }

    private int listRight() {
        return panel()[2] - PICKER_WIDTH;
    }

    private int listTop() {
        return panel()[1] + HEADER_HEIGHT;
    }

    private int listBottom() {
        return panel()[3];
    }

    private int pickerLeft() {
        return listRight() + PICKER_MARGIN;
    }

    private int pickerRight() {
        return panel()[2] - PICKER_MARGIN;
    }

    private int[] closeButton() {
        int[] box = panel();
        return new int[]{box[2] - 3 - 13, box[1] + 3, box[2] - 3, box[1] + 3 + 13};
    }

    int[] preview() {
        int top = listTop() + PICKER_MARGIN;
        return new int[]{pickerLeft(), top, pickerRight(), top + PREVIEW_HEIGHT};
    }

    int[] applyButton() {
        int bottom = listBottom() - PICKER_MARGIN;
        return new int[]{pickerLeft(), bottom - APPLY_HEIGHT, pickerRight(), bottom};
    }

    int[] square() {
        int top = preview()[3] + GAP;
        int room = applyButton()[1] - BELOW_SQUARE - top;
        return new int[]{pickerLeft(), top, pickerRight(), top + Math.max(SMALLEST_SQUARE, Math.min(LARGEST_SQUARE, room))};
    }

    int[] hueBar() {
        int top = square()[3] + GAP;
        return new int[]{pickerLeft(), top, pickerRight(), top + BAR_HEIGHT};
    }

    int[] opacityBar() {
        int top = hueBar()[3] + GAP;
        return new int[]{pickerLeft(), top, pickerRight(), top + BAR_HEIGHT};
    }

    int[] hexField() {
        int top = opacityBar()[3] + GAP + 2;
        return new int[]{pickerLeft(), top, pickerRight(), top + FIELD_HEIGHT};
    }

    int[] defaultButton() {
        int top = hexField()[3] + 4;
        return new int[]{pickerLeft(), top, pickerRight(), top + FIELD_HEIGHT};
    }

    private int contentHeight() {
        int total = 0;
        for (Row row : rows) total += row.type().height;
        return total;
    }

    int rowTop(String key) {
        int y = listTop() - scroll;
        for (Row row : rows) {
            if (row.key().equals(key)) return y;
            y += row.type().height;
        }
        return -1;
    }

    private Row rowAt(double x, double y) {
        if (x < listLeft() || x >= listRight() || y < listTop() || y >= listBottom()) return null;
        int rowTop = listTop() - scroll;
        for (Row row : rows) {
            if (y >= rowTop && y < rowTop + row.type().height) return row;
            rowTop += row.type().height;
        }
        return null;
    }

    @Override
    public void render(Painter painter, int mouseX, int mouseY, long nowMillis) {
        now = nowMillis;
        appliedThisFrame = EditorColors.values();
        int[] box = panel();
        painter.fill(0, 0, width, height, EditorColors.BACKDROP);
        painter.fill(box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1, EditorColors.PANEL_BORDER);
        painter.fill(box[0], box[1], box[2], box[3], EditorColors.PANEL);
        painter.fill(box[0], box[1], box[2], box[1] + HEADER_HEIGHT, EditorColors.PANEL_LIGHT);
        Icons.draw(painter, "settings", box[0] + 5, box[1] + 4, EditorColors.PANEL_ACCENT);
        int titleY = box[1] + (HEADER_HEIGHT - painter.lineHeight()) / 2 + 1;
        painter.text(TextFitting.shortened(painter, host.translate("logicraft.settings.title"), box[2] - box[0] - 40), box[0] + 18, titleY, EditorColors.PANEL_ACCENT);
        int[] close = closeButton();
        if (inside(mouseX, mouseY, close)) painter.fill(close[0], close[1], close[2], close[3], EditorColors.PANEL_HOVER);
        Icons.draw(painter, "close", close[0] + 2, close[1] + 2, EditorColors.PANEL_TEXT);
        painter.fill(listRight(), listTop(), listRight() + 1, listBottom(), EditorColors.PANEL_BORDER);

        int top = listTop();
        int bottom = listBottom();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentHeight() - (bottom - top))));
        painter.pushClip(listLeft(), top, listRight(), bottom);
        int y = top - scroll;
        for (Row row : rows) {
            if (y + row.type().height >= top && y <= bottom) renderRow(painter, row, y, mouseX, mouseY);
            y += row.type().height;
        }
        painter.popClip();
        renderPreview(painter);
        renderPicker(painter, mouseX, mouseY);
        renderBanner(painter, box);
    }

    private void renderRow(Painter painter, Row row, int y, int mouseX, int mouseY) {
        int left = listLeft();
        int right = listRight();
        int rowBottom = y + row.type().height;
        boolean hovered = mouseX >= left && mouseX < right && mouseY >= Math.max(y, listTop()) && mouseY < Math.min(rowBottom, listBottom());
        int textY = y + (row.type().height - painter.lineHeight()) / 2 + 1;
        switch (row.type()) {
            case HEADING -> {
                painter.fill(left, y, right, rowBottom, EditorColors.PANEL_LIGHT);
                painter.text(TextFitting.shortened(painter, host.translate(row.key()), right - left - 8), left + 4, textY, EditorColors.PANEL_ACCENT);
            }
            case TOGGLE -> {
                if (hovered) painter.fill(left, y, right, rowBottom, EditorColors.PANEL_HOVER);
                boolean on = toggleValue(row.key());
                String state = host.translate(on ? "logicraft.editor.settings.on" : "logicraft.editor.settings.off");
                int stateWidth = painter.textWidth(state);
                painter.text(TextFitting.shortened(painter, host.translate("logicraft.editor.settings." + row.key()), right - left - stateWidth - 20),
                        left + 8, textY, EditorColors.PANEL_TEXT);
                painter.text(state, right - stateWidth - 6, textY, on ? EditorColors.PANEL_ACCENT : EditorColors.PANEL_TEXT_DIM);
            }
            case COLOR -> {
                int index = indexOf(row.key());
                boolean isSelected = index == selected;
                if (isSelected) painter.fill(left, y, right, rowBottom, EditorColors.PANEL_ACTIVE);
                else if (hovered) painter.fill(left, y, right, rowBottom, EditorColors.PANEL_HOVER);
                swatch(painter, left + 8, y + 3, left + 8 + SWATCH_WIDTH, rowBottom - 3, draft[index]);
                String hex = EditorColors.hex(draft[index]);
                int hexWidth = painter.textWidth(hex);
                boolean unapplied = draft[index] != appliedThisFrame[index];
                int hexColor = unapplied ? EditorColors.PANEL_WARNING : isSelected ? EditorColors.PANEL_TEXT : EditorColors.PANEL_TEXT_DIM;
                painter.text(hex, right - hexWidth - 6, textY, hexColor);
                int labelLeft = left + 8 + SWATCH_WIDTH + 6;
                painter.text(TextFitting.shortened(painter, colorName(index), right - hexWidth - 12 - labelLeft), labelLeft, textY, EditorColors.PANEL_TEXT);
            }
            case RESET_ALL -> {
                int[] button = {left + 8, y + 3, right - 8, rowBottom - 3};
                boolean overButton = inside(mouseX, mouseY, button) && mouseY < listBottom();
                painter.fill(button[0], button[1], button[2], button[3], overButton ? EditorColors.PANEL_ACTIVE : EditorColors.PANEL_HOVER);
                String label = TextFitting.shortened(painter, host.translate(row.key()), button[2] - button[0] - 8);
                painter.text(label, (button[0] + button[2] - painter.textWidth(label)) / 2, textY, EditorColors.PANEL_TEXT);
            }
        }
    }

    // Drawn with the colors as chosen: they are put in use for the preview alone, then the applied ones come back.
    private void renderPreview(Painter painter) {
        int[] box = preview();
        int[] applied = appliedThisFrame;
        EditorColors.apply(draft);
        try {
            painter.fill(box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1, EditorColors.PANEL_BORDER);
            int toolbarBottom = box[1] + PREVIEW_TOOLBAR_HEIGHT;
            painter.fill(box[0], box[1], box[2], toolbarBottom, EditorColors.PANEL_LIGHT);
            painter.fill(box[0] + 2, box[1] + 2, box[0] + 9, toolbarBottom - 2, EditorColors.PANEL_ACTIVE);
            painter.fill(box[0] + 11, box[1] + 2, box[0] + 18, toolbarBottom - 2, EditorColors.PANEL_HOVER);
            int textY = box[1] + (PREVIEW_TOOLBAR_HEIGHT - painter.lineHeight()) / 2 + 1;
            painter.text("Abc", box[0] + 22, textY, EditorColors.PANEL_TEXT);
            painter.text("Abc", box[0] + 24 + painter.textWidth("Abc"), textY, EditorColors.PANEL_TEXT_DIM);
            int dotX = box[2] - 6;
            for (int status : new int[]{EditorColors.PANEL_ERROR, EditorColors.PANEL_WARNING, EditorColors.PANEL_ACCENT}) {
                painter.fill(dotX - 2, box[1] + 4, dotX + 2, toolbarBottom - 4, status);
                dotX -= 7;
            }
            painter.fill(box[0], toolbarBottom, box[2], box[3], EditorColors.CANVAS);
            renderPreviewCircuit(painter, box[0], toolbarBottom, box[2], box[3]);
        } finally {
            EditorColors.apply(applied);
        }
    }

    private static void renderPreviewCircuit(Painter painter, int left, int top, int right, int bottom) {
        Box scene = PREVIEW_SCENE;
        float scale = Math.min((right - left - 4f) / scene.width(), (bottom - top - 4f) / scene.height());
        float originX = (left + right) / 2f - (scene.x() + scene.width() / 2f) * scale;
        float originY = (top + bottom) / 2f - (scene.y() + scene.height() / 2f) * scale;
        painter.pushClip(left, top, right, bottom);
        painter.pushTransform(originX, originY, scale);
        float dot = 0.5f / scale;
        for (int x = Math.floorDiv(scene.x(), 10) * 10; x <= scene.right(); x += 10) {
            for (int y = Math.floorDiv(scene.y(), 10) * 10; y <= scene.bottom(); y += 10) painter.fill(x - dot, y - dot, x + dot, y + dot, EditorColors.GRID_DOT);
        }
        CircuitPainter circuit = new CircuitPainter(painter,
                point -> PREVIEW_VALUES.containsKey(point) ? LocationReading.of(PREVIEW_VALUES.get(point)) : LocationReading.ABSENT, 1f / scale);
        circuit.wires(PREVIEW_CIRCUIT.wires(), Map.of(), Set.of());
        Box highlight = PREVIEW_CIRCUIT.boundsOf(PREVIEW_GATE).expand(3);
        circuit.solid(highlight, EditorColors.SELECTION_FILL);
        circuit.outline(highlight, 1, EditorColors.SELECTION);
        circuit.component(PREVIEW_CIRCUIT, PREVIEW_GATE, false, PREVIEW_GATE.name());
        painter.popTransform();
        painter.popClip();
    }

    private void renderPicker(Painter painter, int mouseX, int mouseY) {
        int[] square = square();
        int squareWidth = square[2] - square[0];
        int squareHeight = square[3] - square[1];
        painter.fill(square[0] - 1, square[1] - 1, square[2] + 1, square[3] + 1, EditorColors.PANEL_BORDER);
        painter.fill(square[0], square[1], square[2], square[3], hsv(hue, 1, 1));
        // Pure hue, white fading out to the right for saturation, black fading in downwards for brightness.
        for (int column = 0; column < squareWidth; column++) {
            int whiteOpacity = Math.round(255f * (1 - column / (float) Math.max(1, squareWidth - 1)));
            if (whiteOpacity > 0) painter.fill(square[0] + column, square[1], square[0] + column + 1, square[3], (whiteOpacity << 24) | 0xFFFFFF);
        }
        for (int line = 0; line < squareHeight; line++) {
            int blackOpacity = Math.round(255f * line / (float) Math.max(1, squareHeight - 1));
            if (blackOpacity > 0) painter.fill(square[0], square[1] + line, square[2], square[1] + line + 1, blackOpacity << 24);
        }
        int markerX = square[0] + Math.round(saturation * (squareWidth - 1));
        int markerY = square[1] + Math.round((1 - brightness) * (squareHeight - 1));
        ring(painter, markerX, markerY, brightness > 0.6f && saturation < 0.5f ? 0xFF000000 : 0xFFFFFFFF);

        int color = draft[selected];
        int[] hueBar = hueBar();
        int barWidth = hueBar[2] - hueBar[0];
        painter.fill(hueBar[0] - 1, hueBar[1] - 1, hueBar[2] + 1, hueBar[3] + 1, EditorColors.PANEL_BORDER);
        for (int column = 0; column < barWidth; column++) {
            painter.fill(hueBar[0] + column, hueBar[1], hueBar[0] + column + 1, hueBar[3], hsv(column / (float) Math.max(1, barWidth - 1), 1, 1));
        }
        barMarker(painter, hueBar, hueBar[0] + Math.round(hue * (barWidth - 1)));

        int[] opacityBar = opacityBar();
        painter.fill(opacityBar[0] - 1, opacityBar[1] - 1, opacityBar[2] + 1, opacityBar[3] + 1, EditorColors.PANEL_BORDER);
        checker(painter, opacityBar[0], opacityBar[1], opacityBar[2], opacityBar[3]);
        for (int column = 0; column < barWidth; column++) {
            int columnOpacity = Math.round(255f * column / (float) Math.max(1, barWidth - 1));
            if (columnOpacity > 0) painter.fill(opacityBar[0] + column, opacityBar[1], opacityBar[0] + column + 1, opacityBar[3], (columnOpacity << 24) | (color & 0xFFFFFF));
        }
        barMarker(painter, opacityBar, opacityBar[0] + Math.round((color >>> 24) / 255f * (barWidth - 1)));

        int[] field = hexField();
        if (hexInput != null) {
            hexInput.draw(painter, field[0], field[1], field[2] - field[0], field[3] - field[1], EditorColors.PANEL_TEXT);
        } else {
            painter.fill(field[0], field[1], field[2], field[3], inside(mouseX, mouseY, field) ? EditorColors.PANEL_HOVER : EditorColors.PANEL_LIGHT);
            painter.text(EditorColors.hex(color), field[0] + 3, field[1] + (FIELD_HEIGHT - painter.lineHeight()) / 2 + 1, EditorColors.PANEL_TEXT);
        }
        int[] reset = defaultButton();
        painter.fill(reset[0], reset[1], reset[2], reset[3], inside(mouseX, mouseY, reset) ? EditorColors.PANEL_ACTIVE : EditorColors.PANEL_HOVER);
        swatch(painter, reset[0] + 3, reset[1] + 3, reset[0] + 11, reset[3] - 3, slots.get(selected).defaultColor());
        String resetLabel = TextFitting.shortened(painter, host.translate("logicraft.settings.color.default"), reset[2] - reset[0] - 18);
        painter.text(resetLabel, reset[0] + 15, reset[1] + (FIELD_HEIGHT - painter.lineHeight()) / 2 + 1, EditorColors.PANEL_TEXT);

        int[] apply = applyButton();
        boolean unapplied = !Arrays.equals(draft, appliedThisFrame);
        int applyFill = !unapplied ? EditorColors.PANEL_LIGHT : inside(mouseX, mouseY, apply) ? EditorColors.PANEL_HOVER : EditorColors.PANEL_ACTIVE;
        painter.fill(apply[0], apply[1], apply[2], apply[3], applyFill);
        String applyLabel = TextFitting.shortened(painter, host.translate("logicraft.settings.apply"), apply[2] - apply[0] - 8);
        painter.text(applyLabel, (apply[0] + apply[2] - painter.textWidth(applyLabel)) / 2, apply[1] + (APPLY_HEIGHT - painter.lineHeight()) / 2 + 1,
                unapplied ? EditorColors.PANEL_TEXT : EditorColors.PANEL_TEXT_DIM);
    }

    private void renderBanner(Painter painter, int[] box) {
        if (banner.isEmpty() || now > bannerUntil) return;
        String text = TextFitting.shortened(painter, banner, box[2] - box[0] - 16);
        int textWidth = painter.textWidth(text);
        int bannerX = (box[0] + box[2] - textWidth) / 2;
        int bannerY = box[3] + 6 > height - 14 ? box[1] - 16 : box[3] + 6;
        painter.fill(bannerX - 6, bannerY - 3, bannerX + textWidth + 6, bannerY + painter.lineHeight() + 2, EditorColors.BANNER);
        painter.text(text, bannerX, bannerY, bannerColor);
    }

    private void showBanner(String text, int color) {
        banner = text;
        bannerColor = color;
        bannerUntil = now + BANNER_MILLIS;
    }

    private static void swatch(Painter painter, int x0, int y0, int x1, int y1, int color) {
        painter.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, EditorColors.PANEL_BORDER);
        if ((color >>> 24) != 0xFF) checker(painter, x0, y0, x1, y1);
        if ((color >>> 24) != 0) painter.fill(x0, y0, x1, y1, color);
    }

    private static void checker(Painter painter, int x0, int y0, int x1, int y1) {
        painter.fill(x0, y0, x1, y1, 0xFFFFFFFF);
        for (int y = y0; y < y1; y += CHECKER_CELL) {
            int shift = ((y - y0) / CHECKER_CELL) % 2 * CHECKER_CELL;
            for (int x = x0 + shift; x < x1; x += 2 * CHECKER_CELL) {
                painter.fill(x, y, Math.min(x + CHECKER_CELL, x1), Math.min(y + CHECKER_CELL, y1), 0xFFC4C4C4);
            }
        }
    }

    private static void ring(Painter painter, int centerX, int centerY, int color) {
        painter.fill(centerX - 3, centerY - 3, centerX + 4, centerY - 2, color);
        painter.fill(centerX - 3, centerY + 3, centerX + 4, centerY + 4, color);
        painter.fill(centerX - 3, centerY - 2, centerX - 2, centerY + 3, color);
        painter.fill(centerX + 3, centerY - 2, centerX + 4, centerY + 3, color);
    }

    private static void barMarker(Painter painter, int[] bar, int x) {
        painter.fill(x - 2, bar[1] - 2, x + 3, bar[3] + 2, 0xFF000000);
        painter.fill(x - 1, bar[1] - 1, x + 2, bar[3] + 1, 0xFFFFFFFF);
    }

    private String colorName(int index) {
        return host.translate("logicraft.settings.color." + slots.get(index).key());
    }

    private int indexOf(String key) {
        for (int index = 0; index < slots.size(); index++) if (slots.get(index).key().equals(key)) return index;
        throw new IllegalArgumentException("No editor color named " + key);
    }

    private boolean toggleValue(String key) {
        EditorPreferences preferences = host.preferences();
        return key.equals("autosave") ? preferences.autosave() : preferences.fullscreen();
    }

    private void toggle(String key) {
        EditorPreferences preferences = host.preferences();
        if (key.equals("autosave")) preferences.setAutosave(!preferences.autosave());
        else preferences.setFullscreen(!preferences.fullscreen());
        host.preferencesChanged(preferences);
    }

    private void select(int index) {
        selected = index;
        readPicked(draft[index]);
    }

    // Hue is kept when the color has none (grey, black), so moving across the square does not lose it.
    private void readPicked(int color) {
        float[] read = toHsv(color);
        if (read[1] > 0 && read[2] > 0) hue = read[0];
        saturation = read[1];
        brightness = read[2];
    }

    private void choose(int color) {
        draft[selected] = color;
        readPicked(color);
    }

    private void applyColors() {
        if (!hasUnappliedColors()) return;
        EditorColors.apply(draft);
        host.saveColors(EditorColors.fileWith(draft));
    }

    private void resetAll() {
        draft = EditorColors.defaults();
        readPicked(draft[selected]);
    }

    private void close() {
        commitHexInput();
        dragging = Dragging.NONE;
        if (hasUnappliedColors() && now > leaveWithoutApplyingUntil) {
            leaveWithoutApplyingUntil = now + BANNER_MILLIS;
            showBanner(host.translate("logicraft.settings.unapplied"), EditorColors.PANEL_WARNING);
            return;
        }
        host.close();
    }

    private void startHexInput() {
        int index = selected;
        hexInput = new TextInput(EditorColors.hex(draft[index]), HEX_MAXIMUM_LENGTH, typed -> {
            try {
                int color = EditorColors.parse(typed, draft[index]);
                if (index == selected) choose(color);
            } catch (IllegalArgumentException invalid) {
                showBanner(host.translate("logicraft.settings.color.bad_hex", typed.strip()), EditorColors.PANEL_ERROR);
            }
        });
    }

    private void commitHexInput() {
        TextInput finishing = hexInput;
        hexInput = null;
        if (finishing != null) finishing.keyPressed(EditorInput.KEY_ENTER);
    }

    private void dragTo(double x, double y) {
        int opacity = draft[selected] >>> 24;
        switch (dragging) {
            case SQUARE -> {
                int[] square = square();
                saturation = fraction(x, square[0], square[2]);
                brightness = 1 - fraction(y, square[1], square[3]);
            }
            case HUE -> {
                int[] bar = hueBar();
                hue = fraction(x, bar[0], bar[2]);
            }
            case OPACITY -> {
                int[] bar = opacityBar();
                opacity = Math.round(255 * fraction(x, bar[0], bar[2]));
            }
            case NONE -> {
                return;
            }
        }
        draft[selected] = (opacity << 24) | (hsv(hue, saturation, brightness) & 0xFFFFFF);
    }

    private static float fraction(double position, int start, int end) {
        return (float) Math.max(0, Math.min(1, (position - start) / Math.max(1, end - start - 1)));
    }

    @Override
    public boolean mousePressed(double x, double y, int button, int modifiers, boolean doubleClick) {
        if (hexInput != null && !inside(x, y, hexField())) commitHexInput();
        if (inside(x, y, closeButton())) {
            close();
            return true;
        }
        Dragging pressed = inside(x, y, square()) ? Dragging.SQUARE
                : inside(x, y, hueBar()) ? Dragging.HUE
                : inside(x, y, opacityBar()) ? Dragging.OPACITY : Dragging.NONE;
        if (pressed != Dragging.NONE) {
            dragging = pressed;
            dragTo(x, y);
            return true;
        }
        if (inside(x, y, hexField())) {
            if (hexInput == null) startHexInput();
            return true;
        }
        if (inside(x, y, defaultButton())) {
            choose(slots.get(selected).defaultColor());
            return true;
        }
        if (inside(x, y, applyButton())) {
            applyColors();
            return true;
        }
        Row row = rowAt(x, y);
        if (row == null) return true;
        switch (row.type()) {
            case TOGGLE -> toggle(row.key());
            case COLOR -> select(indexOf(row.key()));
            case RESET_ALL -> resetAll();
            case HEADING -> {
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button, int modifiers) {
        dragTo(x, y);
        dragging = Dragging.NONE;
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, int modifiers) {
        dragTo(x, y);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount, int modifiers) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount) * 2 * RowType.COLOR.height);
        return true;
    }

    @Override
    public boolean keyPressed(int keycode, int modifiers) {
        if (hexInput != null) {
            if (hexInput.keyPressed(keycode)) hexInput = null;
            return true;
        }
        switch (keycode) {
            case EditorInput.KEY_ESCAPE -> close();
            case EditorInput.KEY_ENTER, EditorInput.KEY_PAD_ENTER -> applyColors();
            case EditorInput.KEY_UP, EditorInput.KEY_DOWN -> {
                select(Math.floorMod(selected + (keycode == EditorInput.KEY_DOWN ? 1 : -1), slots.size()));
                keepRowVisible(selectedColor());
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void keepRowVisible(String key) {
        int top = rowTop(key);
        if (top < listTop()) scroll -= listTop() - top + RowType.HEADING.height;
        else if (top + RowType.COLOR.height > listBottom()) scroll += top + RowType.COLOR.height - listBottom();
        scroll = Math.max(0, scroll);
    }

    @Override
    public boolean charTyped(int codepoint) {
        if (hexInput == null) return false;
        hexInput.charTyped(codepoint);
        return true;
    }

    @Override
    public boolean isEditingText() {
        return hexInput != null;
    }

    @Override
    public int[] textFieldArea() {
        return hexInput == null ? new int[]{0, 0, 0, 0} : hexInput.lastArea();
    }

    private static boolean inside(double x, double y, int[] area) {
        return x >= area[0] && x < area[2] && y >= area[1] && y < area[3];
    }

    /** Opaque 0xFFRRGGBB from a hue, saturation and brightness between 0 and 1. */
    static int hsv(float hue, float saturation, float brightness) {
        float scaled = (hue - (float) Math.floor(hue)) * 6f;
        int sector = Math.min(5, (int) scaled);
        float within = scaled - sector;
        float lowest = brightness * (1 - saturation);
        float falling = brightness * (1 - saturation * within);
        float rising = brightness * (1 - saturation * (1 - within));
        float red;
        float green;
        float blue;
        switch (sector) {
            case 0 -> {
                red = brightness;
                green = rising;
                blue = lowest;
            }
            case 1 -> {
                red = falling;
                green = brightness;
                blue = lowest;
            }
            case 2 -> {
                red = lowest;
                green = brightness;
                blue = rising;
            }
            case 3 -> {
                red = lowest;
                green = falling;
                blue = brightness;
            }
            case 4 -> {
                red = rising;
                green = lowest;
                blue = brightness;
            }
            default -> {
                red = brightness;
                green = lowest;
                blue = falling;
            }
        }
        return 0xFF000000 | channel(red) << 16 | channel(green) << 8 | channel(blue);
    }

    private static int channel(float value) {
        return Math.max(0, Math.min(255, Math.round(value * 255)));
    }

    /** Hue, saturation and brightness, each between 0 and 1, of the red, green and blue of a color. */
    static float[] toHsv(int color) {
        float red = (color >> 16 & 0xFF) / 255f;
        float green = (color >> 8 & 0xFF) / 255f;
        float blue = (color & 0xFF) / 255f;
        float maximum = Math.max(red, Math.max(green, blue));
        float minimum = Math.min(red, Math.min(green, blue));
        float spread = maximum - minimum;
        float hue = 0;
        if (spread > 0) {
            if (maximum == red) hue = ((green - blue) / spread) / 6f;
            else if (maximum == green) hue = ((blue - red) / spread + 2) / 6f;
            else hue = ((red - green) / spread + 4) / 6f;
            if (hue < 0) hue += 1;
        }
        return new float[]{hue, maximum == 0 ? 0 : spread / maximum, maximum};
    }
}
