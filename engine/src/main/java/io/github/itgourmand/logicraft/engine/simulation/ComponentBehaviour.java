package io.github.itgourmand.logicraft.engine.simulation;

public interface ComponentBehaviour {
    void propagate(ElementContext context);

    /** Called at every tick of an element that advances with ticks; true when what it sends changed. */
    default boolean advanceToTick(long tickCount) {
        return false;
    }

    default boolean advancesWithTicks() {
        return false;
    }
}
