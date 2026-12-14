package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.simulation.ComponentBehaviour;
import io.github.itgourmand.logicraft.engine.simulation.ElementContext;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.ArrayList;
import java.util.List;

final class MemoryModels {
    static final int FLIP_FLOP_DELAY = 5;
    static final int REGISTER_DELAY = 8;

    private MemoryModels() {
    }

    enum FlipFlopKind {D, T, JK, SR}

    enum Trigger {RISING, FALLING, HIGH, LOW}

    static Trigger trigger(AttributeReader attributes) {
        return switch (attributes.option("trigger", "rising", "rising", "falling", "high", "low")) {
            case "falling" -> Trigger.FALLING;
            case "high" -> Trigger.HIGH;
            case "low" -> Trigger.LOW;
            default -> Trigger.RISING;
        };
    }

    static final class ClockEdgeDetector {
        private LogicValue lastClock = LogicValue.FALSE;

        boolean update(LogicValue newClock, Trigger trigger) {
            LogicValue oldClock = lastClock;
            lastClock = newClock;
            return switch (trigger) {
                case FALLING -> oldClock == LogicValue.TRUE && newClock == LogicValue.FALSE;
                case HIGH -> newClock == LogicValue.TRUE;
                case LOW -> newClock == LogicValue.FALSE;
                case RISING -> oldClock == LogicValue.FALSE && newClock == LogicValue.TRUE;
            };
        }
    }

    static ComponentModel flipFlop(FlipFlopKind kind, AttributeReader attributes) {
        Trigger trigger = trigger(attributes);
        int dataInputs = (kind == FlipFlopKind.JK || kind == FlipFlopKind.SR) ? 2 : 1;
        List<PortSpec> ports = new ArrayList<>();
        if (dataInputs == 1) {
            ports.add(PortSpec.at(-40, 20, 1));
            ports.add(PortSpec.at(-40, 0, 1));
        } else {
            ports.add(PortSpec.at(-40, 0, 1));
            ports.add(PortSpec.at(-40, 20, 1));
            ports.add(PortSpec.at(-40, 10, 1));
        }
        ports.add(PortSpec.at(0, 0, 1));
        ports.add(PortSpec.at(0, 20, 1));
        ports.add(PortSpec.at(-10, 30, 1));
        ports.add(PortSpec.at(-30, 30, 1));
        ports.add(PortSpec.at(-20, 30, 1));
        ComponentModel.Active full = new ComponentModel.Active(List.copyOf(ports), () -> new FlipFlopBehaviour(kind, dataInputs, trigger));
        if (!MinimalVariant.isChosen(attributes)) return full;
        // Q̄ is a NOT away, the clock of a T flip-flop is its only input: toggling on each edge.
        return switch (kind) {
            case T -> MinimalVariant.keeping(full, 0, LogicValue.TRUE, 1, 2);
            case D -> MinimalVariant.keeping(full, 0, 1, 2);
            case JK, SR -> MinimalVariant.keeping(full, 0, 1, 2, 3);
        };
    }

    private static final class FlipFlopBehaviour implements ComponentBehaviour {
        private final FlipFlopKind kind;
        private final int dataInputs;
        private final Trigger trigger;
        private final ClockEdgeDetector clock = new ClockEdgeDetector();
        private LogicValue currentValue = LogicValue.FALSE;

        FlipFlopBehaviour(FlipFlopKind kind, int dataInputs, Trigger trigger) {
            this.kind = kind;
            this.dataInputs = dataInputs;
            this.trigger = trigger;
        }

        @Override
        public void propagate(ElementContext context) {
            int clockPort = dataInputs;
            boolean triggered = clock.update(context.port(clockPort), trigger);
            if (context.port(clockPort + 3) == LogicValue.TRUE) {
                currentValue = LogicValue.FALSE;
            } else if (context.port(clockPort + 4) == LogicValue.TRUE) {
                currentValue = LogicValue.TRUE;
            } else if (triggered && context.port(clockPort + 5) != LogicValue.FALSE) {
                LogicValue next = nextValue(context.port(0), dataInputs == 2 ? context.port(1) : null);
                if (next == LogicValue.TRUE || next == LogicValue.FALSE) currentValue = next;
            }
            context.drive(clockPort + 1, currentValue, FLIP_FLOP_DELAY);
            context.drive(clockPort + 2, currentValue.not(), FLIP_FLOP_DELAY);
        }

        private LogicValue nextValue(LogicValue first, LogicValue second) {
            return switch (kind) {
                case D -> first;
                case T -> {
                    LogicValue current = currentValue == LogicValue.UNKNOWN ? LogicValue.FALSE : currentValue;
                    yield first == LogicValue.TRUE ? current.not() : current;
                }
                case JK -> {
                    if (first == LogicValue.FALSE) {
                        if (second == LogicValue.FALSE) yield currentValue;
                        if (second == LogicValue.TRUE) yield LogicValue.FALSE;
                    } else if (first == LogicValue.TRUE) {
                        if (second == LogicValue.FALSE) yield LogicValue.TRUE;
                        if (second == LogicValue.TRUE) yield currentValue.not();
                    }
                    yield LogicValue.UNKNOWN;
                }
                case SR -> {
                    if (first == LogicValue.FALSE) {
                        if (second == LogicValue.FALSE) yield currentValue;
                        if (second == LogicValue.TRUE) yield LogicValue.FALSE;
                    } else if (first == LogicValue.TRUE) {
                        if (second == LogicValue.FALSE) yield LogicValue.TRUE;
                        if (second == LogicValue.TRUE) yield LogicValue.ERROR;
                    }
                    yield LogicValue.UNKNOWN;
                }
            };
        }
    }

    static ComponentModel register(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        Trigger trigger = trigger(attributes);
        List<PortSpec> ports = List.of(
                PortSpec.at(0, 0, width), PortSpec.at(-30, 0, width),
                PortSpec.at(-20, 20, 1), PortSpec.at(-10, 20, 1), PortSpec.at(-30, 10, 1));
        ComponentModel.Active full = new ComponentModel.Active(ports, () -> new RegisterBehaviour(width, trigger));
        return MinimalVariant.isChosen(attributes) ? MinimalVariant.keeping(full, 0, 1, 2) : full;
    }

    private static final class RegisterBehaviour implements ComponentBehaviour {
        private final int width;
        private final Trigger trigger;
        private final ClockEdgeDetector clock = new ClockEdgeDetector();
        private int storedValue;

        RegisterBehaviour(int width, Trigger trigger) {
            this.width = width;
            this.trigger = trigger;
        }

        @Override
        public void propagate(ElementContext context) {
            boolean triggered = clock.update(context.port(2), trigger);
            if (context.port(3) == LogicValue.TRUE) {
                storedValue = 0;
            } else if (triggered && context.port(4) != LogicValue.FALSE) {
                LogicValue input = context.port(1);
                if (input.isFullyDefined()) storedValue = input.toInt();
            }
            context.drive(0, LogicValue.known(width, storedValue), REGISTER_DELAY);
        }
    }

    static ComponentModel counter(AttributeReader attributes) {
        int width = attributes.bitWidth("width", 8);
        int maximum = attributes.hexadecimal("max", 0xFF) & LogicValue.maskForWidth(width);
        String onGoal = attributes.option("ongoal", "wrap", "wrap", "stay", "continue", "load");
        Trigger trigger = switch (attributes.option("trigger", "rising", "rising", "falling")) {
            case "falling" -> Trigger.FALLING;
            default -> Trigger.RISING;
        };
        List<PortSpec> ports = List.of(
                PortSpec.at(0, 0, width), PortSpec.at(-30, 0, width),
                PortSpec.at(-20, 20, 1), PortSpec.at(-10, 20, 1),
                PortSpec.at(-30, -10, 1), PortSpec.at(-30, 10, 1),
                PortSpec.at(0, 10, 1));
        ComponentModel.Active full = new ComponentModel.Active(ports, () -> new CounterBehaviour(width, maximum, onGoal, trigger));
        return MinimalVariant.isChosen(attributes) ? MinimalVariant.keeping(full, 0, 2) : full;
    }

    private static final class CounterBehaviour implements ComponentBehaviour {
        private final int width;
        private final int maximum;
        private final String onGoal;
        private final Trigger trigger;
        private final ClockEdgeDetector clock = new ClockEdgeDetector();
        private int storedValue;

        CounterBehaviour(int width, int maximum, String onGoal, Trigger trigger) {
            this.width = width;
            this.maximum = maximum;
            this.onGoal = onGoal;
            this.trigger = trigger;
        }

        @Override
        public void propagate(ElementContext context) {
            boolean triggered = clock.update(context.port(2), trigger);
            LogicValue newValue;
            boolean carry;
            if (context.port(3) == LogicValue.TRUE) {
                newValue = LogicValue.known(width, 0);
                carry = false;
            } else {
                boolean load = context.port(4) == LogicValue.TRUE;
                boolean count = context.port(5) != LogicValue.FALSE;
                int oldValue = storedValue;
                int next;
                if (!triggered) {
                    next = oldValue;
                } else if (count) {
                    int goal = load ? 0 : maximum;
                    if (oldValue == goal) {
                        next = switch (onGoal) {
                            case "stay" -> oldValue;
                            case "load" -> loadValue(context);
                            case "continue" -> load ? oldValue - 1 : oldValue + 1;
                            default -> load ? maximum : 0;
                        };
                    } else {
                        next = load ? oldValue - 1 : oldValue + 1;
                    }
                } else if (load) {
                    next = loadValue(context);
                } else {
                    next = oldValue;
                }
                newValue = LogicValue.known(width, next);
                carry = newValue.toInt() == (load && count ? 0 : maximum);
            }
            storedValue = newValue.toInt();
            context.drive(0, newValue, REGISTER_DELAY);
            context.drive(6, carry ? LogicValue.TRUE : LogicValue.FALSE, REGISTER_DELAY);
        }

        private int loadValue(ElementContext context) {
            LogicValue input = context.port(1);
            int loaded = input.isFullyDefined() ? input.toInt() : 0;
            if (loaded > maximum) loaded &= maximum;
            return loaded;
        }
    }
}
