package io.github.itgourmand.logicraft.engine.simulation;

public interface ComponentBehaviour {
    void propagate(ElementContext context);

    default boolean tickClock(long tickCount) {
        return false;
    }

    default boolean isClockSource() {
        return false;
    }
}
