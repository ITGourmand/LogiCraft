package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.value.LogicValue;

public interface ElementContext {
    LogicValue port(int portIndex);

    boolean isPortConnected(int portIndex);

    void drive(int portIndex, LogicValue value, int delay);

    SimulationOptions options();
}
