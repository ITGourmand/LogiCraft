package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.circ.LogisimVersion;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.List;

final class WiringModels {
    private WiringModels() {
    }

    static ComponentModel pin(AttributeReader attributes) {
        return new ComponentModel.Pin(
                attributes.bool("output", false),
                attributes.bitWidth("width", 1),
                attributes.bool("tristate", true),
                attributes.option("pull", "none", "none", "up", "down"),
                attributes.text("label", "").trim(),
                attributes.facing("facing", Facing.EAST));
    }

    static ComponentModel tunnel(AttributeReader attributes) {
        return new ComponentModel.Tunnel(attributes.bitWidth("width", 1), attributes.text("label", "").trim());
    }

    static ComponentModel probe() {
        return new ComponentModel.Passive(List.of(PortSpec.at(0, 0, PortSpec.FLEXIBLE_WIDTH)));
    }

    static ComponentModel pullResistor(AttributeReader attributes) {
        String pull = attributes.option("pull", "0", "0", "1", "X");
        LogicValue pullValue = switch (pull) {
            case "1" -> LogicValue.TRUE;
            case "X" -> LogicValue.ERROR;
            default -> LogicValue.FALSE;
        };
        return new ComponentModel.PullResistor(pullValue);
    }

    static ComponentModel constant(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 1);
        int value = attributes.hexadecimal("value", 1);
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, width)),
                () -> new ConstantDriverBehaviour(LogicValue.known(width, value)));
    }

    static ComponentModel power(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 1);
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, width)),
                () -> new ConstantDriverBehaviour(LogicValue.repeat(LogicValue.TRUE, width)));
    }

    static ComponentModel ground(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 1);
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, width)),
                () -> new ConstantDriverBehaviour(LogicValue.repeat(LogicValue.FALSE, width)));
    }

    static ComponentModel clock(AttributeReader attributes) {
        int highDuration = Math.max(1, attributes.decimal("highDuration", 1));
        int lowDuration = Math.max(1, attributes.decimal("lowDuration", 1));
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, 1)),
                () -> new ClockBehaviour(highDuration, lowDuration));
    }

    static ComponentModel bitExtender(AttributeReader attributes) {
        int inputWidth = attributes.bitWidth("in_width", 8);
        int outputWidth = attributes.bitWidth("out_width", 16);
        String type = attributes.option("type", "zero", "zero", "one", "sign", "input");
        List<PortSpec> ports = new ArrayList<>();
        ports.add(PortSpec.at(0, 0, outputWidth));
        ports.add(PortSpec.at(-40, 0, inputWidth));
        if (type.equals("input")) ports.add(PortSpec.at(-20, -20, 1));
        return new ComponentModel.Active(List.copyOf(ports), () -> new BitExtenderBehaviour(outputWidth, type));
    }

    static ComponentModel splitter(AttributeReader attributes, LogisimVersion version) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        int fanout = attributes.decimal("fanout", 2);
        if (fanout < 1 || fanout > 32) throw new UnsupportedCircuitException("Splitter fanout " + fanout);
        int incomingWidth = attributes.bitWidth("incoming", 2);
        String defaultAppearance = version.isAtLeast(2, 6, 3, 202) ? "left" : "legacy";
        String appearance = attributes.option("appear", defaultAppearance, "left", "right", "center", "legacy");

        int[] bitEnd = defaultDistribution(fanout, incomingWidth);
        for (int bitIndex = 0; bitIndex < incomingWidth; bitIndex++) {
            String declared = attributes.text("bit" + bitIndex, null);
            int requestedEnd = declared == null ? bitIndex + 1
                    : declared.trim().equals("none") ? 0 : 1 + Integer.parseInt(declared.trim());
            if (requestedEnd >= 0 && requestedEnd <= fanout) bitEnd[bitIndex] = requestedEnd;
        }

        int[] bitThread = new int[incomingWidth];
        int[] endWidths = new int[fanout + 1];
        endWidths[0] = incomingWidth;
        for (int bitIndex = 0; bitIndex < incomingWidth; bitIndex++) {
            int end = bitEnd[bitIndex];
            if (end > 0) {
                bitThread[bitIndex] = endWidths[end];
                endWidths[end]++;
            } else {
                bitThread[bitIndex] = -1;
            }
        }

        int justify = switch (appearance) {
            case "right" -> 1;
            case "center", "legacy" -> 0;
            default -> -1;
        };
        int spread = 20;
        int endZeroX;
        int endZeroY;
        int endStepX;
        int endStepY;
        if (facing == Facing.NORTH || facing == Facing.SOUTH) {
            int sign = facing == Facing.NORTH ? 1 : -1;
            endZeroX = justify == 0 ? 10 * ((fanout + 1) / 2 - 1) : sign * justify < 0 ? -10 : 10 * fanout;
            endZeroY = -sign * spread;
            endStepX = -10;
            endStepY = 0;
        } else {
            int sign = facing == Facing.WEST ? -1 : 1;
            endZeroX = sign * spread;
            endZeroY = justify == 0 ? -10 * (fanout / 2) : sign * justify > 0 ? 10 : -10 * fanout;
            endStepX = 0;
            endStepY = 10;
        }
        List<GridPoint> endOffsets = new ArrayList<>(fanout + 1);
        endOffsets.add(GridPoint.ORIGIN);
        for (int endIndex = 0; endIndex < fanout; endIndex++) {
            endOffsets.add(new GridPoint(endZeroX + endStepX * endIndex, endZeroY + endStepY * endIndex));
        }
        return new ComponentModel.Splitter(List.copyOf(endOffsets), endWidths, bitEnd, bitThread);
    }

    private static int[] defaultDistribution(int fanout, int bits) {
        int[] distribution = new int[bits];
        if (fanout >= bits) {
            for (int bitIndex = 0; bitIndex < bits; bitIndex++) distribution[bitIndex] = bitIndex + 1;
            return distribution;
        }
        int threadsPerEnd = bits / fanout;
        int endsWithExtra = bits % fanout;
        int currentEnd = -1;
        int leftInEnd = 0;
        for (int bitIndex = 0; bitIndex < bits; bitIndex++) {
            if (leftInEnd == 0) {
                currentEnd++;
                leftInEnd = threadsPerEnd;
                if (endsWithExtra > 0) {
                    leftInEnd++;
                    endsWithExtra--;
                }
            }
            distribution[bitIndex] = 1 + currentEnd;
            leftInEnd--;
        }
        return distribution;
    }

    static final class ConstantDriverBehaviour implements ComponentBehaviour {
        private final LogicValue drivenValue;

        ConstantDriverBehaviour(LogicValue drivenValue) {
            this.drivenValue = drivenValue;
        }

        @Override
        public void propagate(ElementContext context) {
            context.drive(0, drivenValue, 1);
        }
    }

    static final class ClockBehaviour implements ComponentBehaviour {
        private final int highDuration;
        private final int lowDuration;
        private LogicValue sending = LogicValue.FALSE;

        ClockBehaviour(int highDuration, int lowDuration) {
            this.highDuration = highDuration;
            this.lowDuration = lowDuration;
        }

        @Override
        public void propagate(ElementContext context) {
            if (!context.port(0).equals(sending)) context.drive(0, sending, 1);
        }

        @Override
        public boolean advanceToTick(long tickCount) {
            boolean isLow = tickCount % (highDuration + lowDuration) < lowDuration;
            LogicValue desired = isLow ? LogicValue.FALSE : LogicValue.TRUE;
            if (desired.equals(sending)) return false;
            sending = desired;
            return true;
        }

        @Override
        public boolean advancesWithTicks() {
            return true;
        }
    }

    private static final class BitExtenderBehaviour implements ComponentBehaviour {
        private final int outputWidth;
        private final String type;

        BitExtenderBehaviour(int outputWidth, String type) {
            this.outputWidth = outputWidth;
            this.type = type;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue input = context.port(1);
            LogicValue extension;
            switch (type) {
                case "one" -> extension = LogicValue.TRUE;
                case "sign" -> extension = input.width() > 0 ? input.bit(input.width() - 1) : LogicValue.ERROR;
                case "input" -> {
                    extension = context.port(2);
                    if (extension.width() != 1) extension = LogicValue.ERROR;
                }
                default -> extension = LogicValue.FALSE;
            }
            context.drive(0, input.withWidth(outputWidth, extension), 1);
        }
    }
}
