package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.List;

public final class TimingModels {
    public static final int DELAY_LENGTH = 30;
    public static final int MAXIMUM_DELAY_TICKS = 24_000;
    public static final int DEFAULT_DELAY_TICKS = 20;

    private static final int OUTPUT = 0;
    private static final int INPUT = 1;

    private TimingModels() {
    }

    static ComponentModel delay(AttributeReader attributes) {
        Facing facing = attributes.facing("facing", Facing.EAST);
        int width = attributes.bitWidth("width", 1);
        int ticksBeforeOn = withinDelayRange(attributes.decimal("onDelay", DEFAULT_DELAY_TICKS));
        int ticksBeforeOff = withinDelayRange(attributes.decimal("offDelay", DEFAULT_DELAY_TICKS));
        GridPoint input = GridPoint.ORIGIN.translate(facing, -DELAY_LENGTH);
        return new ComponentModel.Active(List.of(PortSpec.at(0, 0, width), PortSpec.at(input, width)),
                () -> new DelayBehaviour(width, ticksBeforeOn, ticksBeforeOff));
    }

    private static int withinDelayRange(int ticks) {
        return Math.max(0, Math.min(MAXIMUM_DELAY_TICKS, ticks));
    }

    /**
     * The output takes the value of the input once the input has held it for a whole delay: the on delay when the
     * value is on (any bit at 1), the off delay otherwise. A value that does not last that long is never shown.
     * A bus is delayed as one value, the rule Verilog gives to the rise and fall delays of a vector net, so the
     * output never shows a number the input did not send.
     *
     * The input counts as it stands when a tick passes, once the circuit has settled: a glitch that comes and goes
     * between two ticks, as gates give while they settle, does not start the wait over. A delay of zero ticks is a
     * wire for the values it applies to: they pass at once, glitches included.
     */
    static final class DelayBehaviour implements ComponentBehaviour {
        private final int ticksBeforeOn;
        private final int ticksBeforeOff;
        private LogicValue shown;
        private LogicValue asked;
        private long askedSinceTick;
        private LogicValue inputLastSeen;
        private long inputLastChangedAtTick;

        DelayBehaviour(int width, int ticksBeforeOn, int ticksBeforeOff) {
            this.ticksBeforeOn = ticksBeforeOn;
            this.ticksBeforeOff = ticksBeforeOff;
            this.shown = LogicValue.known(width, 0);
            this.asked = shown;
            this.inputLastSeen = shown;
        }

        @Override
        public void propagate(ElementContext context) {
            LogicValue input = context.port(INPUT);
            if (!input.equals(inputLastSeen)) {
                inputLastSeen = input;
                inputLastChangedAtTick = context.currentTick();
            }
            if (ticksBefore(input) == 0) {
                asked = input;
                shown = input;
            }
            context.drive(OUTPUT, shown, 1);
        }

        @Override
        public boolean advanceToTick(long tickCount) {
            if (!inputLastSeen.equals(asked)) {
                asked = inputLastSeen;
                askedSinceTick = inputLastChangedAtTick;
            }
            if (asked.equals(shown) || tickCount - askedSinceTick < ticksBefore(asked)) return false;
            shown = asked;
            return true;
        }

        @Override
        public boolean advancesWithTicks() {
            return true;
        }

        private int ticksBefore(LogicValue value) {
            return value.valueBits() != 0 ? ticksBeforeOn : ticksBeforeOff;
        }
    }
}
