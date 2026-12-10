package io.github.itgourmand.logicraft.circuit;

import io.github.itgourmand.logicraft.engine.value.LogicValue;

public final class RedstoneEncoding {
    public static final int MAXIMUM_SIGNAL = 15;

    private RedstoneEncoding() {
    }

    public static LogicValue signalToLogic(int signal, int width) {
        if (width == 1) return signal > 0 ? LogicValue.TRUE : LogicValue.FALSE;
        return LogicValue.known(width, signal & MAXIMUM_SIGNAL);
    }

    public static int logicToSignal(LogicValue value, int width) {
        if (width == 1) return value == LogicValue.TRUE ? MAXIMUM_SIGNAL : 0;
        if (!value.isFullyDefined()) return 0;
        return Math.min(MAXIMUM_SIGNAL, value.toInt() & MAXIMUM_SIGNAL);
    }
}
