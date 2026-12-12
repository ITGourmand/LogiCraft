package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.value.LogicValue;

public interface ElementContext {
    LogicValue port(int portIndex);

    boolean isPortConnected(int portIndex);

    void drive(int portIndex, LogicValue value, int delay);

    /** The tick that is passing. A component that waits compares it with the tick at which its wait began. */
    long currentTick();

    SimulationOptions options();
}
