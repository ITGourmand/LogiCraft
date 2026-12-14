package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.simulation.SimulationOptions;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * A component without its extra pins. The pins it keeps stay where Logisim puts them, so a file stays readable there
 * (Logisim, which ignores the attribute, shows them all); the pins left out read as left unconnected.
 */
public final class MinimalVariant {
    public static final String ATTRIBUTE = "minimal";

    private MinimalVariant() {
    }

    public static boolean isChosen(Map<String, String> attributes) {
        return Boolean.parseBoolean(attributes.getOrDefault(ATTRIBUTE, "false").trim());
    }

    static boolean isChosen(AttributeReader attributes) {
        return attributes.bool(ATTRIBUTE, false);
    }

    static ComponentModel.Active keeping(ComponentModel.Active full, int... keptPorts) {
        return keeping(full, -1, null, keptPorts);
    }

    /** fixedPort, read as fixedValue, is an input left out that does not act as left unconnected (the T of a T flip-flop). */
    static ComponentModel.Active keeping(ComponentModel.Active full, int fixedPort, LogicValue fixedValue, int... keptPorts) {
        int fullCount = full.ports().size();
        int[] keptIndexOfFull = new int[fullCount];
        Arrays.fill(keptIndexOfFull, -1);
        List<PortSpec> kept = new ArrayList<>(keptPorts.length);
        for (int fullIndex : keptPorts) {
            keptIndexOfFull[fullIndex] = kept.size();
            kept.add(full.ports().get(fullIndex));
        }
        LogicValue[] leftOutReading = new LogicValue[fullCount];
        Arrays.fill(leftOutReading, LogicValue.UNKNOWN);
        if (fixedPort >= 0) leftOutReading[fixedPort] = fixedValue;
        return new ComponentModel.Active(List.copyOf(kept),
                () -> new KeptPortsBehaviour(full.behaviourFactory().get(), keptIndexOfFull, leftOutReading));
    }

    // The full behaviour runs unchanged: it sees the kept pins through their full index.
    private static final class KeptPortsBehaviour implements ComponentBehaviour, ElementContext {
        private final ComponentBehaviour full;
        private final int[] keptIndexOfFull;
        private final LogicValue[] leftOutReading;
        private ElementContext kept;

        KeptPortsBehaviour(ComponentBehaviour full, int[] keptIndexOfFull, LogicValue[] leftOutReading) {
            this.full = full;
            this.keptIndexOfFull = keptIndexOfFull;
            this.leftOutReading = leftOutReading;
        }

        @Override
        public void propagate(ElementContext context) {
            kept = context;
            full.propagate(this);
        }

        @Override
        public boolean advanceToTick(long tickCount) {
            return full.advanceToTick(tickCount);
        }

        @Override
        public boolean advancesWithTicks() {
            return full.advancesWithTicks();
        }

        @Override
        public LogicValue port(int portIndex) {
            int keptIndex = keptIndexOfFull[portIndex];
            return keptIndex < 0 ? leftOutReading[portIndex] : kept.port(keptIndex);
        }

        @Override
        public boolean isPortConnected(int portIndex) {
            int keptIndex = keptIndexOfFull[portIndex];
            return keptIndex >= 0 && kept.isPortConnected(keptIndex);
        }

        @Override
        public void drive(int portIndex, LogicValue value, int delay) {
            int keptIndex = keptIndexOfFull[portIndex];
            if (keptIndex >= 0) kept.drive(keptIndex, value, delay);
        }

        @Override
        public long currentTick() {
            return kept.currentTick();
        }

        @Override
        public SimulationOptions options() {
            return kept.options();
        }
    }
}
