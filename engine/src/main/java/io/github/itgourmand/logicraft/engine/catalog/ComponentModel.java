package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.List;
import java.util.function.Supplier;

public sealed interface ComponentModel {
    record Active(List<PortSpec> ports, Supplier<ComponentBehaviour> behaviourFactory) implements ComponentModel {
    }

    record Passive(List<PortSpec> ports) implements ComponentModel {
    }

    record Decoration() implements ComponentModel {
    }

    record Pin(boolean isOutput, int width, boolean threeState, String pull, String label, Facing facing) implements ComponentModel {
        public PortSpec port() {
            return PortSpec.at(GridPoint.ORIGIN, width);
        }
    }

    record Tunnel(int width, String label) implements ComponentModel {
    }

    record PullResistor(LogicValue pullValue) implements ComponentModel {
    }

    record Splitter(List<GridPoint> endOffsets, int[] endWidths, int[] bitEnd, int[] bitThread) implements ComponentModel {
    }

    /** compactLength: 0 for Logisim's layout, else the length chosen for the instance. */
    record Subcircuit(String circuitName, Facing facing, int compactLength) implements ComponentModel {
    }
}
