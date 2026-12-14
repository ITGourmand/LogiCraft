package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.catalog.GateModels;
import io.github.itgourmand.logicraft.engine.catalog.MinimalVariant;
import io.github.itgourmand.logicraft.engine.catalog.TimingModels;
import io.github.itgourmand.logicraft.engine.simulation.SubcircuitPortLayout;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec.Choice;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec.HexValue;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec.Number;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec.Text;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec.Toggle;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind.Category;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind.Shape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ComponentPalette {
    public static final int DEFAULT_PORT_WIDTH = 4;

    static final AttributeSpec FACING = new Choice("facing", List.of("east", "south", "west", "north"));
    static final AttributeSpec WIDTH = new Number("width", 1, 32);
    static final AttributeSpec LABEL = new Text("label", 32);
    private static final AttributeSpec GATE_SIZE = new Choice("size", List.of(String.valueOf(GateModels.COMPACT_SIZE), "30", "50", "70"));
    private static final AttributeSpec INPUTS = new Number("inputs", 2, 32);
    private static final AttributeSpec SELECT = new Number("select", 1, 5);
    private static final AttributeSpec ENABLE = new Toggle("enable");
    private static final AttributeSpec SELECT_LOCATION = new Choice("selloc", List.of("bl", "tr"));
    private static final AttributeSpec TRIGGER = new Choice("trigger", List.of("rising", "falling", "high", "low"));
    private static final AttributeSpec EDGE_TRIGGER = new Choice("trigger", List.of("rising", "falling"));
    private static final AttributeSpec MINIMAL = new Toggle(MinimalVariant.ATTRIBUTE);

    public static final ComponentKind INPUT_PIN = kind("input_pin", Category.WIRING, "#Wiring", "Pin", Shape.PIN, "",
            attributes("facing", "east", "width", String.valueOf(DEFAULT_PORT_WIDTH), "tristate", "false", "output", "false", "labelloc", "west"),
            FACING, WIDTH, LABEL, new Choice("pull", List.of("none", "up", "down")));
    public static final ComponentKind OUTPUT_PIN = kind("output_pin", Category.WIRING, "#Wiring", "Pin", Shape.PIN, "",
            attributes("facing", "west", "width", String.valueOf(DEFAULT_PORT_WIDTH), "output", "true", "labelloc", "east"),
            FACING, WIDTH, LABEL);

    private static final List<ComponentKind> KINDS = List.of(
            INPUT_PIN,
            OUTPUT_PIN,
            kind("constant", Category.WIRING, "#Wiring", "Constant", Shape.CONSTANT, "",
                    attributes("facing", "east", "width", "1", "value", "0x1"), FACING, WIDTH, new HexValue("value", "width")),
            kind("clock", Category.WIRING, "#Wiring", "Clock", Shape.CLOCK, "",
                    attributes("facing", "east", "highDuration", "1", "lowDuration", "1"),
                    FACING, new Number("highDuration", 1, 500), new Number("lowDuration", 1, 500), LABEL),
            kind("delay", Category.WIRING, CircProject.LOGICRAFT_LIBRARY, "Delay", Shape.DELAY, "",
                    attributes("facing", "east", "width", "1",
                            "onDelay", String.valueOf(TimingModels.DEFAULT_DELAY_TICKS), "offDelay", String.valueOf(TimingModels.DEFAULT_DELAY_TICKS)),
                    FACING, WIDTH, new Number("onDelay", 0, TimingModels.MAXIMUM_DELAY_TICKS), new Number("offDelay", 0, TimingModels.MAXIMUM_DELAY_TICKS), LABEL),
            kind("probe", Category.WIRING, "#Wiring", "Probe", Shape.PROBE, "", attributes("facing", "east"), FACING, LABEL),
            kind("tunnel", Category.WIRING, "#Wiring", "Tunnel", Shape.TUNNEL, "",
                    attributes("facing", "west", "width", "1", "label", "T"), FACING, WIDTH, LABEL),
            kind("splitter", Category.WIRING, "#Wiring", "Splitter", Shape.SPLITTER, "",
                    attributes("facing", "east", "fanout", "2", "incoming", "2", "appear", "left", "bit0", "0", "bit1", "1"),
                    FACING, new Number("fanout", 1, 32), new Number("incoming", 1, 32), new Choice("appear", List.of("left", "right", "center"))),
            kind("pull_resistor", Category.WIRING, "#Wiring", "Pull Resistor", Shape.PULL_RESISTOR, "",
                    attributes("facing", "south", "pull", "0"), FACING, new Choice("pull", List.of("0", "1", "X"))),
            kind("power", Category.WIRING, "#Wiring", "Power", Shape.POWER, "", attributes("facing", "north", "width", "1"), FACING, WIDTH),
            kind("ground", Category.WIRING, "#Wiring", "Ground", Shape.GROUND, "", attributes("facing", "south", "width", "1"), FACING, WIDTH),
            kind("bit_extender", Category.WIRING, "#Wiring", "Bit Extender", Shape.BIT_EXTENDER, "ext",
                    attributes("in_width", "8", "out_width", "16", "type", "zero"),
                    new Number("in_width", 1, 32), new Number("out_width", 1, 32), new Choice("type", List.of("zero", "one", "sign", "input"))),

            kind("not_gate", Category.GATES, "#Gates", "NOT Gate", Shape.NOT_GATE, "1",
                    attributes("facing", "east", "width", "1", "size", "30"), FACING, WIDTH, new Choice("size", List.of("20", "30")), LABEL),
            kind("buffer", Category.GATES, "#Gates", "Buffer", Shape.BUFFER, "1", attributes("facing", "east", "width", "1"), FACING, WIDTH, LABEL),
            gate("and_gate", "AND Gate", "&"),
            gate("or_gate", "OR Gate", "≥1"),
            gate("nand_gate", "NAND Gate", "&"),
            gate("nor_gate", "NOR Gate", "≥1"),
            gate("xor_gate", "XOR Gate", "=1"),
            gate("xnor_gate", "XNOR Gate", "=1"),
            gate("odd_parity", "Odd Parity", "2k+1"),
            gate("even_parity", "Even Parity", "2k"),
            kind("controlled_buffer", Category.GATES, "#Gates", "Controlled Buffer", Shape.CONTROLLED_BUFFER, "",
                    attributes("facing", "east", "width", "1", "control", "right"), FACING, WIDTH, new Choice("control", List.of("right", "left"))),
            kind("controlled_inverter", Category.GATES, "#Gates", "Controlled Inverter", Shape.CONTROLLED_BUFFER, "",
                    attributes("facing", "east", "width", "1", "control", "right"), FACING, WIDTH, new Choice("control", List.of("right", "left"))),

            kind("multiplexer", Category.PLEXERS, "#Plexers", "Multiplexer", Shape.MULTIPLEXER, "MUX",
                    attributes("facing", "east", "select", "1", "width", "1", "enable", "false", "selloc", "bl"),
                    FACING, SELECT, WIDTH, ENABLE, SELECT_LOCATION),
            kind("demultiplexer", Category.PLEXERS, "#Plexers", "Demultiplexer", Shape.DEMULTIPLEXER, "DMX",
                    attributes("facing", "east", "select", "1", "width", "1", "enable", "false", "selloc", "bl"),
                    FACING, SELECT, WIDTH, ENABLE, SELECT_LOCATION),
            kind("decoder", Category.PLEXERS, "#Plexers", "Decoder", Shape.DECODER, "DEC",
                    attributes("facing", "east", "select", "1", "enable", "false", "selloc", "bl"), FACING, SELECT, ENABLE, SELECT_LOCATION),

            arithmetic("adder", "Adder", "+", WIDTH, MINIMAL),
            arithmetic("subtractor", "Subtractor", "-", WIDTH, MINIMAL),
            arithmetic("multiplier", "Multiplier", "×", WIDTH, MINIMAL),
            arithmetic("divider", "Divider", "÷", WIDTH, MINIMAL),
            arithmetic("negator", "Negator", "-x", WIDTH),
            kind("comparator", Category.ARITHMETIC, "#Arithmetic", "Comparator", Shape.BOX, "<=>",
                    attributes("width", "8", "mode", "twosComplement"), WIDTH, new Choice("mode", List.of("twosComplement", "unsigned"))),
            kind("shifter", Category.ARITHMETIC, "#Arithmetic", "Shifter", Shape.BOX, "<<",
                    attributes("width", "8", "shift", "ll"), WIDTH, new Choice("shift", List.of("ll", "lr", "ar", "rl", "rr"))),

            flipFlop("d_flip_flop", "D Flip-Flop", "D"),
            flipFlop("t_flip_flop", "T Flip-Flop", "T"),
            flipFlop("jk_flip_flop", "J-K Flip-Flop", "JK"),
            flipFlop("sr_flip_flop", "S-R Flip-Flop", "SR"),
            kind("register", Category.MEMORY, "#Memory", "Register", Shape.BOX, "reg",
                    attributes("width", "8", "trigger", "rising", "label", ""), WIDTH, TRIGGER, MINIMAL, LABEL),
            kind("counter", Category.MEMORY, "#Memory", "Counter", Shape.BOX, "ctr",
                    attributes("width", "8", "max", "0xff", "ongoal", "wrap", "trigger", "rising", "label", ""),
                    WIDTH, new HexValue("max", "width"), new Choice("ongoal", List.of("wrap", "stay", "continue", "load")), EDGE_TRIGGER, MINIMAL, LABEL),

            kind("led", Category.INPUT_OUTPUT, "#I/O", "LED", Shape.LED, "", attributes("facing", "west", "label", ""), FACING, LABEL),
            kind("hex_digit", Category.INPUT_OUTPUT, "#I/O", "Hex Digit Display", Shape.HEX_DIGIT, "", attributes()),
            kind("seven_segment", Category.INPUT_OUTPUT, "#I/O", "7-Segment Display", Shape.SEVEN_SEGMENT, "", attributes()));

    private static final ComponentKind TEXT = kind("text", Category.WIRING, "#Base", "Text", Shape.TEXT, "", attributes("text", ""),
            new Text("text", 64));
    private static final ComponentKind BUTTON = kind("button", Category.INPUT_OUTPUT, "#I/O", "Button", Shape.BUTTON, "",
            attributes("facing", "east"), FACING);

    /** The size of a module instance that keeps Logisim's layout; the attribute is then left out of the file. */
    public static final String LOGISIM_LAYOUT = "logisim";
    public static final ComponentKind MODULE = kind("module", Category.WIRING, null, "", Shape.SUBCIRCUIT, "",
            attributes("facing", "east", "size", LOGISIM_LAYOUT), FACING, moduleSize());

    private ComponentPalette() {
    }

    public static List<ComponentKind> placeableKinds() {
        return KINDS;
    }

    public static List<ComponentKind> kindsIn(Category category) {
        List<ComponentKind> inCategory = new ArrayList<>();
        for (ComponentKind kind : KINDS) if (kind.category() == category) inCategory.add(kind);
        return inCategory;
    }

    public static ComponentKind kindOf(CircComponent component) {
        if (component.isLocalSubcircuit()) return null;
        if ("#Wiring".equals(component.libraryDescriptor()) && component.name().equals("Pin")) {
            return Boolean.parseBoolean(component.attributes().getOrDefault("output", "false").trim()) ? OUTPUT_PIN : INPUT_PIN;
        }
        for (ComponentKind kind : KINDS) {
            if (kind.libraryDescriptor().equals(component.libraryDescriptor()) && kind.logisimName().equals(component.name())) return kind;
        }
        if (TEXT.libraryDescriptor().equals(component.libraryDescriptor()) && TEXT.logisimName().equals(component.name())) return TEXT;
        if (BUTTON.libraryDescriptor().equals(component.libraryDescriptor()) && BUTTON.logisimName().equals(component.name())) return BUTTON;
        return null;
    }

    public static ComponentKind byId(String id) {
        for (ComponentKind kind : KINDS) if (kind.id().equals(id)) return kind;
        return null;
    }

    private static ComponentKind gate(String id, String logisimName, String symbol) {
        List<AttributeSpec> specs = new ArrayList<>(List.of(FACING, WIDTH, GATE_SIZE, INPUTS));
        if (logisimName.startsWith("X")) specs.add(new Choice("xor", List.of("1", "odd")));
        specs.add(LABEL);
        return new ComponentKind(id, Category.GATES, "#Gates", logisimName, Shape.GATE, symbol,
                attributes("facing", "east", "width", "1", "size", "50", "inputs", "2"), List.copyOf(specs));
    }

    private static AttributeSpec moduleSize() {
        List<String> values = new ArrayList<>(List.of(LOGISIM_LAYOUT));
        for (int length : SubcircuitPortLayout.COMPACT_LENGTHS) values.add(String.valueOf(length));
        return new Choice("size", List.copyOf(values));
    }

    /** What the attribute panel edits on an instance of a module, which the list does not offer to place. */
    public static ComponentKind editedKindOf(CircComponent component) {
        return component.isLocalSubcircuit() ? MODULE : kindOf(component);
    }

    private static ComponentKind arithmetic(String id, String logisimName, String symbol, AttributeSpec... editable) {
        return kind(id, Category.ARITHMETIC, "#Arithmetic", logisimName, Shape.BOX, symbol, attributes("width", "8"), editable);
    }

    private static ComponentKind flipFlop(String id, String logisimName, String symbol) {
        return kind(id, Category.MEMORY, "#Memory", logisimName, Shape.FLIP_FLOP, symbol, attributes("trigger", "rising", "label", ""), TRIGGER, MINIMAL, LABEL);
    }

    private static ComponentKind kind(String id, Category category, String library, String logisimName, Shape shape, String symbol,
                                      Map<String, String> defaults, AttributeSpec... editable) {
        return new ComponentKind(id, category, library, logisimName, shape, symbol, defaults, List.of(editable));
    }

    private static Map<String, String> attributes(String... namesAndValues) {
        Map<String, String> attributes = new LinkedHashMap<>();
        for (int index = 0; index + 1 < namesAndValues.length; index += 2) attributes.put(namesAndValues[index], namesAndValues[index + 1]);
        return java.util.Collections.unmodifiableMap(attributes);
    }
}
