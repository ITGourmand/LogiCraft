package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.catalog.GateModels;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentGeometry;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
import io.github.itgourmand.logicraft.engine.editor.TwoPointOutput;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CircuitPainter {
    interface ValueSource {
        LocationReading at(GridPoint point);
    }

    private static final int OUTLINE = 2;
    private static final int WIRE = 3;
    /** Compact gates stack with no free row between them: each is drawn this much short of its bounds, above and below, so that two still show apart. */
    private static final int COMPACT_GATE_MARGIN = 2;
    private static final float BACK_CURVE_CONTROL = 0.73f;
    private static final float FRONT_CURVE_CONTROL = 0.38f;
    private static final int TEXT_MARGIN = 2;
    private static final float MINIMUM_TEXT_SCALE = 0.5f;
    private static final int[][] SEVEN_SEGMENTS = {
            {3, 8, 19, 4}, {23, 10, 4, 19}, {23, 30, 4, 19}, {3, 47, 19, 4}, {-2, 30, 4, 19}, {-2, 10, 4, 19}, {3, 28, 19, 4}};

    private final Painter painter;
    private final ValueSource values;
    private final float row;

    /** @param pixel how many grid units one pixel of the screen covers, so that curves are cut into rows that fine */
    CircuitPainter(Painter painter, ValueSource values, float pixel) {
        this.painter = painter;
        this.values = values;
        this.row = Math.max(0.25f, Math.min(4f, pixel));
    }

    void horizontal(int x0, int x1, int y, float thickness, int color) {
        float half = thickness / 2f;
        painter.fill(Math.min(x0, x1) - half, y - half, Math.max(x0, x1) + half, y + half, color);
    }

    void vertical(int x, int y0, int y1, float thickness, int color) {
        float half = thickness / 2f;
        painter.fill(x - half, Math.min(y0, y1) - half, x + half, Math.max(y0, y1) + half, color);
    }

    void outline(Box box, float thickness, int color) {
        outline(box, thickness, color, false);
    }

    void outline(Box box, float thickness, int color, boolean openCorners) {
        float half = thickness / 2f;
        float inset = openCorners ? half : -half;
        painter.fill(box.x() + inset, box.y() - half, box.right() - inset, box.y() + half, color);
        painter.fill(box.x() + inset, box.bottom() - half, box.right() - inset, box.bottom() + half, color);
        painter.fill(box.x() - half, box.y() + half, box.x() + half, box.bottom() - half, color);
        painter.fill(box.right() - half, box.y() + half, box.right() + half, box.bottom() - half, color);
    }

    void solid(Box box, int color) {
        painter.fill(box.x(), box.y(), box.right(), box.bottom(), color);
    }

    void dot(GridPoint point, int radius, int color) {
        painter.fill(point.x() - radius, point.y() - radius + 1, point.x() + radius, point.y() + radius - 1, color);
        painter.fill(point.x() - radius + 1, point.y() - radius, point.x() + radius - 1, point.y() + radius, color);
    }

    void fittedText(String text, Box box, int color) {
        float scale = fittingScale(painter, text, box);
        String shown = scale > MINIMUM_TEXT_SCALE ? text : TextFitting.shortened(painter, text, (int) (textRoom(box) / MINIMUM_TEXT_SCALE));
        if (scale == 1f) {
            centeredText(shown, box.centerX(), box.centerY(), color);
            return;
        }
        painter.pushTransform(box.centerX(), box.centerY(), scale);
        centeredText(shown, 0, 0, color);
        painter.popTransform();
    }

    static boolean shortensName(Painter painter, CircComponent component, Box box) {
        ComponentKind kind = ComponentPalette.kindOf(component);
        boolean showsName = kind == null || kind.shape() == ComponentKind.Shape.SUBCIRCUIT;
        return showsName && painter.textWidth(component.name()) * MINIMUM_TEXT_SCALE > textRoom(box);
    }

    private static float fittingScale(Painter painter, String text, Box box) {
        int textWidth = painter.textWidth(text);
        if (textWidth <= textRoom(box)) return 1f;
        return Math.max(MINIMUM_TEXT_SCALE, textRoom(box) / (float) textWidth);
    }

    private static int textRoom(Box box) {
        return box.width() - 2 * TEXT_MARGIN;
    }

    void centeredText(String text, int centerX, int centerY, int color) {
        painter.text(text, centerX - painter.textWidth(text) / 2, centerY - painter.lineHeight() / 2 + 1, color);
    }

    void wires(Collection<CircWire> wires, Map<GridPoint, Integer> endpointUse, Set<CircWire> selected) {
        for (CircWire wire : wires) {
            if (selected.contains(wire)) wireLine(wire, 7, EditorColors.SELECTION);
        }
        for (CircWire wire : wires) {
            LocationReading reading = values.at(wire.from());
            boolean bus = reading.kind() == LocationReading.Kind.VALUE && reading.value().width() > 1;
            wireLine(wire, bus ? 4 : 3, EditorColors.of(reading));
        }
        for (Map.Entry<GridPoint, Integer> use : endpointUse.entrySet()) {
            if (use.getValue() >= 3) dot(use.getKey(), 4, EditorColors.of(values.at(use.getKey())));
        }
    }

    private void wireLine(CircWire wire, int thickness, int color) {
        if (wire.from().y() == wire.to().y()) horizontal(wire.from().x(), wire.to().x(), wire.from().y(), thickness, color);
        else vertical(wire.from().x(), wire.from().y(), wire.to().y(), thickness, color);
    }

    void wirePreview(List<GridPoint> path, int color) {
        for (int index = 0; index + 1 < path.size(); index++) {
            GridPoint from = path.get(index);
            GridPoint to = path.get(index + 1);
            if (from.y() == to.y()) horizontal(from.x(), to.x(), from.y(), 3, color);
            else vertical(from.x(), from.y(), to.y(), 3, color);
        }
    }

    void component(CircuitDocument document, CircComponent component, boolean ghost, String fallbackName) {
        Box bounds = document.boundsOf(component);
        ComponentKind kind = ComponentPalette.kindOf(component);
        int ink = ghost ? EditorColors.GHOST : EditorColors.INK;
        int paper = ghost ? EditorColors.withAlpha(EditorColors.COMPONENT_FILL, 0x40) : EditorColors.COMPONENT_FILL;
        GridPoint origin = component.location();
        if (kind == null) {
            solid(bounds, paper);
            outline(bounds, OUTLINE, ink);
            fittedText(fallbackName, bounds, ink);
            ports(document, component, ghost);
            return;
        }
        Facing facing = ComponentGeometry.facing(component, ComponentGeometry.logisimDefaultFacing(kind));
        switch (kind.shape()) {
            case PIN -> pin(component, kind, bounds, facing, ink, paper, ghost);
            case CONSTANT -> {
                LogicValue value = LogicValue.known(clampWidth(ComponentGeometry.integer(component, "width", 1)), (int) parseHex(component.attributes().getOrDefault("value", "0x1")));
                solid(bounds, paper);
                outline(bounds, 1, ghost ? ink : 0xFFB0B0B0);
                centeredText(valueText(value, true), bounds.centerX(), bounds.centerY(), ghost ? ink : EditorColors.of(value));
            }
            case CLOCK -> {
                solid(bounds, paper);
                outline(bounds, OUTLINE, ink);
                int centerY = bounds.centerY();
                int left = bounds.x() + 4;
                painter.fill(left, centerY + 2, left + 4, centerY + 3, ink);
                painter.fill(left + 3, centerY - 3, left + 4, centerY + 3, ink);
                painter.fill(left + 3, centerY - 3, left + 8, centerY - 2, ink);
                painter.fill(left + 7, centerY - 3, left + 8, centerY + 3, ink);
                painter.fill(left + 7, centerY + 2, left + 11, centerY + 3, ink);
                labelBeside(component, bounds, facing, ink);
            }
            case DELAY -> {
                solid(bounds, paper);
                outline(bounds, OUTLINE, ink);
                delaySymbol(origin, facing, ink);
                labelBelow(component, bounds, ink);
            }
            case PROBE -> {
                solid(bounds, paper);
                outline(bounds, 1, ink);
                LocationReading reading = values.at(origin);
                centeredText(readingText(reading), bounds.centerX(), bounds.centerY(), ink);
                labelBeside(component, bounds, facing, ink);
            }
            case TUNNEL -> {
                solid(bounds, paper);
                outline(bounds, 1, ink);
                centeredText(component.attributes().getOrDefault("label", ""), bounds.centerX(), bounds.centerY(), ink);
            }
            case SPLITTER -> splitter(document, component, facing, ghost);
            case PULL_RESISTOR -> {
                Box body = new Box(-30, -4, 24, 8).rotate(Facing.EAST, facing).translate(origin);
                outline(body, 1, ink);
                GridPoint lead = new GridPoint(-6, 0).rotate(Facing.EAST, facing).plus(origin);
                if (lead.y() == origin.y()) horizontal(origin.x(), lead.x(), origin.y(), 2, ink);
                else vertical(origin.x(), origin.y(), lead.y(), 2, ink);
                centeredText(component.attributes().getOrDefault("pull", "0"), body.centerX(), body.centerY(), ink);
            }
            case POWER, GROUND -> supply(kind, origin, facing, ink);
            case GATE -> gate(document, component, kind, bounds, facing, ink, paper, ghost);
            case NOT_GATE -> {
                boolean narrow = ComponentGeometry.integer(component, "size", 30) == 20;
                triangle(component, facing, narrow ? -19 : -29, narrow ? -7 : -10, narrow ? 6 : 7, true, ink, paper);
                labelBelow(component, bounds, ink);
            }
            case BUFFER -> {
                triangle(component, facing, -19, 0, 7, false, ink, paper);
                labelBelow(component, bounds, ink);
            }
            case CONTROLLED_BUFFER -> controlledBuffer(document, component, facing, ink, paper, ghost);
            case MULTIPLEXER, DEMULTIPLEXER, DECODER, BOX, BIT_EXTENDER, SUBCIRCUIT, UNKNOWN -> {
                solid(bounds, paper);
                outline(bounds, OUTLINE, ink);
                String symbol = kind.shape() == ComponentKind.Shape.SUBCIRCUIT ? component.name() : kind.symbol();
                fittedText(symbol, bounds, ink);
            }
            case FLIP_FLOP -> {
                solid(bounds, paper);
                outline(bounds, OUTLINE, ink);
                centeredText(kind.symbol(), bounds.centerX(), bounds.y() + 10, ink);
                labelBelow(component, bounds, ink);
            }
            case LED -> {
                LogicValue value = values.at(origin).value();
                int fill = ghost ? paper : value == LogicValue.TRUE ? 0xFFF02020 : value == LogicValue.FALSE ? 0xFF404040 : 0xFF8080C0;
                Box disc = bounds.expand(-2);
                solid(disc.expand(-2), fill);
                outline(disc, OUTLINE, ink);
                labelBelow(component, bounds, ink);
            }
            case HEX_DIGIT -> {
                solid(bounds, ghost ? paper : 0xFF202020);
                outline(bounds, 1, ink);
                LocationReading reading = values.at(origin);
                String digit = reading.kind() == LocationReading.Kind.VALUE && reading.value().isFullyDefined()
                        ? Integer.toHexString(reading.value().toInt() & 0xF).toUpperCase() : "-";
                painter.pushTransform(bounds.centerX(), bounds.centerY(), 3);
                centeredText(digit, 0, 0, 0xFFFF3030);
                painter.popTransform();
            }
            case SEVEN_SEGMENT -> {
                solid(bounds, ghost ? paper : 0xFF202020);
                List<GridPoint> ports = document.portsOf(component);
                for (int segment = 0; segment < SEVEN_SEGMENTS.length && segment < ports.size(); segment++) {
                    int[] shape = SEVEN_SEGMENTS[segment];
                    boolean lit = values.at(ports.get(segment)).value() == LogicValue.TRUE;
                    solid(new Box(shape[0], shape[1], shape[2], shape[3]).translate(origin), lit ? 0xFFFF3030 : 0xFF3A2020);
                }
            }
            case BUTTON -> {
                solid(bounds, paper);
                outline(bounds, OUTLINE, ink);
            }
            case TEXT -> centeredText(component.attributes().getOrDefault("text", ""), origin.x(), origin.y() - 4, ink);
        }
        if (kind.shape() != ComponentKind.Shape.PIN) ports(document, component, ghost);
    }

    private void pin(CircComponent component, ComponentKind kind, Box bounds, Facing facing, int ink, int paper, boolean ghost) {
        boolean output = kind == ComponentPalette.OUTPUT_PIN;
        int width = clampWidth(ComponentGeometry.integer(component, "width", 1));
        solid(bounds, paper);
        outline(bounds, OUTLINE, ink, output);
        if (!ghost) {
            LocationReading reading = values.at(component.location());
            LogicValue value = reading.kind() == LocationReading.Kind.VALUE && reading.value().width() == width ? reading.value() : LogicValue.unknown(width);
            pinBits(value, bounds, ink);
        }
        String label = component.attributes().getOrDefault("label", "");
        if (!label.isEmpty()) {
            String side = component.attributes().getOrDefault("labelloc", output ? "east" : "west");
            textBeside(label, bounds, side, ink);
        }
        GridPoint connection = component.location();
        dot(connection, 2, ghost ? ink : EditorColors.of(values.at(connection)));
    }

    private void pinBits(LogicValue value, Box bounds, int ink) {
        int width = value.width();
        int rows = (width + 7) / 8;
        int columns = Math.min(width, 8);
        int cellWidth = Math.max(1, bounds.width() / Math.max(columns, 1));
        int rowHeight = bounds.height() / rows;
        for (int bit = 0; bit < width; bit++) {
            int fromMostSignificant = width - 1 - bit;
            int row = fromMostSignificant / 8;
            int column = fromMostSignificant % 8;
            if (rows > 1 && row == rows - 1) column += 8 - (width - (rows - 1) * 8);
            int centerX = bounds.x() + column * cellWidth + cellWidth / 2;
            int centerY = bounds.y() + row * rowHeight + rowHeight / 2;
            LogicValue bitValue = value.bit(bit);
            centeredText(bitValue == LogicValue.TRUE ? "1" : bitValue == LogicValue.FALSE ? "0" : bitValue == LogicValue.ERROR ? "E" : "x",
                    centerX, centerY, width == 1 ? EditorColors.of(bitValue) : ink);
        }
    }

    private void gate(CircuitDocument document, CircComponent component, ComponentKind kind, Box bounds, Facing facing, int ink, int paper, boolean ghost) {
        String name = kind.logisimName();
        int size = ComponentGeometry.gateSize(component);
        int margin = size == GateModels.COMPACT_SIZE ? COMPACT_GATE_MARGIN : 0;
        int height = ComponentGeometry.gateHeight(component) - 2 * margin;
        List<GridPoint> ports = document.portsOf(component);
        int inputs = Math.min(ComponentGeometry.gateInputCount(component), ports.size() - 1);
        GateShapes shapes = new GateShapes(painter, component.location(), facing, row, OUTLINE);
        float tip = rowOfTheTip(component, ports, inputs, shapes);
        if (name.endsWith("Parity")) {
            int length = ComponentGeometry.gateLength(component);
            Box body = new Box(-length, Math.round(tip) - height / 2, length, height).rotate(Facing.EAST, facing).translate(component.location());
            solid(body, paper);
            outline(body, OUTLINE, ink);
            fittedText(kind.symbol(), body.translate(0, body.height() > 30 ? -6 : 0), ink);
            gateInputs(component, ports, inputs, shapes, y -> -length, ink, paper, ghost);
            labelBelow(component, bounds, ink);
            return;
        }
        boolean negatedOutput = name.startsWith("NAND") || name.startsWith("NOR") || name.startsWith("XNOR");
        boolean exclusive = name.startsWith("X");
        boolean curvedBack = exclusive || name.startsWith("OR") || name.startsWith("NOR");
        int bodyHeight = size - 2 * margin;
        float half = bodyHeight / 2f;
        float front = negatedOutput ? -10 : 0;
        float bodyClip = negatedOutput ? front : Float.POSITIVE_INFINITY;
        if (!ghost) joinTheTipToTheOutputPointsInUse(document, component, ports, shapes, tip);
        if (curvedBack) {
            shapes.outlined(new GateShapes.Profile() {
                public float left(float y) {
                    return front + backCurve(y - tip, size, bodyHeight);
                }

                public float right(float y) {
                    return front + frontCurve(y - tip, size, bodyHeight);
                }
            }, tip - half, tip + half, bodyClip, ink, paper);
            float shield = exclusive ? front - 10 : front;
            if (exclusive) shapes.stroke(y -> shield + backCurve(y - tip, size, bodyHeight), tip - half, tip + half, ink);
            if (height > bodyHeight) {
                shapes.stroke(y -> shield + wing(y - tip, size, bodyHeight, height), tip - height / 2f, tip - half, ink);
                shapes.stroke(y -> shield + wing(y - tip, size, bodyHeight, height), tip + half, tip + height / 2f, ink);
            }
            gateInputs(component, ports, inputs, shapes, y -> shield + shieldCurve(y - tip, size, bodyHeight, height), ink, paper, ghost);
        } else {
            shapes.outlined(new GateShapes.Profile() {
                public float left(float y) {
                    return front - size + 1;
                }

                public float right(float y) {
                    float fromTip = y - tip;
                    return front - half + (float) Math.sqrt(Math.max(0f, half * half - fromTip * fromTip));
                }
            }, tip - half, tip + half, bodyClip, ink, paper);
            if (height > bodyHeight) {
                shapes.line(front - size + 1, tip - height / 2f, front - size + 1, tip - half - 1, OUTLINE, ink);
                shapes.line(front - size + 1, tip + half + 1, front - size + 1, tip + height / 2f, OUTLINE, ink);
            }
            gateInputs(component, ports, inputs, shapes, y -> front - size, ink, paper, ghost);
        }
        if (negatedOutput) shapes.ring(-5, tip, 4, ink, paper);
        labelBelow(component, bounds, ink);
    }

    /**
     * How far the tip of the gate lies from its location, across its facing. A gate of Logisim has its tip on its
     * location. A compact one has it in the middle of its inputs, which follow each other on the grid: with an even
     * number of them that is between two rows.
     */
    private static float rowOfTheTip(CircComponent component, List<GridPoint> ports, int inputs, GateShapes shapes) {
        if (ComponentGeometry.gateSize(component) != GateModels.COMPACT_SIZE || inputs < 1) return 0f;
        return (shapes.toLocal(ports.get(1)).y() + shapes.toLocal(ports.get(inputs)).y()) / 2f;
    }

    /**
     * A tip between two rows cannot be wired: the gate gives its output on the grid point of either side, and joins its
     * tip to the ones in use. A parity gate needs no such line, both points being on the edge of its box.
     */
    private void joinTheTipToTheOutputPointsInUse(CircuitDocument document, CircComponent component, List<GridPoint> ports, GateShapes shapes, float tip) {
        TwoPointOutput output = ComponentGeometry.twoPointOutput(component, ports).orElse(null);
        if (output == null) return;
        if (document.isPortConnected(output.first())) joinTheTipTo(output.first(), shapes, tip);
        if (document.isPortConnected(output.second())) joinTheTipTo(output.second(), shapes, tip);
    }

    /** Like a wire, the line goes half its thickness past the point, so that it meets the wire that leaves from there squarely. */
    private void joinTheTipTo(GridPoint outputPoint, GateShapes shapes, float tip) {
        float pointRow = shapes.toLocal(outputPoint).y();
        float pastThePoint = pointRow + Math.signum(pointRow - tip) * WIRE / 2f;
        shapes.line(0, tip, 0, pastThePoint, WIRE, EditorColors.of(values.at(outputPoint)));
    }

    /** Draws the line from each input to where it meets the gate, and the bubble of an input that is negated. */
    private void gateInputs(CircComponent component, List<GridPoint> ports, int inputs, GateShapes shapes, GateShapes.Curve meetsGate,
                            int ink, int paper, boolean ghost) {
        for (int port = 1; port <= inputs; port++) {
            GridPoint input = ports.get(port);
            GridPoint local = shapes.toLocal(input);
            float meeting = meetsGate.x(local.y());
            boolean negated = Boolean.parseBoolean(component.attributes().getOrDefault("negate" + (port - 1), "false"));
            float lineEnd = negated ? meeting - 10 : meeting;
            if (lineEnd > local.x() + 0.5f) {
                shapes.line(local.x(), local.y(), lineEnd, local.y(), WIRE, ghost ? ink : EditorColors.of(values.at(input)));
            }
            if (negated) shapes.ring(meeting - 5, local.y(), 4, ink, paper);
        }
    }

    private void triangle(CircComponent component, Facing facing, float back, float tip, float halfHeight, boolean negated, int ink, int paper) {
        GateShapes shapes = new GateShapes(painter, component.location(), facing, row, OUTLINE);
        shapes.outlined(GateShapes.triangle(back, tip, halfHeight), -halfHeight, halfHeight, negated ? tip : Float.POSITIVE_INFINITY, ink, paper);
        if (negated) shapes.ring(tip / 2f, 0, -tip / 2f - 1, ink, paper);
    }

    /** A dial, then the arrow of what comes out of it late. */
    private void delaySymbol(GridPoint origin, Facing facing, int ink) {
        GateShapes thin = new GateShapes(painter, origin, facing, row, 1);
        thin.ring(-20, 0, 5.5f, ink, 0);
        thin.line(-20, -3.5f, -20, 0.5f, 1, ink);
        thin.line(-20.5f, 0, -17, 0, 1, ink);
        thin.outlined(GateShapes.triangle(-10, -4, 4), -4, 4, Float.POSITIVE_INFINITY, ink, ink);
    }

    private void controlledBuffer(CircuitDocument document, CircComponent component, Facing facing, int ink, int paper, boolean ghost) {
        boolean inverter = component.name().contains("Inverter");
        boolean narrow = inverter && ComponentGeometry.integer(component, "size", 30) == 20;
        float back = inverter && !narrow ? -29 : -19;
        float tip = inverter ? (narrow ? -7 : -10) : 0;
        float halfHeight = 7;
        triangle(component, facing, back, tip, halfHeight, inverter, ink, paper);
        List<GridPoint> ports = document.portsOf(component);
        if (ports.size() < 3) return;
        GateShapes shapes = new GateShapes(painter, component.location(), facing, row, OUTLINE);
        GridPoint control = ports.get(2);
        GridPoint local = shapes.toLocal(control);
        float edge = halfHeight * (1 - Math.max(0f, Math.min(1f, (local.x() - back) / (tip - back)))) + OUTLINE / 2f;
        shapes.line(local.x(), local.y(), local.x(), Math.signum(local.y()) * edge, WIRE, ghost ? ink : EditorColors.of(values.at(control)));
    }

    /** The concave back of an OR gate, from its top corner to its bottom one. */
    private static float backCurve(float y, int length, int bodyHeight) {
        float t = Math.max(0f, Math.min(1f, y / bodyHeight + 0.5f));
        return -length + 2 * t * (1 - t) * length * (1 - BACK_CURVE_CONTROL);
    }

    /** The two curves of an OR gate that meet at its output. */
    private static float frontCurve(float y, int length, int bodyHeight) {
        float share = Math.min(1f, 2 * Math.abs(y) / bodyHeight);
        float t = 1 - (float) Math.sqrt(1 - share);
        return -length * (2 * FRONT_CURVE_CONTROL * t * (1 - t) + t * t);
    }

    /** The back of an OR gate goes on past its body to reach inputs that lie beyond it. */
    private static float wing(float y, int length, int bodyHeight, int height) {
        float wingHeight = (height - bodyHeight) / 2f;
        float bulge = Math.min(20f, wingHeight / 4f);
        float t = Math.max(0f, Math.min(1f, (height / 2f - Math.abs(y)) / wingHeight));
        return -length + 2 * t * (1 - t) * bulge;
    }

    private static float shieldCurve(float y, int length, int bodyHeight, int height) {
        return Math.abs(y) <= bodyHeight / 2f || height <= bodyHeight ? backCurve(y, length, bodyHeight) : wing(y, length, bodyHeight, height);
    }

    private void splitter(CircuitDocument document, CircComponent component, Facing facing, boolean ghost) {
        List<GridPoint> ends = document.portsOf(component);
        if (ends.isEmpty()) return;
        GridPoint combined = ends.get(0);
        int color = ghost ? EditorColors.GHOST : EditorColors.INK;
        boolean horizontalSpine = facing == Facing.NORTH || facing == Facing.SOUTH;
        GridPoint spineOffset = new GridPoint(10, 0).rotate(Facing.EAST, facing);
        GridPoint spineAnchor = combined.plus(spineOffset);
        int spineMin = Integer.MAX_VALUE;
        int spineMax = Integer.MIN_VALUE;
        for (int index = 1; index < ends.size(); index++) {
            GridPoint end = ends.get(index);
            int along = horizontalSpine ? end.x() : end.y();
            spineMin = Math.min(spineMin, along);
            spineMax = Math.max(spineMax, along);
            if (horizontalSpine) vertical(end.x(), spineAnchor.y(), end.y(), 2, color);
            else horizontal(spineAnchor.x(), end.x(), end.y(), 2, color);
        }
        if (spineMin == Integer.MAX_VALUE) return;
        int combinedAlong = horizontalSpine ? combined.x() : combined.y();
        spineMin = Math.min(spineMin, combinedAlong);
        spineMax = Math.max(spineMax, combinedAlong);
        if (horizontalSpine) {
            horizontal(spineMin, spineMax, spineAnchor.y(), 3, color);
            vertical(combined.x(), combined.y(), spineAnchor.y(), 3, color);
        } else {
            vertical(spineAnchor.x(), spineMin, spineMax, 3, color);
            horizontal(combined.x(), spineAnchor.x(), combined.y(), 3, color);
        }
    }

    private void supply(ComponentKind kind, GridPoint origin, Facing facing, int ink) {
        GridPoint tip = new GridPoint(12, 0).rotate(Facing.EAST, facing).plus(origin);
        if (tip.y() == origin.y()) horizontal(origin.x(), tip.x(), origin.y(), 2, ink);
        else vertical(origin.x(), origin.y(), tip.y(), 2, ink);
        boolean barIsVertical = tip.y() == origin.y();
        int bars = kind.shape() == ComponentKind.Shape.GROUND ? 3 : 1;
        for (int bar = 0; bar < bars; bar++) {
            int halfLength = 8 - bar * 3;
            GridPoint barCenter = new GridPoint(12 + bar * 3, 0).rotate(Facing.EAST, facing).plus(origin);
            if (barIsVertical) vertical(barCenter.x(), barCenter.y() - halfLength, barCenter.y() + halfLength, 2, ink);
            else horizontal(barCenter.x() - halfLength, barCenter.x() + halfLength, barCenter.y(), 2, ink);
        }
    }

    private void ports(CircuitDocument document, CircComponent component, boolean ghost) {
        List<GridPoint> ports = document.portsOf(component);
        GridPoint unusedOutputPoint = ghost ? null : unusedOutputPoint(document, component, ports);
        for (GridPoint port : ports) {
            if (!port.equals(unusedOutputPoint)) dot(port, 2, ghost ? EditorColors.GHOST : EditorColors.of(values.at(port)));
        }
    }

    /** Once the output of a compact gate is taken from one of its two points, the other one is left out of the picture. */
    private static GridPoint unusedOutputPoint(CircuitDocument document, CircComponent component, List<GridPoint> ports) {
        TwoPointOutput output = ComponentGeometry.twoPointOutput(component, ports).orElse(null);
        if (output == null) return null;
        boolean firstInUse = document.isPortConnected(output.first());
        boolean secondInUse = document.isPortConnected(output.second());
        return firstInUse == secondInUse ? null : firstInUse ? output.second() : output.first();
    }

    private void labelBeside(CircComponent component, Box bounds, Facing facing, int ink) {
        String label = component.attributes().getOrDefault("label", "");
        if (label.isEmpty()) return;
        textBeside(label, bounds, switch (facing) {
            case EAST -> "west";
            case WEST -> "east";
            case NORTH -> "south";
            case SOUTH -> "north";
        }, ink);
    }

    private void labelBelow(CircComponent component, Box bounds, int ink) {
        String label = component.attributes().getOrDefault("label", "");
        if (!label.isEmpty()) centeredText(label, bounds.centerX(), bounds.bottom() + 7, ink);
    }

    private void textBeside(String text, Box bounds, String side, int ink) {
        int textWidth = painter.textWidth(text);
        int lineHeight = painter.lineHeight();
        switch (side) {
            case "east" -> painter.text(text, bounds.right() + 4, bounds.centerY() - lineHeight / 2 + 1, ink);
            case "north" -> painter.text(text, bounds.centerX() - textWidth / 2, bounds.y() - lineHeight - 1, ink);
            case "south" -> painter.text(text, bounds.centerX() - textWidth / 2, bounds.bottom() + 3, ink);
            default -> painter.text(text, bounds.x() - textWidth - 4, bounds.centerY() - lineHeight / 2 + 1, ink);
        }
    }

    static String readingText(LocationReading reading) {
        return switch (reading.kind()) {
            case ABSENT, UNDETERMINED_WIDTH -> "-";
            case WIDTH_CONFLICT -> "≠";
            case VALUE -> valueText(reading.value(), true);
        };
    }

    static String valueText(LogicValue value, boolean hexadecimalForBuses) {
        if (value.isNothing()) return "-";
        if (value.width() == 1 || !hexadecimalForBuses || !value.isFullyDefined()) return value.toBitString();
        return "0x" + Integer.toHexString(value.toInt() & LogicValue.maskForWidth(value.width()));
    }

    private static long parseHex(String text) {
        String trimmed = text.trim().toLowerCase();
        try {
            return trimmed.startsWith("0x") ? Long.parseLong(trimmed.substring(2), 16) : Long.parseLong(trimmed);
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    private static int clampWidth(int width) {
        return Math.max(1, Math.min(32, width));
    }
}
