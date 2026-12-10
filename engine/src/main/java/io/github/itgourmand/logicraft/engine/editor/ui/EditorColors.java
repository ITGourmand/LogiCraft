package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

public final class EditorColors {
    public static final int CANVAS = 0xFFFFFFFF;
    public static final int GRID_DOT = 0xFFC8C8C8;
    public static final int INK = 0xFF000000;
    public static final int GHOST = 0x80000000;
    public static final int SELECTION = 0xFF2F80ED;
    public static final int SELECTION_FILL = 0x302F80ED;
    public static final int HOVER = 0xFF00A000;
    public static final int RETRACT = 0x90E04040;
    public static final int BLOCKED_FILL = 0x50FF3030;
    public static final int BLOCKED_EDGE = 0xFFE04040;

    public static final int VALUE_TRUE = 0xFF00D200;
    public static final int VALUE_FALSE = 0xFF006400;
    public static final int VALUE_UNKNOWN = 0xFF2828FF;
    public static final int VALUE_ERROR = 0xFFC00000;
    public static final int WIDTH_CONFLICT = 0xFFFF7B00;
    public static final int VALUE_NIL = 0xFF808080;
    public static final int BUS = 0xFF000000;

    public static final int PANEL = 0xFF1E1F24;
    public static final int PANEL_LIGHT = 0xFF2A2C33;
    public static final int PANEL_HOVER = 0xFF3A3D47;
    public static final int PANEL_ACTIVE = 0xFF3F6FB5;
    public static final int PANEL_BORDER = 0xFF0F1013;
    public static final int PANEL_TEXT = 0xFFE8E8E8;
    public static final int PANEL_TEXT_DIM = 0xFF9A9CA5;
    public static final int PANEL_ACCENT = 0xFF7FD17F;
    public static final int PANEL_WARNING = 0xFFFFB347;
    public static final int PANEL_ERROR = 0xFFFF6B6B;
    public static final int BANNER = 0xE0202228;
    public static final int BACKDROP = 0xA0101114;

    private EditorColors() {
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
