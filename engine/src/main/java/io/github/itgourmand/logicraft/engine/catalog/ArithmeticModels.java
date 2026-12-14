package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.Arrays;
import java.util.List;

final class ArithmeticModels {
    private ArithmeticModels() {
    }

    private static final int INPUT_A = 0;
    private static final int INPUT_B = 1;
    private static final int OUTPUT = 2;
    private static final int UPPER_PORT = 3;
    private static final int LOWER_PORT = 4;

    private static List<PortSpec> twoOperandPorts(int dataWidth, int upperWidth, int lowerWidth) {
        return List.of(
                PortSpec.at(-40, -10, dataWidth),
                PortSpec.at(-40, 10, dataWidth),
                PortSpec.at(0, 0, dataWidth),
                PortSpec.at(-20, -20, upperWidth),
                PortSpec.at(-20, 20, lowerWidth));
    }

    /** Without the carry, borrow or upper half: A and B in, the result out. */
    private static ComponentModel minimalWhenChosen(AttributeReader attributes, ComponentModel.Active full) {
        return MinimalVariant.isChosen(attributes) ? MinimalVariant.keeping(full, INPUT_A, INPUT_B, OUTPUT) : full;
    }

    static ComponentModel adder(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        return minimalWhenChosen(attributes, new ComponentModel.Active(twoOperandPorts(width, 1, 1), () -> context -> {
            LogicValue[] sum = computeSum(width, context.port(INPUT_A), context.port(INPUT_B), context.port(UPPER_PORT));
            int delay = width + 2;
            context.drive(OUTPUT, sum[0], delay);
            context.drive(LOWER_PORT, sum[1], delay);
        }));
    }

    static ComponentModel subtractor(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        return minimalWhenChosen(attributes, new ComponentModel.Active(twoOperandPorts(width, 1, 1), () -> context -> {
            LogicValue borrowIn = context.port(UPPER_PORT);
            if (borrowIn == LogicValue.UNKNOWN || borrowIn.isNothing()) borrowIn = LogicValue.FALSE;
            LogicValue[] sum = computeSum(width, context.port(INPUT_A), context.port(INPUT_B).not(), borrowIn.not());
            int delay = width + 4;
            context.drive(OUTPUT, sum[0], delay);
            context.drive(LOWER_PORT, sum[1].not(), delay);
        }));
    }

    static LogicValue[] computeSum(int width, LogicValue a, LogicValue b, LogicValue carryIn) {
        LogicValue carry = carryIn;
        if (carry == LogicValue.UNKNOWN || carry.isNothing()) carry = LogicValue.FALSE;
        if (a.isFullyDefined() && b.isFullyDefined() && carry.isFullyDefined()) {
            long mask = width >= 32 ? 0xFFFFFFFFL : (1L << width) - 1;
            long sum = (a.toInt() & mask) + (b.toInt() & mask) + (carry.toInt() & mask);
            return new LogicValue[]{LogicValue.known(width, (int) sum), ((sum >> width) & 1) == 0 ? LogicValue.FALSE : LogicValue.TRUE};
        }
        LogicValue[] bits = new LogicValue[width];
        for (int bitIndex = 0; bitIndex < width; bitIndex++) {
            if (carry == LogicValue.ERROR) {
                bits[bitIndex] = LogicValue.ERROR;
            } else if (carry == LogicValue.UNKNOWN) {
                bits[bitIndex] = LogicValue.UNKNOWN;
            } else {
                LogicValue bitA = a.bit(bitIndex);
                LogicValue bitB = b.bit(bitIndex);
                if (bitA == LogicValue.ERROR || bitB == LogicValue.ERROR) {
                    bits[bitIndex] = LogicValue.ERROR;
                    carry = LogicValue.ERROR;
                } else if (bitA == LogicValue.UNKNOWN || bitB == LogicValue.UNKNOWN) {
                    bits[bitIndex] = LogicValue.UNKNOWN;
                    carry = LogicValue.UNKNOWN;
                } else {
                    int bitSum = (bitA == LogicValue.TRUE ? 1 : 0) + (bitB == LogicValue.TRUE ? 1 : 0) + (carry == LogicValue.TRUE ? 1 : 0);
                    bits[bitIndex] = (bitSum & 1) == 1 ? LogicValue.TRUE : LogicValue.FALSE;
                    carry = bitSum >= 2 ? LogicValue.TRUE : LogicValue.FALSE;
                }
            }
        }
        return new LogicValue[]{LogicValue.fromBits(bits), carry};
    }

    static ComponentModel multiplier(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        return minimalWhenChosen(attributes, new ComponentModel.Active(twoOperandPorts(width, width, width), () -> context -> {
            LogicValue a = context.port(INPUT_A);
            LogicValue b = context.port(INPUT_B);
            LogicValue carryIn = context.port(UPPER_PORT);
            if (carryIn.isNothing() || carryIn.isUnknown()) carryIn = LogicValue.known(width, 0);
            LogicValue product;
            LogicValue upper;
            if (a.isFullyDefined() && b.isFullyDefined() && carryIn.isFullyDefined()) {
                long sum = (long) a.toInt() * (long) b.toInt() + (long) carryIn.toInt();
                product = LogicValue.known(width, (int) sum);
                upper = LogicValue.known(width, (int) (sum >> width));
            } else {
                LogicValue[] bitsA = a.bits();
                LogicValue[] bitsB = b.bits();
                LogicValue[] bitsCarry = carryIn.bits();
                int known = Math.min(Math.min(firstUndefined(bitsA), firstUndefined(bitsB)), firstUndefined(bitsCarry));
                int error = Math.min(Math.min(firstError(bitsA), firstError(bitsB)), firstError(bitsCarry));
                int partial = knownPrefix(bitsA) * knownPrefix(bitsB) + knownPrefix(bitsCarry);
                LogicValue[] bits = new LogicValue[width];
                for (int bitIndex = 0; bitIndex < width; bitIndex++) {
                    if (bitIndex < known) {
                        bits[bitIndex] = (partial & (1 << bitIndex)) != 0 ? LogicValue.TRUE : LogicValue.FALSE;
                    } else if (bitIndex < error) {
                        bits[bitIndex] = LogicValue.UNKNOWN;
                    } else {
                        bits[bitIndex] = LogicValue.ERROR;
                    }
                }
                product = LogicValue.fromBits(bits);
                upper = error < width ? LogicValue.error(width) : LogicValue.unknown(width);
            }
            int delay = width * (width + 2);
            context.drive(OUTPUT, product, delay);
            context.drive(LOWER_PORT, upper, delay);
        }));
    }

    private static int firstUndefined(LogicValue[] bits) {
        for (int index = 0; index < bits.length; index++) if (!bits[index].isFullyDefined()) return index;
        return bits.length;
    }

    private static int firstError(LogicValue[] bits) {
        for (int index = 0; index < bits.length; index++) if (bits[index].isErrorValue()) return index;
        return bits.length;
    }

    private static int knownPrefix(LogicValue[] bits) {
        int result = 0;
        for (int index = 0; index < bits.length; index++) {
            int bitValue = bits[index].toInt();
            if (bitValue < 0) return result;
            result |= bitValue << index;
        }
        return result;
    }

    static ComponentModel divider(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        return minimalWhenChosen(attributes, new ComponentModel.Active(twoOperandPorts(width, width, width), () -> context -> {
            LogicValue a = context.port(INPUT_A);
            LogicValue b = context.port(INPUT_B);
            LogicValue upper = context.port(UPPER_PORT);
            if (upper.isNothing() || upper.isUnknown()) upper = LogicValue.known(width, 0);
            LogicValue quotient;
            LogicValue remainder;
            if (a.isFullyDefined() && b.isFullyDefined() && upper.isFullyDefined()) {
                long numerator = ((long) upper.toInt() << width) | ((long) a.toInt() & 0xFFFFFFFFL);
                long denominator = (long) b.toInt() & 0xFFFFFFFFL;
                if (denominator == 0) denominator = 1;
                long result = numerator / denominator;
                long rest = numerator % denominator;
                if (rest < 0) {
                    rest += denominator;
                    result--;
                }
                quotient = LogicValue.known(width, (int) result);
                remainder = LogicValue.known(width, (int) rest);
            } else if (a.isErrorValue() || b.isErrorValue() || upper.isErrorValue()) {
                quotient = LogicValue.error(width);
                remainder = LogicValue.error(width);
            } else {
                quotient = LogicValue.unknown(width);
                remainder = LogicValue.unknown(width);
            }
            int delay = width * (width + 2);
            context.drive(OUTPUT, quotient, delay);
            context.drive(LOWER_PORT, remainder, delay);
        }));
    }

    static ComponentModel negator(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        return new ComponentModel.Active(List.of(PortSpec.at(-40, 0, width), PortSpec.at(0, 0, width)), () -> context -> {
            LogicValue input = context.port(0);
            LogicValue output;
            if (input.isFullyDefined()) {
                output = LogicValue.known(input.width(), -input.toInt());
            } else {
                LogicValue[] bits = input.bits();
                LogicValue fill = LogicValue.FALSE;
                int position = 0;
                while (position < bits.length) {
                    if (bits[position] == LogicValue.FALSE) {
                        bits[position] = fill;
                    } else if (bits[position] == LogicValue.TRUE) {
                        if (fill != LogicValue.FALSE) bits[position] = fill;
                        position++;
                        break;
                    } else if (bits[position] == LogicValue.ERROR) {
                        fill = LogicValue.ERROR;
                    } else {
                        if (fill == LogicValue.FALSE) fill = bits[position];
                        else bits[position] = fill;
                    }
                    position++;
                }
                while (position < bits.length) {
                    if (bits[position] == LogicValue.TRUE) bits[position] = LogicValue.FALSE;
                    else if (bits[position] == LogicValue.FALSE) bits[position] = LogicValue.TRUE;
                    position++;
                }
                output = LogicValue.fromBits(bits);
            }
            context.drive(1, output, width + 2);
        });
    }

    static ComponentModel comparator(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        boolean unsigned = attributes.option("mode", "twosComplement", "twosComplement", "unsigned").equals("unsigned");
        List<PortSpec> ports = List.of(
                PortSpec.at(-40, -10, width), PortSpec.at(-40, 10, width),
                PortSpec.at(0, -10, 1), PortSpec.at(0, 0, 1), PortSpec.at(0, 10, 1));
        return new ComponentModel.Active(ports, () -> context -> {
            LogicValue greater = LogicValue.FALSE;
            LogicValue equal = LogicValue.TRUE;
            LogicValue less = LogicValue.FALSE;
            LogicValue[] bitsA = context.port(0).bits();
            LogicValue[] bitsB = context.port(1).bits();
            int longest = Math.max(bitsA.length, bitsB.length);
            for (int position = longest - 1; position >= 0; position--) {
                LogicValue bitA = position < bitsA.length ? bitsA[position] : LogicValue.ERROR;
                LogicValue bitB = position < bitsB.length ? bitsB[position] : LogicValue.ERROR;
                if (position == bitsA.length - 1 && bitA != bitB && !unsigned) {
                    LogicValue swap = bitA;
                    bitA = bitB;
                    bitB = swap;
                }
                if (bitA == LogicValue.ERROR || bitB == LogicValue.ERROR) {
                    greater = LogicValue.ERROR;
                    equal = LogicValue.ERROR;
                    less = LogicValue.ERROR;
                    break;
                } else if (bitA == LogicValue.UNKNOWN || bitB == LogicValue.UNKNOWN) {
                    greater = LogicValue.UNKNOWN;
                    equal = LogicValue.UNKNOWN;
                    less = LogicValue.UNKNOWN;
                    break;
                } else if (bitA != bitB) {
                    equal = LogicValue.FALSE;
                    if (bitA == LogicValue.TRUE) greater = LogicValue.TRUE;
                    else less = LogicValue.TRUE;
                    break;
                }
            }
            int delay = width + 2;
            context.drive(2, greater, delay);
            context.drive(3, equal, delay);
            context.drive(4, less, delay);
        });
    }

    static ComponentModel shifter(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        String shift = attributes.option("shift", "ll", "ll", "lr", "ar", "rl", "rr");
        int shiftWidth = 1;
        while ((1 << shiftWidth) < width) shiftWidth++;
        List<PortSpec> ports = List.of(PortSpec.at(-40, -10, width), PortSpec.at(-40, 10, shiftWidth), PortSpec.at(0, 0, width));
        return new ComponentModel.Active(ports, () -> new ShifterBehaviour(width, shift));
    }

    private static final class ShifterBehaviour implements ComponentBehaviour {
        private final int bits;
        private final String shift;

        ShifterBehaviour(int bits, String shift) {
            this.bits = bits;
            this.shift = shift;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue input = context.port(0);
            LogicValue distanceValue = context.port(1);
            LogicValue output;
            if (distanceValue.isFullyDefined() && input.width() == bits) {
                int distance = distanceValue.toInt();
                if (distance == 0) {
                    output = input;
                } else if (input.isFullyDefined()) {
                    output = LogicValue.known(bits, shiftKnown(input.toInt(), distance));
                } else {
                    output = LogicValue.fromBits(shiftBits(input.bits(), distance));
                }
            } else {
                output = LogicValue.error(bits);
            }
            context.drive(2, output, bits * 3);
        }

        private int shiftKnown(int x, int distance) {
            int d = distance;
            switch (shift) {
                case "lr" -> {
                    return x >>> d;
                }
                case "ar" -> {
                    if (d >= bits) d = bits - 1;
                    return x >> d | ((x << (32 - bits)) >> (32 - bits + d));
                }
                case "rr" -> {
                    if (d >= bits) d -= bits;
                    return (x >>> d) | (x << (bits - d));
                }
                case "rl" -> {
                    if (d >= bits) d -= bits;
                    return (x << d) | (x >>> (bits - d));
                }
                default -> {
                    return x << d;
                }
            }
        }

        private LogicValue[] shiftBits(LogicValue[] x, int distance) {
            LogicValue[] y = new LogicValue[bits];
            int d = distance;
            switch (shift) {
                case "lr" -> {
                    if (d >= bits) d = bits;
                    System.arraycopy(x, d, y, 0, bits - d);
                    Arrays.fill(y, bits - d, bits, LogicValue.FALSE);
                }
                case "ar" -> {
                    if (d >= bits) d = bits;
                    System.arraycopy(x, d, y, 0, x.length - d);
                    Arrays.fill(y, bits - d, y.length, x[bits - 1]);
                }
                case "rr" -> {
                    if (d >= bits) d -= bits;
                    System.arraycopy(x, d, y, 0, bits - d);
                    System.arraycopy(x, 0, y, bits - d, d);
                }
                case "rl" -> {
                    if (d >= bits) d -= bits;
                    System.arraycopy(x, x.length - d, y, 0, d);
                    System.arraycopy(x, 0, y, d, bits - d);
                }
                default -> {
                    if (d >= bits) d = bits;
                    Arrays.fill(y, 0, d, LogicValue.FALSE);
                    System.arraycopy(x, 0, y, d, bits - d);
                }
            }
            return y;
        }
    }
}
