package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.value.LogicValue;

public record LocationReading(Kind kind, LogicValue value) {
    public enum Kind {ABSENT, WIDTH_CONFLICT, UNDETERMINED_WIDTH, VALUE}

    public static final LocationReading ABSENT = new LocationReading(Kind.ABSENT, LogicValue.NOTHING);
    public static final LocationReading WIDTH_CONFLICT = new LocationReading(Kind.WIDTH_CONFLICT, LogicValue.NOTHING);
    public static final LocationReading UNDETERMINED_WIDTH = new LocationReading(Kind.UNDETERMINED_WIDTH, LogicValue.NOTHING);

    public static LocationReading of(LogicValue value) {
        return new LocationReading(Kind.VALUE, value);
    }
}
