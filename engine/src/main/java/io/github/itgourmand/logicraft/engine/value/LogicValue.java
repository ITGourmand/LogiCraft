package io.github.itgourmand.logicraft.engine.value;

public final class LogicValue {
    public static final int MAXIMUM_WIDTH = 32;

    public static final LogicValue NOTHING = new LogicValue(0, 0, 0, 0);
    public static final LogicValue FALSE = new LogicValue(1, 0, 0, 0);
    public static final LogicValue TRUE = new LogicValue(1, 0, 0, 1);
    public static final LogicValue UNKNOWN = new LogicValue(1, 0, 1, 0);
    public static final LogicValue ERROR = new LogicValue(1, 1, 0, 0);

    private final int width;
    private final int errorBits;
    private final int unknownBits;
    private final int valueBits;

    private LogicValue(int width, int errorBits, int unknownBits, int valueBits) {
        this.width = width;
        this.errorBits = errorBits;
        this.unknownBits = unknownBits;
        this.valueBits = valueBits;
    }

    public static int maskForWidth(int width) {
        return width >= 32 ? -1 : (1 << width) - 1;
    }

    public static LogicValue of(int width, int errorBits, int unknownBits, int valueBits) {
        if (width <= 0) return NOTHING;
        if (width > MAXIMUM_WIDTH) throw new IllegalArgumentException("Width above " + MAXIMUM_WIDTH + ": " + width);
        int mask = maskForWidth(width);
        int normalizedError = errorBits & mask;
        int normalizedUnknown = unknownBits & mask & ~normalizedError;
        int normalizedValue = valueBits & mask & ~normalizedUnknown & ~normalizedError;
        if (width == 1) {
            if (normalizedError != 0) return ERROR;
            if (normalizedUnknown != 0) return UNKNOWN;
            return normalizedValue != 0 ? TRUE : FALSE;
        }
        return new LogicValue(width, normalizedError, normalizedUnknown, normalizedValue);
    }

    public static LogicValue known(int width, int value) {
        return of(width, 0, 0, value);
    }

    public static LogicValue unknown(int width) {
        return of(width, 0, -1, 0);
    }

    public static LogicValue error(int width) {
        return of(width, -1, 0, 0);
    }

    public static LogicValue repeat(LogicValue singleBit, int width) {
        if (singleBit.width != 1) throw new IllegalArgumentException("Repeated value must be one bit wide");
        int all = maskForWidth(width);
        return of(width, singleBit.errorBits != 0 ? all : 0, singleBit.unknownBits != 0 ? all : 0, singleBit.valueBits != 0 ? all : 0);
    }

    public static LogicValue fromBits(LogicValue[] bitsLeastSignificantFirst) {
        int error = 0;
        int unknown = 0;
        int value = 0;
        for (int bitIndex = 0; bitIndex < bitsLeastSignificantFirst.length; bitIndex++) {
            LogicValue bit = bitsLeastSignificantFirst[bitIndex];
            int mask = 1 << bitIndex;
            if (bit == TRUE) value |= mask;
            else if (bit == UNKNOWN) unknown |= mask;
            else if (bit == ERROR) error |= mask;
        }
        return of(bitsLeastSignificantFirst.length, error, unknown, value);
    }

    public int width() {
        return width;
    }

    public int errorBits() {
        return errorBits;
    }

    public int unknownBits() {
        return unknownBits;
    }

    public int valueBits() {
        return valueBits;
    }

    public boolean isNothing() {
        return width == 0;
    }

    public boolean isFullyDefined() {
        return width > 0 && errorBits == 0 && unknownBits == 0;
    }

    public boolean isErrorValue() {
        return errorBits != 0;
    }

    public boolean isUnknown() {
        return errorBits == 0 && unknownBits == maskForWidth(width);
    }

    public int toInt() {
        return (errorBits != 0 || unknownBits != 0) ? -1 : valueBits;
    }

    public LogicValue bit(int index) {
        if (index < 0 || index >= width) return ERROR;
        int mask = 1 << index;
        if ((errorBits & mask) != 0) return ERROR;
        if ((unknownBits & mask) != 0) return UNKNOWN;
        return (valueBits & mask) != 0 ? TRUE : FALSE;
    }

    public LogicValue[] bits() {
        LogicValue[] bits = new LogicValue[width];
        for (int bitIndex = 0; bitIndex < width; bitIndex++) bits[bitIndex] = bit(bitIndex);
        return bits;
    }

    public LogicValue withWidth(int newWidth, LogicValue fillBit) {
        if (newWidth == width) return this;
        if (newWidth < width) return of(newWidth, errorBits, unknownBits, valueBits);
        int extension = maskForWidth(newWidth) & ~maskForWidth(width);
        if (fillBit == ERROR) return of(newWidth, errorBits | extension, unknownBits, valueBits);
        if (fillBit == FALSE) return of(newWidth, errorBits, unknownBits, valueBits);
        if (fillBit == TRUE) return of(newWidth, errorBits, unknownBits, valueBits | extension);
        return of(newWidth, errorBits, unknownBits | extension, valueBits);
    }

    public LogicValue combine(LogicValue other) {
        if (other == null || other.width == 0) return this;
        if (width == 0) return other;
        if (width == 1 && other.width == 1) {
            if (this == other) return this;
            if (this == UNKNOWN) return other;
            if (other == UNKNOWN) return this;
            return ERROR;
        }
        int disagreement = (valueBits ^ other.valueBits) & ~(unknownBits | other.unknownBits);
        return of(Math.max(width, other.width),
                errorBits | other.errorBits | disagreement,
                unknownBits & other.unknownBits,
                (valueBits & ~unknownBits) | (other.valueBits & ~other.unknownBits));
    }

    public LogicValue and(LogicValue other) {
        if (other == null) return this;
        if (width == 1 && other.width == 1) {
            if (this == FALSE || other == FALSE) return FALSE;
            if (this == TRUE && other == TRUE) return TRUE;
            return ERROR;
        }
        int falseHere = ~valueBits & ~errorBits & ~unknownBits;
        int falseThere = ~other.valueBits & ~other.errorBits & ~other.unknownBits;
        int falses = falseHere | falseThere;
        return of(Math.max(width, other.width),
                (errorBits | other.errorBits | unknownBits | other.unknownBits) & ~falses,
                0,
                valueBits & other.valueBits);
    }

    public LogicValue or(LogicValue other) {
        if (other == null) return this;
        if (width == 1 && other.width == 1) {
            if (this == TRUE || other == TRUE) return TRUE;
            if (this == FALSE && other == FALSE) return FALSE;
            return ERROR;
        }
        int trueHere = valueBits & ~errorBits & ~unknownBits;
        int trueThere = other.valueBits & ~other.errorBits & ~other.unknownBits;
        int trues = trueHere | trueThere;
        return of(Math.max(width, other.width),
                (errorBits | other.errorBits | unknownBits | other.unknownBits) & ~trues,
                0,
                valueBits | other.valueBits);
    }

    public LogicValue xor(LogicValue other) {
        if (other == null) return this;
        if (width <= 1 && other.width <= 1) {
            if (this == ERROR || other == ERROR) return ERROR;
            if (this == UNKNOWN || other == UNKNOWN) return ERROR;
            if (width == 0 || other.width == 0) return ERROR;
            return (this == TRUE) == (other == TRUE) ? FALSE : TRUE;
        }
        return of(Math.max(width, other.width),
                errorBits | other.errorBits | unknownBits | other.unknownBits,
                0,
                valueBits ^ other.valueBits);
    }

    public LogicValue not() {
        if (width <= 1) {
            if (this == TRUE) return FALSE;
            if (this == FALSE) return TRUE;
            return ERROR;
        }
        return of(width, errorBits | unknownBits, 0, ~valueBits);
    }

    public String toBitString() {
        if (width == 0) return "-";
        StringBuilder text = new StringBuilder(width);
        for (int bitIndex = width - 1; bitIndex >= 0; bitIndex--) {
            LogicValue bit = bit(bitIndex);
            text.append(bit == TRUE ? '1' : bit == FALSE ? '0' : bit == UNKNOWN ? 'x' : 'E');
        }
        return text.toString();
    }

    public static LogicValue parseBitString(String text) {
        String bits = text.trim();
        if (bits.equals("-")) return NOTHING;
        LogicValue[] parsed = new LogicValue[bits.length()];
        for (int characterIndex = 0; characterIndex < bits.length(); characterIndex++) {
            char symbol = bits.charAt(bits.length() - 1 - characterIndex);
            parsed[characterIndex] = switch (symbol) {
                case '0' -> FALSE;
                case '1' -> TRUE;
                case 'x', 'X', 'z', 'Z' -> UNKNOWN;
                case 'E', 'e' -> ERROR;
                default -> throw new IllegalArgumentException("Bad bit '" + symbol + "' in " + text);
            };
        }
        return fromBits(parsed);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LogicValue that
                && width == that.width && errorBits == that.errorBits
                && unknownBits == that.unknownBits && valueBits == that.valueBits;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (31 * width + errorBits) + unknownBits) + valueBits;
    }

    @Override
    public String toString() {
        return toBitString();
    }
}
