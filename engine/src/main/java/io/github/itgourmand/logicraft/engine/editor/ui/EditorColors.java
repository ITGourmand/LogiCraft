package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * The colors of the editor, as 0xAARRGGBB.
 *
 * <p>They are not constants: {@link #load(String)} replaces them with the content of the player's color file, so they
 * can change while the game runs. The fields keep their names; read them where they are drawn, never keep a copy.
 * Loading and drawing both happen on the render thread.
 */
public final class EditorColors {
    public static int CANVAS = 0xFFFFFFFF;
    public static int COMPONENT_FILL = 0xFFFFFFFF;
    public static int GRID_DOT = 0xFFC8C8C8;
    public static int INK = 0xFF000000;
    public static int GHOST = 0x80000000;
    public static int SELECTION = 0xFF2F80ED;
    public static int SELECTION_FILL = 0x302F80ED;
    public static int HOVER = 0xFF00A000;
    public static int RETRACT = 0x90E04040;
    public static int BLOCKED_FILL = 0x50FF3030;
    public static int BLOCKED_EDGE = 0xFFE04040;

    public static int VALUE_TRUE = 0xFF00D200;
    public static int VALUE_FALSE = 0xFF006400;
    public static int VALUE_UNKNOWN = 0xFF2828FF;
    public static int VALUE_ERROR = 0xFFC00000;
    public static int WIDTH_CONFLICT = 0xFFFF7B00;
    public static int VALUE_NIL = 0xFF808080;
    public static int BUS = 0xFF000000;

    public static int PANEL = 0xFF1E1F24;
    public static int PANEL_LIGHT = 0xFF2A2C33;
    public static int PANEL_HOVER = 0xFF3A3D47;
    public static int PANEL_ACTIVE = 0xFF3F6FB5;
    public static int PANEL_BORDER = 0xFF0F1013;
    public static int PANEL_TEXT = 0xFFE8E8E8;
    public static int PANEL_TEXT_DIM = 0xFF9A9CA5;
    public static int PANEL_ACCENT = 0xFF7FD17F;
    public static int PANEL_WARNING = 0xFFFFB347;
    public static int PANEL_ERROR = 0xFFFF6B6B;
    public static int BANNER = 0xE0202228;
    public static int BACKDROP = 0xA0101114;

    private record Slot(String group, String heading, String key, String description, int fallback, IntConsumer set) {
    }

    /** A color the settings screen offers: its group and key name its translations, logicraft.settings.color.KEY. */
    public record ColorSlot(String group, String key, int defaultColor) {
    }

    private static final List<Slot> SLOTS = new ArrayList<>();
    private static String group = "";
    private static String heading = "";
    private static final int[] CURRENT;

    static {
        group = "circuit";
        heading = "Circuit area";
        add("canvas", "Circuit background", CANVAS, value -> CANVAS = value);
        add("component_fill", "Component and module background", COMPONENT_FILL, value -> COMPONENT_FILL = value);
        add("grid_dot", "Grid dots", GRID_DOT, value -> GRID_DOT = value);
        add("ink", "Gates, outlines and labels", INK, value -> INK = value);
        add("ghost", "Component being placed", GHOST, value -> GHOST = value);
        add("selection", "Selection", SELECTION, value -> SELECTION = value);
        add("selection_fill", "Selection highlight and box", SELECTION_FILL, value -> SELECTION_FILL = value);
        add("hover", "Hovered wire end and new wire", HOVER, value -> HOVER = value);
        add("retract", "Wire about to be erased", RETRACT, value -> RETRACT = value);
        add("blocked_fill", "Component that cannot be placed (fill)", BLOCKED_FILL, value -> BLOCKED_FILL = value);
        add("blocked_edge", "Component that cannot be placed (outline)", BLOCKED_EDGE, value -> BLOCKED_EDGE = value);

        group = "wires";
        heading = "Wires and values";
        add("value_true", "Wire carrying 1", VALUE_TRUE, value -> VALUE_TRUE = value);
        add("value_false", "Wire carrying 0", VALUE_FALSE, value -> VALUE_FALSE = value);
        add("value_unknown", "Wire carrying an unknown value", VALUE_UNKNOWN, value -> VALUE_UNKNOWN = value);
        add("value_error", "Wire in error", VALUE_ERROR, value -> VALUE_ERROR = value);
        add("width_conflict", "Wires of different widths", WIDTH_CONFLICT, value -> WIDTH_CONFLICT = value);
        add("value_nil", "Wire carrying nothing", VALUE_NIL, value -> VALUE_NIL = value);
        add("bus", "Wire of several bits", BUS, value -> BUS = value);

        group = "panels";
        heading = "Panels, toolbar and text";
        add("panel", "Panel background", PANEL, value -> PANEL = value);
        add("panel_light", "Toolbar, title bars and selected rows", PANEL_LIGHT, value -> PANEL_LIGHT = value);
        add("panel_hover", "Hovered button or row", PANEL_HOVER, value -> PANEL_HOVER = value);
        add("panel_active", "Active tool, button or row", PANEL_ACTIVE, value -> PANEL_ACTIVE = value);
        add("panel_border", "Borders and separators", PANEL_BORDER, value -> PANEL_BORDER = value);
        add("panel_text", "Text", PANEL_TEXT, value -> PANEL_TEXT = value);
        add("panel_text_dim", "Secondary or disabled text", PANEL_TEXT_DIM, value -> PANEL_TEXT_DIM = value);
        add("panel_accent", "Running state and confirmations", PANEL_ACCENT, value -> PANEL_ACCENT = value);
        add("panel_warning", "Warnings and oscillating state", PANEL_WARNING, value -> PANEL_WARNING = value);
        add("panel_error", "Errors and failed state", PANEL_ERROR, value -> PANEL_ERROR = value);
        add("banner", "Message banner", BANNER, value -> BANNER = value);
        add("backdrop", "Dimmed screen around the editor and dialogs", BACKDROP, value -> BACKDROP = value);

        CURRENT = new int[SLOTS.size()];
        for (int index = 0; index < CURRENT.length; index++) CURRENT[index] = SLOTS.get(index).fallback();
    }

    private EditorColors() {
    }

    private static void add(String key, String description, int fallback, IntConsumer set) {
        SLOTS.add(new Slot(group, heading, key, description, fallback, set));
    }

    /**
     * Sets every color from the text of a color file: one {@code key=#RRGGBB} or {@code key=#AARRGGBB} per line, with
     * {@code #} comment lines. A color that is not in the text, or whose value is not valid, gets its default, so
     * {@code load(null)} restores them all.
     *
     * @return what is wrong in the text, one line each (empty when it is all fine); the valid lines are applied anyway
     */
    public static List<String> load(String text) {
        List<String> problems = new ArrayList<>();
        int[] next = new int[SLOTS.size()];
        for (int index = 0; index < next.length; index++) next[index] = SLOTS.get(index).fallback();
        if (text != null) {
            String[] lines = text.split("\\R", -1);
            for (int number = 0; number < lines.length; number++) {
                String line = lines[number];
                if (number == 0 && line.startsWith("\uFEFF")) line = line.substring(1);
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith(";") || line.startsWith("//")) continue;
                int equals = line.indexOf('=');
                if (equals <= 0) {
                    problems.add("line " + (number + 1) + ": expected key=#RRGGBB");
                    continue;
                }
                String key = line.substring(0, equals).strip().toLowerCase(Locale.ROOT);
                int index = indexOf(key);
                if (index < 0) {
                    problems.add("line " + (number + 1) + ": unknown color \"" + key + "\"");
                    continue;
                }
                String value = line.substring(equals + 1).strip().split("\\s+", 2)[0];
                try {
                    next[index] = parse(value, SLOTS.get(index).fallback());
                } catch (IllegalArgumentException invalid) {
                    problems.add("line " + (number + 1) + ": " + key + ": " + invalid.getMessage());
                }
            }
        }
        apply(next);
        return problems;
    }

    /** The colors in use, in the order of {@link #slots()}. */
    public static int[] values() {
        return CURRENT.clone();
    }

    /** Puts colors in use, in the order of {@link #slots()}: the settings apply them, and draw their preview with them. */
    public static void apply(int[] colors) {
        for (int index = 0; index < CURRENT.length; index++) {
            CURRENT[index] = colors[index];
            SLOTS.get(index).set().accept(colors[index]);
        }
    }

    public static int[] defaults() {
        int[] defaults = new int[SLOTS.size()];
        for (int index = 0; index < defaults.length; index++) defaults[index] = SLOTS.get(index).fallback();
        return defaults;
    }

    public static List<ColorSlot> slots() {
        List<ColorSlot> slots = new ArrayList<>(SLOTS.size());
        for (Slot slot : SLOTS) slots.add(new ColorSlot(slot.group(), slot.key(), slot.fallback()));
        return slots;
    }

    public static int color(String key) {
        int index = indexOf(key);
        if (index < 0) throw new IllegalArgumentException("No editor color named " + key);
        return CURRENT[index];
    }

    /**
     * Reads {@code #RRGGBB}, {@code #AARRGGBB}, or the same with {@code 0x} or nothing in front. Six digits keep the
     * opacity of {@code fallback}, so translucent colors stay translucent when only their hue is changed.
     */
    public static int parse(String text, int fallback) {
        String digits = text.strip();
        if (digits.startsWith("#")) digits = digits.substring(1);
        else if (digits.startsWith("0x") || digits.startsWith("0X")) digits = digits.substring(2);
        boolean hexadecimal = digits.length() == 6 || digits.length() == 8;
        for (int index = 0; hexadecimal && index < digits.length(); index++) {
            char digit = digits.charAt(index);
            hexadecimal = digit >= '0' && digit <= '9' || digit >= 'a' && digit <= 'f' || digit >= 'A' && digit <= 'F';
        }
        if (!hexadecimal) throw new IllegalArgumentException("\"" + text + "\" is not #RRGGBB or #AARRGGBB");
        int value = (int) Long.parseLong(digits, 16);
        return digits.length() == 6 ? (fallback & 0xFF000000) | value : value;
    }

    /** The color file with every default written out, to start from. */
    public static String template() {
        return fileWith(defaults());
    }

    /** The color file holding these colors, in the order of {@link #slots()}. */
    public static String fileWith(int[] colors) {
        StringBuilder text = new StringBuilder();
        text.append("# LogiCraft editor colors, which Apply in LogiCraft's settings writes here. Edited by hand, this file\n");
        text.append("# is read when the first LogiCraft screen opens and each time the settings open.\n");
        text.append("# One color per line: key=#RRGGBB or key=#AARRGGBB (AA is the opacity: FF opaque, 00 invisible).\n");
        text.append("# #RRGGBB keeps the opacity of the default. A missing or invalid line gets its default;\n");
        text.append("# delete this file to get a fresh one with the defaults.\n");
        String previous = null;
        for (int index = 0; index < SLOTS.size(); index++) {
            Slot slot = SLOTS.get(index);
            if (!slot.heading().equals(previous)) {
                text.append('\n').append("# ").append(slot.heading()).append('\n');
                previous = slot.heading();
            }
            String entry = slot.key() + "=" + hex(colors[index]);
            text.append(entry).append(" ".repeat(Math.max(2, 26 - entry.length()))).append("# ").append(slot.description()).append('\n');
        }
        return text.toString();
    }

    private static int indexOf(String key) {
        for (int index = 0; index < SLOTS.size(); index++) {
            if (SLOTS.get(index).key().equals(key)) return index;
        }
        return -1;
    }

    /** #RRGGBB for an opaque color, else #AARRGGBB. */
    public static String hex(int color) {
        return (color >>> 24) == 0xFF ? String.format("#%06X", color & 0xFFFFFF) : String.format("#%08X", color);
    }

    public static int of(LocationReading reading) {
        return switch (reading.kind()) {
            case ABSENT, UNDETERMINED_WIDTH -> VALUE_NIL;
            case WIDTH_CONFLICT -> WIDTH_CONFLICT;
            case VALUE -> of(reading.value());
        };
    }

    public static int of(LogicValue value) {
        if (value.isNothing()) return VALUE_NIL;
        if (value.errorBits() != 0) return VALUE_ERROR;
        if (value.width() == 1) {
            if (value == LogicValue.TRUE) return VALUE_TRUE;
            if (value == LogicValue.FALSE) return VALUE_FALSE;
            return VALUE_UNKNOWN;
        }
        return BUS;
    }

    public static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0xFFFFFF);
    }
}
