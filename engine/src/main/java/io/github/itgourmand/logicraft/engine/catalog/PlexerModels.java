package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.circ.LogisimVersion;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.List;

final class PlexerModels {
    static final int PLEXER_DELAY = 3;

    private PlexerModels() {
    }

    private static boolean enableDefault(LogisimVersion version) {
        return version.isAtLeast(2, 6, 3, 220);
    }

    static ComponentModel multiplexer(AttributeReader attributes, LogisimVersion version) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        boolean selectBottomLeft = attributes.option("selloc", "bl", "bl", "tr").equals("bl");
        int selectWidth = selectWidth(attributes);
        int dataWidth = attributes.bitWidth("width", 1);
        boolean disabledZero = attributes.option("disabled", "Z", "Z", "0").equals("0");
        boolean hasEnable = attributes.bool("enable", enableDefault(version));

        int selectMultiplier = selectBottomLeft ? 1 : -1;
        int inputs = 1 << selectWidth;
        List<PortSpec> ports = new ArrayList<>();
        GridPoint select;
        if (inputs == 2) {
            GridPoint endZero;
            GridPoint endOne;
            switch (facing) {
                case WEST -> {
                    endZero = new GridPoint(30, -10);
                    endOne = new GridPoint(30, 10);
                    select = new GridPoint(20, selectMultiplier * 20);
                }
                case NORTH -> {
                    endZero = new GridPoint(-10, 30);
                    endOne = new GridPoint(10, 30);
                    select = new GridPoint(selectMultiplier * -20, 20);
                }
                case SOUTH -> {
                    endZero = new GridPoint(-10, -30);
                    endOne = new GridPoint(10, -30);
                    select = new GridPoint(selectMultiplier * -20, -20);
                }
                default -> {
                    endZero = new GridPoint(-30, -10);
                    endOne = new GridPoint(-30, 10);
                    select = new GridPoint(-20, selectMultiplier * 20);
                }
            }
            ports.add(PortSpec.at(endZero, dataWidth));
            ports.add(PortSpec.at(endOne, dataWidth));
        } else {
            int offsetX = -(inputs / 2) * 10;
            int stepX = 10;
            int offsetY = -(inputs / 2) * 10;
            int stepY = 10;
            switch (facing) {
                case WEST -> {
                    offsetX = 40;
                    stepX = 0;
                    select = new GridPoint(20, selectMultiplier * (offsetY + 10 * inputs));
                }
                case NORTH -> {
                    offsetY = 40;
                    stepY = 0;
                    select = new GridPoint(selectMultiplier * offsetX, 20);
                }
                case SOUTH -> {
                    offsetY = -40;
                    stepY = 0;
                    select = new GridPoint(selectMultiplier * offsetX, -20);
                }
                default -> {
                    offsetX = -40;
                    stepX = 0;
                    select = new GridPoint(-20, selectMultiplier * (offsetY + 10 * inputs));
                }
            }
            for (int inputIndex = 0; inputIndex < inputs; inputIndex++) {
                ports.add(PortSpec.at(offsetX, offsetY, dataWidth));
                offsetX += stepX;
                offsetY += stepY;
            }
        }
        GridPoint enable = select.translate(facing, 10);
        ports.add(PortSpec.at(select, selectWidth));
        if (hasEnable) ports.add(PortSpec.at(enable, 1));
        ports.add(PortSpec.at(0, 0, dataWidth));
        return new ComponentModel.Active(List.copyOf(ports),
                () -> new MultiplexerBehaviour(dataWidth, inputs, hasEnable, disabledZero));
    }

    static ComponentModel demultiplexer(AttributeReader attributes, LogisimVersion version) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        boolean selectBottomLeft = attributes.option("selloc", "bl", "bl", "tr").equals("bl");
        int selectWidth = selectWidth(attributes);
        int dataWidth = attributes.bitWidth("width", 1);
        boolean threeState = attributes.bool("tristate", false);
        boolean disabledZero = attributes.option("disabled", "Z", "Z", "0").equals("0");
        boolean hasEnable = attributes.bool("enable", enableDefault(version));

        int outputs = 1 << selectWidth;
        int selectMultiplier = selectBottomLeft ? 1 : -1;
        List<PortSpec> ports = new ArrayList<>();
        GridPoint select;
        if (outputs == 2) {
            GridPoint endZero;
            GridPoint endOne;
            switch (facing) {
                case WEST -> {
                    endZero = new GridPoint(-30, -10);
                    endOne = new GridPoint(-30, 10);
                    select = new GridPoint(-20, selectMultiplier * 20);
                }
                case NORTH -> {
                    endZero = new GridPoint(-10, -30);
                    endOne = new GridPoint(10, -30);
                    select = new GridPoint(selectMultiplier * -20, -20);
                }
                case SOUTH -> {
                    endZero = new GridPoint(-10, 30);
                    endOne = new GridPoint(10, 30);
                    select = new GridPoint(selectMultiplier * -20, 20);
                }
                default -> {
                    endZero = new GridPoint(30, -10);
                    endOne = new GridPoint(30, 10);
                    select = new GridPoint(20, selectMultiplier * 20);
                }
            }
            ports.add(PortSpec.at(endZero, dataWidth));
            ports.add(PortSpec.at(endOne, dataWidth));
        } else {
            int offsetX = -(outputs / 2) * 10;
            int stepX = 10;
            int offsetY = offsetX;
            int stepY = 10;
            switch (facing) {
                case WEST -> {
                    offsetX = -40;
                    stepX = 0;
                    select = new GridPoint(-20, selectMultiplier * (offsetY + 10 * outputs));
                }
                case NORTH -> {
                    offsetY = -40;
                    stepY = 0;
                    select = new GridPoint(selectMultiplier * offsetX, -20);
                }
                case SOUTH -> {
                    offsetY = 40;
                    stepY = 0;
                    select = new GridPoint(selectMultiplier * offsetX, 20);
                }
                default -> {
                    offsetX = 40;
                    stepX = 0;
                    select = new GridPoint(20, selectMultiplier * (offsetY + 10 * outputs));
                }
            }
            for (int outputIndex = 0; outputIndex < outputs; outputIndex++) {
                ports.add(PortSpec.at(offsetX, offsetY, dataWidth));
                offsetX += stepX;
                offsetY += stepY;
            }
        }
        GridPoint enable = select.translate(facing, -10);
        ports.add(PortSpec.at(select, selectWidth));
        if (hasEnable) ports.add(PortSpec.at(enable, 1));
        ports.add(PortSpec.at(0, 0, dataWidth));
        return new ComponentModel.Active(List.copyOf(ports),
                () -> new SelectorOutputsBehaviour(dataWidth, outputs, hasEnable, threeState, disabledZero, true));
    }

    static ComponentModel decoder(AttributeReader attributes, LogisimVersion version) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        boolean selectTopRight = attributes.option("selloc", "bl", "bl", "tr").equals("tr");
        int selectWidth = selectWidth(attributes);
        boolean threeState = attributes.bool("tristate", false);
        boolean disabledZero = attributes.option("disabled", "Z", "Z", "0").equals("0");
        boolean hasEnable = attributes.bool("enable", enableDefault(version));

        int outputs = 1 << selectWidth;
        List<PortSpec> ports = new ArrayList<>();
        if (outputs == 2) {
            GridPoint endZero;
            GridPoint endOne;
            if (facing == Facing.NORTH || facing == Facing.SOUTH) {
                int y = facing == Facing.NORTH ? -10 : 10;
                if (selectTopRight) {
                    endZero = new GridPoint(-30, y);
                    endOne = new GridPoint(-10, y);
                } else {
                    endZero = new GridPoint(10, y);
                    endOne = new GridPoint(30, y);
                }
            } else {
                int x = facing == Facing.WEST ? -10 : 10;
                if (selectTopRight) {
                    endZero = new GridPoint(x, 10);
                    endOne = new GridPoint(x, 30);
                } else {
                    endZero = new GridPoint(x, -30);
                    endOne = new GridPoint(x, -10);
                }
            }
            ports.add(PortSpec.at(endZero, 1));
            ports.add(PortSpec.at(endOne, 1));
        } else {
            int offsetX;
            int stepX;
            int offsetY;
            int stepY;
            if (facing == Facing.NORTH || facing == Facing.SOUTH) {
                offsetY = facing == Facing.NORTH ? -20 : 20;
                stepY = 0;
                offsetX = selectTopRight ? -10 * outputs : 0;
                stepX = 10;
            } else {
                offsetX = facing == Facing.WEST ? -20 : 20;
                stepX = 0;
                offsetY = selectTopRight ? 0 : -10 * outputs;
                stepY = 10;
            }
            for (int outputIndex = 0; outputIndex < outputs; outputIndex++) {
                ports.add(PortSpec.at(offsetX, offsetY, 1));
                offsetX += stepX;
                offsetY += stepY;
            }
        }
        GridPoint enable = GridPoint.ORIGIN.translate(facing, -10);
        ports.add(PortSpec.at(0, 0, selectWidth));
        if (hasEnable) ports.add(PortSpec.at(enable, 1));
        return new ComponentModel.Active(List.copyOf(ports),
                () -> new SelectorOutputsBehaviour(1, outputs, hasEnable, threeState, disabledZero, false));
    }

    private static int selectWidth(AttributeReader attributes) {
        int width = attributes.bitWidth("select", 1);
        if (width > 5) throw new UnsupportedCircuitException("Select width above 5");
        return width;
    }

    private static final class MultiplexerBehaviour implements ComponentBehaviour {
        private final int dataWidth;
        private final int inputs;
        private final boolean hasEnable;
        private final boolean disabledZero;

        MultiplexerBehaviour(int dataWidth, int inputs, boolean hasEnable, boolean disabledZero) {
            this.dataWidth = dataWidth;
            this.inputs = inputs;
            this.hasEnable = hasEnable;
            this.disabledZero = disabledZero;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue enable = hasEnable ? context.port(inputs + 1) : LogicValue.TRUE;
            LogicValue output;
            if (enable == LogicValue.FALSE) {
                output = LogicValue.repeat(disabledZero ? LogicValue.FALSE : LogicValue.UNKNOWN, dataWidth);
            } else if (enable == LogicValue.ERROR && context.isPortConnected(inputs + 1)) {
                output = LogicValue.error(dataWidth);
            } else {
                LogicValue select = context.port(inputs);
                if (select.isFullyDefined()) {
                    output = context.port(select.toInt());
                } else if (select.isErrorValue()) {
                    output = LogicValue.error(dataWidth);
                } else {
                    output = LogicValue.unknown(dataWidth);
                }
            }
            context.drive(inputs + (hasEnable ? 2 : 1), output, PLEXER_DELAY);
        }
    }

    private static final class SelectorOutputsBehaviour implements ComponentBehaviour {
        private final int dataWidth;
        private final int outputs;
        private final boolean hasEnable;
        private final boolean threeState;
        private final boolean disabledZero;
        private final boolean forwardsData;

        SelectorOutputsBehaviour(int dataWidth, int outputs, boolean hasEnable, boolean threeState, boolean disabledZero, boolean forwardsData) {
            this.dataWidth = dataWidth;
            this.outputs = outputs;
            this.hasEnable = hasEnable;
            this.threeState = threeState;
            this.disabledZero = disabledZero;
            this.forwardsData = forwardsData;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue enable = hasEnable ? context.port(outputs + 1) : LogicValue.TRUE;
            LogicValue others = threeState ? LogicValue.unknown(dataWidth) : LogicValue.known(dataWidth, 0);
            int selectedIndex = -1;
            LogicValue selectedValue = null;
            if (enable == LogicValue.FALSE) {
                others = LogicValue.repeat(disabledZero ? LogicValue.FALSE : LogicValue.UNKNOWN, dataWidth);
            } else if (enable == LogicValue.ERROR && context.isPortConnected(outputs + 1)) {
                others = LogicValue.error(dataWidth);
            } else {
                LogicValue select = context.port(outputs);
                if (select.isFullyDefined()) {
                    selectedIndex = select.toInt();
                    selectedValue = forwardsData ? context.port(outputs + (hasEnable ? 2 : 1)) : LogicValue.TRUE;
                } else if (select.isErrorValue()) {
                    others = LogicValue.error(dataWidth);
                } else {
                    others = LogicValue.unknown(dataWidth);
                }
            }
            for (int outputIndex = 0; outputIndex < outputs; outputIndex++) {
                context.drive(outputIndex, outputIndex == selectedIndex ? selectedValue : others, PLEXER_DELAY);
            }
        }
    }
}
