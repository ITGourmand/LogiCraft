package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.catalog.GateModels;
import io.github.itgourmand.logicraft.engine.catalog.MinimalVariant;
import io.github.itgourmand.logicraft.engine.catalog.TimingModels;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ComponentPorts;
import io.github.itgourmand.logicraft.engine.simulation.SubcircuitPortLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ComponentGeometry {
    private static final int TEXT_CHARACTER_WIDTH = 7;

    private ComponentGeometry() {
    }

    public static List<GridPoint> ports(CircComponent component, CircProject project) {
        List<GridPoint> absolute = new ArrayList<>();
        for (GridPoint offset : ComponentPorts.offsetsOf(component, project)) absolute.add(component.location().plus(offset));
        return absolute;
    }

    public static Box bounds(CircComponent component, CircProject project) {
        return offsetBounds(component, project).translate(component.location());
    }

    public static Box offsetBounds(CircComponent component, CircProject project) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        if (kind == null || kind.shape() == ComponentKind.Shape.SUBCIRCUIT) {
            return ComponentPorts.subcircuitBody(component, project)
                    .map(body -> new Box(body.x(), body.y(), body.width(), body.height()))
                    .orElseGet(() -> fromPorts(component, project, 15));
        }
        Facing facing = facing(component, logisimDefaultFacing(kind));
        int width = integer(component, "width", 1);
        return switch (kind.shape()) {
            case PIN -> probeBounds(facing, width);
            case PROBE, CLOCK -> probeBounds(facing, 1);
            case DELAY -> new Box(-TimingModels.DELAY_LENGTH, -10, TimingModels.DELAY_LENGTH, 20).rotate(Facing.EAST, facing);
            case CONSTANT -> constantBounds(facing, width);
            case TUNNEL -> tunnelBounds(facing, component.attributes().getOrDefault("label", ""));
            case SPLITTER -> fromPorts(component, project, 3);
            case PULL_RESISTOR -> new Box(-42, -6, 42, 12).rotate(Facing.EAST, facing);
            case POWER -> new Box(0, -8, 15, 16).rotate(Facing.EAST, facing);
            case GROUND -> new Box(0, -8, 14, 16).rotate(Facing.EAST, facing);
            case BIT_EXTENDER -> new Box(-40, -20, 40, 40);
            case BOX -> boxBounds(component);
            case GATE -> gateBounds(component, facing);
            case NOT_GATE -> {
                int size = integer(component, "size", 30) == 20 ? 20 : 30;
                yield new Box(-size, -9, size, 18).rotate(Facing.EAST, facing);
            }
            case BUFFER -> new Box(-20, -9, 20, 18).rotate(Facing.EAST, facing);
            case CONTROLLED_BUFFER -> {
                int length = component.name().contains("Inverter") && integer(component, "size", 30) != 20 ? 30 : 20;
                yield new Box(-length, -10, length, 20).rotate(Facing.EAST, facing);
            }
            case MULTIPLEXER -> {
                int inputs = 1 << clamp(integer(component, "select", 1), 1, 5);
                Box east = inputs == 2 ? new Box(-30, -20, 30, 40) : new Box(-40, -(inputs / 2) * 10 - 10, 40, inputs * 10 + 20);
                yield east.rotate(Facing.EAST, facing);
            }
            case DEMULTIPLEXER -> {
                int outputs = 1 << clamp(integer(component, "select", 1), 1, 5);
                Box east = outputs == 2 ? new Box(0, -20, 30, 40) : new Box(0, -(outputs / 2) * 10 - 10, 40, outputs * 10 + 20);
                yield east.rotate(Facing.EAST, facing);
            }
            case DECODER -> decoderBounds(component, facing);
            case FLIP_FLOP -> !isMinimal(component) ? new Box(-40, -10, 40, 40)
                    : component.name().startsWith("T ") ? new Box(-40, -10, 40, 20) : new Box(-40, -5, 40, 30);
            case LED -> new Box(0, -10, 20, 20).rotate(Facing.WEST, facing);
            case BUTTON -> new Box(-20, -10, 20, 20).rotate(Facing.EAST, facing);
            case HEX_DIGIT -> new Box(-15, -60, 40, 60);
            case SEVEN_SEGMENT -> new Box(-5, 0, 40, 60);
            case TEXT -> {
                int textWidth = Math.max(10, component.attributes().getOrDefault("text", "").length() * TEXT_CHARACTER_WIDTH);
                yield new Box(-textWidth / 2, -12, textWidth, 16);
            }
            case SUBCIRCUIT, UNKNOWN -> fromPorts(component, project, 15);
        };
    }

    static Box probeBounds(Facing facing, int width) {
        int length;
        int height;
        if (width <= 8) {
            length = Math.max(20, 10 * width);
            height = 20;
        } else {
            length = 80;
            height = 20 * ((width + 7) / 8);
        }
        return switch (facing) {
            case EAST -> new Box(-length, -height / 2, length, height);
            case WEST -> new Box(0, -height / 2, length, height);
            case SOUTH -> new Box(-length / 2, -height, length, height);
            case NORTH -> new Box(-length / 2, 0, length, height);
        };
    }

    // Logisim's Decoder.getOffsetBounds.
    private static Box decoderBounds(CircComponent component, Facing facing) {
        int outputs = 1 << clamp(integer(component, "select", 1), 1, 5);
        boolean reversed = facing == Facing.WEST || facing == Facing.NORTH;
        if ("tr".equals(component.attributes().getOrDefault("selloc", "bl").trim())) reversed = !reversed;
        Box east = outputs == 2
                ? new Box(-20, reversed ? 0 : -40, 30, 40)
                : new Box(-20, reversed ? -10 : -(outputs * 10 + 10), 40, outputs * 10 + 20);
        return east.rotate(Facing.EAST, facing);
    }

    private static Box constantBounds(Facing facing, int width) {
        int length = Math.max(16, 10 * Math.min(width, 8) - 4);
        return switch (facing) {
            case EAST -> new Box(-length, -8, length, 16);
            case WEST -> new Box(0, -8, length, 16);
            case SOUTH -> new Box(-length / 2, -16, length, 16);
            case NORTH -> new Box(-length / 2, 0, length, 16);
        };
    }

    private static Box tunnelBounds(Facing facing, String label) {
        int length = Math.max(20, label.length() * TEXT_CHARACTER_WIDTH + 14);
        return switch (facing) {
            case WEST -> new Box(0, -9, length, 18);
            case EAST -> new Box(-length, -9, length, 18);
            case NORTH -> new Box(-Math.max(10, length / 2), 0, Math.max(20, length), 18);
            case SOUTH -> new Box(-Math.max(10, length / 2), -18, Math.max(20, length), 18);
        };
    }

    public static int gateSize(CircComponent component) {
        int size = integer(component, "size", 50);
        return size == GateModels.COMPACT_SIZE || size == 30 || size == 70 ? size : 50;
    }

    /** How far the gate reaches across its facing: its size, or more when its inputs need the room. */
    public static int gateHeight(CircComponent component) {
        int inputs = gateInputCount(component);
        int size = gateSize(component);
        if (size != GateModels.COMPACT_SIZE && inputs % 2 == 0) inputs++;
        return Math.max(10 * inputs, size);
    }

    /** Where the gate begins across its facing, from its location: half its height before its tip. */
    private static int gateTop(CircComponent component) {
        int tipRow = gateSize(component) == GateModels.COMPACT_SIZE ? GateModels.compactTipRow(gateInputCount(component)) : 0;
        return tipRow - gateHeight(component) / 2;
    }

    /** The length of the gate from its tip to its back, without the bubbles of negated inputs. */
    public static int gateLength(CircComponent component) {
        String name = gateName(component);
        int size = gateSize(component);
        if (size == GateModels.COMPACT_SIZE && name.endsWith("Parity")) return GateModels.COMPACT_PARITY_LENGTH;
        boolean negatedOutput = name.startsWith("NAND") || name.startsWith("NOR") || name.startsWith("XNOR");
        return size + (name.startsWith("X") ? 10 : 0) + (negatedOutput ? 10 : 0);
    }

    public static int gateInputCount(CircComponent component) {
        return clamp(integer(component, "inputs", 5), 2, 32);
    }

    /** Compact, a gate fills the half cells around its inputs: its bounds are kept as they are rather than widened to the grid. */
    public static boolean isCompactGate(CircComponent component) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        return kind != null && kind.shape() == ComponentKind.Shape.GATE && gateSize(component) == GateModels.COMPACT_SIZE;
    }

    // Minimal, a box keeps its pins where Logisim puts them and loses the edge that held the others.
    private static Box boxBounds(CircComponent component) {
        boolean memory = component.name().equals("Register") || component.name().equals("Counter");
        if (isMinimal(component)) return memory ? new Box(-30, -5, 30, 25) : new Box(-40, -15, 40, 30);
        return memory ? new Box(-30, -20, 30, 40) : new Box(-40, -20, 40, 40);
    }

    /** Without its extra pins: its bounds, like those of a compact gate, follow the half cells around its pins. */
    public static boolean isMinimal(CircComponent component) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        return kind != null && kind.attribute(MinimalVariant.ATTRIBUTE).isPresent() && MinimalVariant.isChosen(component.attributes());
    }

    /** A module given a compact length fills the half cells around its rows, like a compact gate. */
    public static boolean isCompactModule(CircComponent component) {
        return component.isLocalSubcircuit() && SubcircuitPortLayout.compactLength(component.attributes().get("size")) > 0;
    }

    /** The two grid points on which the component gives its output, when it is a compact gate with an even number of inputs. */
    public static Optional<TwoPointOutput> twoPointOutput(CircComponent component, List<GridPoint> ports) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        if (kind == null || kind.shape() != ComponentKind.Shape.GATE) return Optional.empty();
        int inputs = gateInputCount(component);
        if (!GateModels.givesOutputOnTwoPoints(gateSize(component), inputs) || ports.size() != inputs + 2) return Optional.empty();
        return Optional.of(new TwoPointOutput(ports.get(0), ports.get(inputs + 1)));
    }

    private static String gateName(CircComponent component) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        return kind == null ? component.name() : kind.logisimName();
    }

    private static Box gateBounds(CircComponent component, Facing facing) {
        boolean anyNegatedInput = false;
        for (String attribute : component.attributes().keySet()) {
            if (attribute.startsWith("negate") && Boolean.parseBoolean(component.attributes().get(attribute))) anyNegatedInput = true;
        }
        int length = gateLength(component) + (anyNegatedInput ? 10 : 0);
        int height = gateHeight(component);
        int top = gateTop(component);
        // Not a rotation: whatever the facing, Logisim keeps the first input on the upper or the left side.
        return switch (facing) {
            case SOUTH -> new Box(top, -length, height, length);
            case NORTH -> new Box(top, 0, height, length);
            case WEST -> new Box(0, top, length, height);
            case EAST -> new Box(-length, top, length, height);
        };
    }

    private static Box fromPorts(CircComponent component, CircProject project, int padding) {
        Box box = new Box(0, 0, 0, 0);
        for (GridPoint offset : ComponentPorts.offsetsOf(component, project)) box = box.include(offset);
        if (box.width() < 20) box = new Box(box.x() - (20 - box.width()) / 2, box.y(), 20, box.height());
        if (box.height() < 20) box = new Box(box.x(), box.y() - (20 - box.height()) / 2, box.width(), 20);
        return box.expand(padding / 2);
    }

    public static String logisimDefaultFacing(ComponentKind kind) {
        return kind.isPin() ? "east" : kind.defaultAttributes().getOrDefault("facing", "east");
    }

    public static Facing facing(CircComponent component, String fallback) {
        String value = component.attributes().getOrDefault("facing", fallback);
        try {
            return Facing.parse(value);
        } catch (IllegalArgumentException unknown) {
            return Facing.EAST;
        }
    }

    public static int integer(CircComponent component, String attribute, int fallback) {
        String value = component.attributes().get(attribute);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException unreadable) {
            return fallback;
        }
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
