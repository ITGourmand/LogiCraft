package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.List;

final class GateModels {
    static final int GATE_DELAY = 1;

    private GateModels() {
    }

    enum GateFunction {
        AND(0, false), OR(0, false), NAND(0, true), NOR(0, true),
        XOR(10, false), XNOR(10, true), ODD_PARITY(0, false), EVEN_PARITY(0, false);

        final int bonusWidth;
        final boolean negatesOutput;

        GateFunction(int bonusWidth, boolean negatesOutput) {
            this.bonusWidth = bonusWidth;
            this.negatesOutput = negatesOutput;
        }

        boolean isExclusive() {
            return this == XOR || this == XNOR;
        }
    }

    static ComponentModel multiInputGate(GateFunction function, AttributeReader attributes) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        int width = attributes.bitWidth("width", 1);
        int size = Integer.parseInt(attributes.option("size", "50", "30", "50", "70"));
        int inputCount = attributes.decimal("inputs", 5);
        if (inputCount < 2 || inputCount > 32) throw new UnsupportedCircuitException("Gate with " + inputCount + " inputs");
        String outputType = attributes.option("out", "01", "01", "0Z", "Z1");
        boolean oddParityBehaviour = function.isExclusive() && attributes.option("xor", "1", "1", "odd").equals("odd");
        int negatedMask = 0;
        for (int inputIndex = 0; inputIndex < inputCount; inputIndex++) {
            if (attributes.bool("negate" + inputIndex, false)) negatedMask |= 1 << inputIndex;
        }

        List<PortSpec> ports = new ArrayList<>(inputCount + 1);
        ports.add(PortSpec.at(0, 0, width));
        for (int inputIndex = 0; inputIndex < inputCount; inputIndex++) {
            ports.add(PortSpec.at(inputOffset(function, facing, size, inputCount, negatedMask, inputIndex), width));
        }
        int finalNegatedMask = negatedMask;
        return new ComponentModel.Active(List.copyOf(ports),
                () -> new MultiInputGateBehaviour(function, width, inputCount, finalNegatedMask, outputType, oddParityBehaviour));
    }

    private static GridPoint inputOffset(GateFunction function, Facing facing, int size, int inputs, int negatedMask, int index) {
        int axisLength = size + function.bonusWidth + (function.negatesOutput ? 10 : 0);
        int skipStart;
        int skipDistance;
        int skipLowerEven;
        if (inputs <= 3) {
            if (size < 40) {
                skipStart = -5;
                skipDistance = 10;
                skipLowerEven = 10;
            } else if (size < 60 || inputs <= 2) {
                skipStart = -10;
                skipDistance = 20;
                skipLowerEven = 20;
            } else {
                skipStart = -15;
                skipDistance = 30;
                skipLowerEven = 30;
            }
        } else if (inputs == 4 && size >= 60) {
            skipStart = -5;
            skipDistance = 20;
            skipLowerEven = 0;
        } else {
            skipStart = -5;
            skipDistance = 10;
            skipLowerEven = 10;
        }
        int perpendicular;
        if ((inputs & 1) == 1) {
            perpendicular = skipStart * (inputs - 1) + skipDistance * index;
        } else {
            perpendicular = skipStart * inputs + skipDistance * index;
            if (index >= inputs / 2) perpendicular += skipLowerEven;
        }
        int along = axisLength + (((negatedMask >> index) & 1) == 1 ? 10 : 0);
        return switch (facing) {
            case NORTH -> new GridPoint(perpendicular, along);
            case SOUTH -> new GridPoint(perpendicular, -along);
            case WEST -> new GridPoint(along, perpendicular);
            case EAST -> new GridPoint(-along, perpendicular);
        };
    }

    static ComponentModel notGate(AttributeReader attributes) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        int width = attributes.bitWidth("width", 1);
        int size = Integer.parseInt(attributes.option("size", "30", "20", "30"));
        String outputType = attributes.option("out", "01", "01", "0Z", "Z1");
        GridPoint input = GridPoint.ORIGIN.translate(facing, size == 20 ? -20 : -30);
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, width), PortSpec.at(input, width)),
                () -> new SingleInputGateBehaviour(true, width, outputType));
    }

    static ComponentModel buffer(AttributeReader attributes) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        int width = attributes.bitWidth("width", 1);
        String outputType = attributes.option("out", "01", "01", "0Z", "Z1");
        GridPoint input = GridPoint.ORIGIN.translate(facing, -20);
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, width), PortSpec.at(input, width)),
                () -> new SingleInputGateBehaviour(false, width, outputType));
    }

    static ComponentModel controlledBuffer(boolean isInverter, AttributeReader attributes) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        int width = attributes.bitWidth("width", 1);
        boolean narrow = isInverter && attributes.option("size", "30", "20", "30").equals("20");
        boolean leftHanded = attributes.option("control", "right", "right", "left").equals("left");
        int boundsLength = isInverter && !narrow ? 30 : 20;
        int extra = Math.max(boundsLength, 20) - 20;
        Facing back = facing.reverse();
        GridPoint input = GridPoint.ORIGIN.translate(back, 20 + extra);
        GridPoint control = GridPoint.ORIGIN.translate(back, 10 + extra, leftHanded ? 10 : -10);
        return new ComponentModel.Active(
                List.of(PortSpec.at(0, 0, width), PortSpec.at(input, width), PortSpec.at(control, 1)),
                () -> new ControlledBufferBehaviour(isInverter, width));
    }

    static LogicValue pullOutput(LogicValue value, String outputType) {
        if (outputType.equals("01")) return value;
        LogicValue[] bits = value.bits();
        for (int bitIndex = 0; bitIndex < bits.length; bitIndex++) {
            if (outputType.equals("0Z") && bits[bitIndex] == LogicValue.TRUE) bits[bitIndex] = LogicValue.UNKNOWN;
            if (outputType.equals("Z1") && bits[bitIndex] == LogicValue.FALSE) bits[bitIndex] = LogicValue.UNKNOWN;
        }
        return LogicValue.fromBits(bits);
    }

    static LogicValue exactlyOne(LogicValue[] inputs, int inputCount) {
        int width = inputs[0].width();
        LogicValue[] result = new LogicValue[width];
        for (int bitIndex = 0; bitIndex < width; bitIndex++) {
            int trueCount = 0;
            for (int inputIndex = 0; inputIndex < inputCount; inputIndex++) {
                LogicValue bit = inputs[inputIndex].bit(bitIndex);
                if (bit == LogicValue.TRUE) {
                    trueCount++;
                } else if (bit != LogicValue.FALSE) {
                    trueCount = -1;
                    break;
                }
            }
            result[bitIndex] = trueCount < 0 ? LogicValue.ERROR : trueCount == 1 ? LogicValue.TRUE : LogicValue.FALSE;
        }
        return LogicValue.fromBits(result);
    }

    private static final class MultiInputGateBehaviour implements ComponentBehaviour {
        private final GateFunction function;
        private final int width;
        private final int inputCount;
        private final int negatedMask;
        private final String outputType;
        private final boolean oddParityBehaviour;
        private final LogicValue[] connectedInputs;

        MultiInputGateBehaviour(GateFunction function, int width, int inputCount, int negatedMask, String outputType, boolean oddParityBehaviour) {
            this.function = function;
            this.width = width;
            this.inputCount = inputCount;
            this.negatedMask = negatedMask;
            this.outputType = outputType;
            this.oddParityBehaviour = oddParityBehaviour;
            this.connectedInputs = new LogicValue[inputCount];
        }

        @Override
        public void propagate(ElementContext context) {
            int connectedCount = 0;
            boolean undefinedInputIsError = false;
            for (int inputIndex = 0; inputIndex < inputCount; inputIndex++) {
                int portIndex = inputIndex + 1;
                if (context.isPortConnected(portIndex)) {
                    LogicValue input = context.port(portIndex);
                    connectedInputs[connectedCount++] = ((negatedMask >> inputIndex) & 1) == 1 ? input.not() : input;
                } else if (context.options().undefinedGateInputIsError()) {
                    undefinedInputIsError = true;
                }
            }
            LogicValue output;
            if (connectedCount == 0 || undefinedInputIsError) {
                output = LogicValue.error(width);
            } else {
                output = pullOutput(compute(connectedCount), outputType);
            }
            context.drive(0, output, GATE_DELAY);
        }

        private LogicValue compute(int count) {
            LogicValue result = connectedInputs[0];
            switch (function) {
                case AND, NAND -> {
                    for (int index = 1; index < count; index++) result = result.and(connectedInputs[index]);
                }
                case OR, NOR -> {
                    for (int index = 1; index < count; index++) result = result.or(connectedInputs[index]);
                }
                case ODD_PARITY, EVEN_PARITY -> {
                    for (int index = 1; index < count; index++) result = result.xor(connectedInputs[index]);
                }
                case XOR, XNOR -> {
                    if (oddParityBehaviour) {
                        for (int index = 1; index < count; index++) result = result.xor(connectedInputs[index]);
                    } else {
                        result = exactlyOne(connectedInputs, count);
                    }
                }
            }
            if (function.negatesOutput || function == GateFunction.EVEN_PARITY) result = result.not();
            return result;
        }
    }

    private static final class SingleInputGateBehaviour implements ComponentBehaviour {
        private final boolean inverts;
        private final int width;
        private final String outputType;

        SingleInputGateBehaviour(boolean inverts, int width, String outputType) {
            this.inverts = inverts;
            this.width = width;
            this.outputType = outputType;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue input = context.port(1);
            LogicValue output = inverts ? input.not() : input;
            context.drive(0, repair(context, output), GATE_DELAY);
        }

        private LogicValue repair(ElementContext context, LogicValue value) {
            LogicValue repaired = value;
            if (context.options().undefinedGateInputIsError() && !(value.width() == width && value.isFullyDefined())) {
                LogicValue[] bits = new LogicValue[width];
                for (int bitIndex = 0; bitIndex < width; bitIndex++) {
                    LogicValue bit = bitIndex < value.width() ? value.bit(bitIndex) : LogicValue.ERROR;
                    bits[bitIndex] = bit.isFullyDefined() ? bit : LogicValue.ERROR;
                }
                repaired = LogicValue.fromBits(bits);
            }
            return pullOutput(repaired, outputType);
        }
    }

    private static final class ControlledBufferBehaviour implements ComponentBehaviour {
        private final boolean isInverter;
        private final int width;

        ControlledBufferBehaviour(boolean isInverter, int width) {
            this.isInverter = isInverter;
            this.width = width;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue control = context.port(2);
            if (control == LogicValue.TRUE) {
                LogicValue input = context.port(1);
                context.drive(0, isInverter ? input.not() : input, GATE_DELAY);
            } else if (control == LogicValue.ERROR || control == LogicValue.UNKNOWN) {
                context.drive(0, LogicValue.error(width), GATE_DELAY);
            } else if (control.isNothing() && context.options().undefinedGateInputIsError()) {
                context.drive(0, LogicValue.error(width), GATE_DELAY);
            } else {
                context.drive(0, LogicValue.unknown(width), GATE_DELAY);
            }
        }
    }
}
