import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.Propagator;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.comp.ComponentFactory;
import com.cburch.logisim.comp.EndData;
import com.cburch.logisim.data.Attribute;
import com.cburch.logisim.data.AttributeOption;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Direction;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.Instance;
import com.cburch.logisim.instance.InstanceState;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.wiring.Pin;
import com.cburch.logisim.tools.AddTool;
import com.cburch.logisim.tools.Library;
import com.cburch.logisim.tools.Tool;

import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

public final class LogisimOracle {
    public static void main(String[] arguments) {
        try {
            dispatch(arguments);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }

    static void dispatch(String[] arguments) throws Exception {
        System.setProperty("java.awt.headless", "true");
        if (arguments.length >= 3 && arguments[0].equals("run")) {
            System.out.print(run(new File(arguments[1]), Files.readAllLines(new File(arguments[2]).toPath(), StandardCharsets.UTF_8)));
        } else if (arguments.length >= 4 && arguments[0].equals("fuzz")) {
            fuzz(new File(arguments[1]), Long.parseLong(arguments[2]), Integer.parseInt(arguments[3]));
        } else if (arguments.length >= 4 && arguments[0].equals("fuzzmulti")) {
            fuzzMulti(new File(arguments[1]), Long.parseLong(arguments[2]), Integer.parseInt(arguments[3]));
        } else if (arguments.length >= 2 && arguments[0].equals("expect")) {
            File[] circuits = new File(arguments[1]).listFiles((directory, fileName) -> fileName.endsWith(".circ"));
            java.util.Arrays.sort(circuits);
            for (File circFile : circuits) {
                File scriptFile = new File(circFile.getPath().replaceAll("\\.circ$", ".script"));
                if (!scriptFile.exists()) continue;
                File expectedFile = new File(circFile.getPath().replaceAll("\\.circ$", ".expected"));
                try {
                    String transcript = run(circFile, Files.readAllLines(scriptFile.toPath(), StandardCharsets.UTF_8));
                    Files.writeString(expectedFile.toPath(), transcript, StandardCharsets.UTF_8);
                } catch (Exception failure) {
                    System.err.println("FAILED " + circFile.getName() + ": " + failure);
                }
            }
        } else if (arguments.length >= 4 && arguments[0].equals("script")) {
            System.out.print(randomScript(new File(arguments[1]), Long.parseLong(arguments[2]), Integer.parseInt(arguments[3])));
        } else {
            System.err.println("usage: run <circ> <script> | fuzz <outDir> <seed> <count> | script <circ> <seed> <rounds>");
            System.exit(2);
        }
    }

    static String run(File circFile, List<String> script) throws Exception {
        Loader loader = new Loader(null);
        LogisimFile file = loader.openLogisimFile(circFile);
        Project project = new Project(file);
        Circuit circuit = file.getMainCircuit();
        Map<String, Instance> inputs = new TreeMap<>();
        Map<String, Instance> outputs = new TreeMap<>();
        namePins(circuit, inputs, outputs);
        CircuitState state = new CircuitState(project, circuit);
        Propagator propagator = state.getPropagator();
        StringBuilder transcript = new StringBuilder();
        for (String rawLine : script) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] words = line.split("\\s+");
            switch (words[0]) {
                case "set" -> {
                    String pinName = line.substring(line.indexOf(words[1], 3) + words[1].length()).trim();
                    Instance pin = inputs.get(pinName);
                    if (pin == null) throw new IllegalArgumentException("No input pin " + pinName);
                    InstanceState pinState = state.getInstanceState(pin);
                    Pin.FACTORY.setValue(pinState, parseBits(words[1]));
                    pinState.fireInvalidated();
                }
                case "propagate" -> {
                    propagator.propagate();
                    transcript.append("propagate ").append(propagator.isOscillating() ? "oscillating" : "stable").append('\n');
                }
                case "tick" -> propagator.tick();
                case "print" -> {
                    for (Map.Entry<String, Instance> output : outputs.entrySet()) {
                        Value value = state.getValue(output.getValue().getLocation());
                        transcript.append("out ").append(output.getKey()).append('=').append(formatBits(value)).append('\n');
                    }
                }
                default -> throw new IllegalArgumentException("Bad script line: " + line);
            }
        }
        return transcript.toString();
    }

    static void namePins(Circuit circuit, Map<String, Instance> inputs, Map<String, Instance> outputs) {
        List<Instance> pins = new ArrayList<>();
        Map<String, Integer> usage = new HashMap<>();
        for (Component component : circuit.getNonWires()) {
            if (component.getFactory() instanceof Pin) {
                Instance pin = Instance.getInstanceFor(component);
                pins.add(pin);
                usage.merge(pin.getAttributeValue(StdAttr.LABEL).trim(), 1, Integer::sum);
            }
        }
        for (Instance pin : pins) {
            String label = pin.getAttributeValue(StdAttr.LABEL).trim();
            Location location = pin.getLocation();
            String suffix = "@" + location.getX() + "," + location.getY();
            String name = label.isEmpty() ? "pin" + suffix : usage.get(label) > 1 ? label + suffix : label;
            (Pin.FACTORY.isInputPin(pin) ? inputs : outputs).put(name, pin);
        }
    }

    static Value parseBits(String text) {
        Value[] bits = new Value[text.length()];
        for (int index = 0; index < text.length(); index++) {
            char symbol = text.charAt(text.length() - 1 - index);
            bits[index] = symbol == '1' ? Value.TRUE : symbol == '0' ? Value.FALSE : symbol == 'E' ? Value.ERROR : Value.UNKNOWN;
        }
        return Value.create(bits);
    }

    static String formatBits(Value value) {
        if (value == null || value.getWidth() == 0) return "-";
        StringBuilder text = new StringBuilder();
        for (int index = value.getWidth() - 1; index >= 0; index--) {
            Value bit = value.get(index);
            text.append(bit == Value.TRUE ? '1' : bit == Value.FALSE ? '0' : bit == Value.UNKNOWN ? 'x' : 'E');
        }
        return text.toString();
    }

    static String randomScript(File circFile, long seed, int rounds) throws Exception {
        Loader loader = new Loader(null);
        LogisimFile file = loader.openLogisimFile(circFile);
        Map<String, Instance> inputs = new TreeMap<>();
        Map<String, Instance> outputs = new TreeMap<>();
        namePins(file.getMainCircuit(), inputs, outputs);
        Random random = new Random(seed);
        StringBuilder script = new StringBuilder("propagate\nprint\n");
        boolean hasClock = containsClock(file);
        for (int round = 0; round < rounds; round++) {
            for (Map.Entry<String, Instance> input : inputs.entrySet()) {
                if (random.nextInt(3) == 0) continue;
                int width = input.getValue().getAttributeValue(StdAttr.WIDTH).getWidth();
                script.append("set ").append(randomBits(random, width)).append(' ').append(input.getKey()).append('\n');
            }
            if (hasClock && random.nextBoolean()) script.append("tick\n");
            script.append("propagate\nprint\n");
        }
        return script.toString();
    }

    static boolean containsClock(LogisimFile file) {
        for (Circuit circuit : file.getCircuits()) {
            for (Component component : circuit.getNonWires()) {
                if (component.getFactory().getName().equals("Clock")) return true;
            }
        }
        return false;
    }

    static String randomBits(Random random, int width) {
        StringBuilder bits = new StringBuilder();
        for (int index = 0; index < width; index++) {
            int choice = random.nextInt(20);
            bits.append(choice == 0 ? 'x' : (choice % 2 == 0 ? '0' : '1'));
        }
        return bits.toString();
    }

    static final String[][] FUZZ_TARGETS = {
            {"Gates", "AND Gate"}, {"Gates", "OR Gate"}, {"Gates", "NAND Gate"}, {"Gates", "NOR Gate"},
            {"Gates", "XOR Gate"}, {"Gates", "XNOR Gate"}, {"Gates", "Odd Parity"}, {"Gates", "Even Parity"},
            {"Gates", "NOT Gate"}, {"Gates", "Buffer"}, {"Gates", "Controlled Buffer"}, {"Gates", "Controlled Inverter"},
            {"Wiring", "Constant"}, {"Wiring", "Power"}, {"Wiring", "Ground"}, {"Wiring", "Bit Extender"},
            {"Wiring", "Splitter"}, {"Wiring", "Clock"},
            {"Plexers", "Multiplexer"}, {"Plexers", "Demultiplexer"}, {"Plexers", "Decoder"},
            {"Arithmetic", "Adder"}, {"Arithmetic", "Subtractor"}, {"Arithmetic", "Multiplier"}, {"Arithmetic", "Divider"},
            {"Arithmetic", "Negator"}, {"Arithmetic", "Comparator"}, {"Arithmetic", "Shifter"},
            {"Memory", "D Flip-Flop"}, {"Memory", "T Flip-Flop"}, {"Memory", "J-K Flip-Flop"}, {"Memory", "S-R Flip-Flop"},
            {"Memory", "Register"}, {"Memory", "Counter"},
    };

    static void fuzz(File outputDirectory, long seed, int countPerTarget) throws Exception {
        outputDirectory.mkdirs();
        Loader loader = new Loader(null);
        Library builtin = loader.getBuiltin();
        Random random = new Random(seed);
        for (String[] target : FUZZ_TARGETS) {
            Library library = builtin.getLibrary(target[0]);
            Tool tool = library.getTool(target[1]);
            ComponentFactory factory = ((AddTool) tool).getFactory();
            for (int variant = 0; variant < countPerTarget; variant++) {
                String baseName = "fuzz-" + target[1].replaceAll("[^A-Za-z0-9]", "") + "-" + variant;
                String xml = fuzzCircuit(factory, target[0], target[1], random);
                File circFile = new File(outputDirectory, baseName + ".circ");
                try (PrintWriter writer = new PrintWriter(circFile, StandardCharsets.UTF_8)) {
                    writer.print(xml);
                }
                File scriptFile = new File(outputDirectory, baseName + ".script");
                String script = randomScript(circFile, random.nextLong(), 12);
                Files.writeString(scriptFile.toPath(), script, StandardCharsets.UTF_8);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static String fuzzCircuit(ComponentFactory factory, String libraryName, String componentName, Random random) {
        AttributeSet attributes = factory.createAttributeSet();
        Map<String, String> written = new LinkedHashMap<>();
        for (int index = 0; true; index++) {
            List<Attribute<?>> list = attributes.getAttributes();
            if (index >= list.size()) break;
            Attribute attribute = list.get(index);
            Object current = attributes.getValue(attribute);
            Object chosen = randomValueFor(attribute, current, random);
            if (chosen == null) continue;
            try {
                attributes.setValue(attribute, chosen);
            } catch (RuntimeException rejected) {
                continue;
            }
            Object stored = attributes.getValue(attribute);
            if (stored == null) continue;
            Object defaultValue = factory.getDefaultAttributeValue(attribute, com.cburch.logisim.Main.VERSION);
            boolean omit = stored.equals(defaultValue) && random.nextBoolean();
            if (!omit && !attribute.getName().equals("labelfont") && !attribute.getName().equals("label")) {
                written.put(attribute.getName(), attribute.toStandardString(stored));
            }
        }
        Location origin = Location.create(400, 400);
        Component component = factory.createComponent(origin, attributes);
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n");
        xml.append("<project source=\"2.7.2\" version=\"1.0\">\n");
        xml.append("  <lib desc=\"#Wiring\" name=\"0\"/>\n  <lib desc=\"#Gates\" name=\"1\"/>\n  <lib desc=\"#Plexers\" name=\"2\"/>\n");
        xml.append("  <lib desc=\"#Arithmetic\" name=\"3\"/>\n  <lib desc=\"#Memory\" name=\"4\"/>\n");
        xml.append("  <main name=\"main\"/>\n  <circuit name=\"main\">\n");
        String libraryNumber = switch (libraryName) {
            case "Wiring" -> "0";
            case "Gates" -> "1";
            case "Plexers" -> "2";
            case "Arithmetic" -> "3";
            default -> "4";
        };
        xml.append("    <comp lib=\"").append(libraryNumber).append("\" loc=\"(400,400)\" name=\"").append(componentName).append("\">\n");
        for (Map.Entry<String, String> attribute : written.entrySet()) {
            xml.append("      <a name=\"").append(attribute.getKey()).append("\" val=\"").append(escape(attribute.getValue())).append("\"/>\n");
        }
        xml.append("    </comp>\n");
        int pinIndex = 0;
        Map<Location, Boolean> used = new HashMap<>();
        for (EndData end : component.getEnds()) {
            Location port = end.getLocation();
            if (used.containsKey(port)) continue;
            used.put(port, true);
            int width = end.getWidth().getWidth();
            if (width <= 0) continue;
            int mode = random.nextInt(6);
            if (mode == 0) continue;
            boolean output = end.isOutput() && !end.isInput();
            if (end.isOutput() && end.isInput()) output = random.nextBoolean();
            Location pinLocation;
            if (mode == 1) {
                pinLocation = port;
            } else {
                int laneY = 1000 + 20 * pinIndex;
                int laneX = 1000 + 20 * pinIndex;
                Location corner = Location.create(port.getX(), laneY);
                pinLocation = Location.create(laneX, laneY);
                xml.append("    <wire from=\"").append(port).append("\" to=\"").append(corner).append("\"/>\n");
                xml.append("    <wire from=\"").append(corner).append("\" to=\"").append(pinLocation).append("\"/>\n");
            }
            xml.append("    <comp lib=\"0\" loc=\"").append(pinLocation).append("\" name=\"Pin\">\n");
            if (output) xml.append("      <a name=\"output\" val=\"true\"/>\n");
            xml.append("      <a name=\"width\" val=\"").append(width).append("\"/>\n");
            if (random.nextInt(4) == 0) xml.append("      <a name=\"tristate\" val=\"false\"/>\n");
            xml.append("      <a name=\"label\" val=\"p").append(pinIndex).append("\"/>\n");
            xml.append("    </comp>\n");
            pinIndex++;
        }
        xml.append("  </circuit>\n</project>\n");
        return xml.toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object randomValueFor(Attribute attribute, Object current, Random random) {
        String name = attribute.getName();
        if (current instanceof Direction) {
            Direction[] directions = {Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH};
            return directions[random.nextInt(4)];
        }
        if (current instanceof BitWidth) {
            int maximum = name.equals("select") ? 3 : 8;
            return BitWidth.create(1 + random.nextInt(maximum));
        }
        if (current instanceof Boolean) return random.nextBoolean();
        if (current instanceof AttributeOption) {
            try {
                java.lang.reflect.Field choices = attribute.getClass().getDeclaredField("vals");
                choices.setAccessible(true);
                Object[] array = (Object[]) choices.get(attribute);
                return array[random.nextInt(array.length)];
            } catch (ReflectiveOperationException noOptions) {
                return current;
            }
        }
        if (current instanceof Integer integer) {
            return switch (name) {
                case "inputs" -> 2 + random.nextInt(5);
                case "fanout" -> 1 + random.nextInt(4);
                case "value", "max" -> random.nextInt(256);
                case "highDuration", "lowDuration" -> 1 + random.nextInt(3);
                default -> name.startsWith("bit") ? random.nextInt(4) : integer;
            };
        }
        return current;
    }

    static void fuzzMulti(File outputDirectory, long seed, int count) throws Exception {
        outputDirectory.mkdirs();
        Loader loader = new Loader(null);
        Library builtin = loader.getBuiltin();
        Random random = new Random(seed);
        for (int circuitIndex = 0; circuitIndex < count; circuitIndex++) {
            StringBuilder body = new StringBuilder();
            Map<String, Integer> labelWidths = new TreeMap<>();
            int componentCount = 3 + random.nextInt(8);
            int extraIndex = 0;
            for (int componentIndex = 0; componentIndex < componentCount; componentIndex++) {
                String[] target = FUZZ_TARGETS[random.nextInt(FUZZ_TARGETS.length)];
                ComponentFactory factory = ((AddTool) builtin.getLibrary(target[0]).getTool(target[1])).getFactory();
                AttributeSet attributes = factory.createAttributeSet();
                Map<String, String> written = new LinkedHashMap<>();
                randomizeAttributes(factory, attributes, written, random);
                int cellX = 200 + 300 * (componentIndex % 4);
                int cellY = 200 + 300 * (componentIndex / 4);
                Location origin = Location.create(cellX, cellY);
                Component component = factory.createComponent(origin, attributes);
                String libraryNumber = switch (target[0]) {
                    case "Wiring" -> "0";
                    case "Gates" -> "1";
                    case "Plexers" -> "2";
                    case "Arithmetic" -> "3";
                    default -> "4";
                };
                body.append("    <comp lib=\"").append(libraryNumber).append("\" loc=\"").append(origin).append("\" name=\"").append(target[1]).append("\">\n");
                for (Map.Entry<String, String> attribute : written.entrySet()) {
                    body.append("      <a name=\"").append(attribute.getKey()).append("\" val=\"").append(escape(attribute.getValue())).append("\"/>\n");
                }
                body.append("    </comp>\n");
                Map<Location, Boolean> used = new HashMap<>();
                for (EndData end : component.getEnds()) {
                    Location port = end.getLocation();
                    int width = end.getWidth().getWidth();
                    if (width <= 0 || used.containsKey(port) || random.nextInt(6) == 0) continue;
                    used.put(port, true);
                    String label = "n" + width + "_" + random.nextInt(width == 1 ? 6 : 3);
                    labelWidths.put(label, width);
                    appendTunnel(body, port, label, width);
                }
            }
            int lane = 0;
            for (Map.Entry<String, Integer> net : labelWidths.entrySet()) {
                String label = net.getKey();
                int width = net.getValue();
                Location observer = Location.create(2000, 200 + 40 * lane++);
                appendTunnel(body, observer, label, width);
                body.append("    <comp lib=\"0\" loc=\"").append(observer).append("\" name=\"Pin\">\n");
                body.append("      <a name=\"output\" val=\"true\"/>\n      <a name=\"width\" val=\"").append(width).append("\"/>\n");
                body.append("      <a name=\"label\" val=\"o_").append(label).append("\"/>\n    </comp>\n");
                if (random.nextInt(3) == 0) {
                    Location driver = Location.create(2400, 200 + 40 * lane++);
                    appendTunnel(body, driver, label, width);
                    body.append("    <comp lib=\"0\" loc=\"").append(driver).append("\" name=\"Pin\">\n");
                    body.append("      <a name=\"width\" val=\"").append(width).append("\"/>\n");
                    body.append("      <a name=\"label\" val=\"i_").append(label).append("\"/>\n    </comp>\n");
                }
                if (random.nextInt(5) == 0) {
                    Location pull = Location.create(2800, 200 + 40 * lane++);
                    appendTunnel(body, pull, label, width);
                    String[] pulls = {"0", "1", "X"};
                    body.append("    <comp lib=\"0\" loc=\"").append(pull).append("\" name=\"Pull Resistor\">\n");
                    body.append("      <a name=\"pull\" val=\"").append(pulls[random.nextInt(3)]).append("\"/>\n    </comp>\n");
                }
                extraIndex++;
            }
            StringBuilder xml = new StringBuilder();
            xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n<project source=\"2.7.2\" version=\"1.0\">\n");
            xml.append("  <lib desc=\"#Wiring\" name=\"0\"/>\n  <lib desc=\"#Gates\" name=\"1\"/>\n  <lib desc=\"#Plexers\" name=\"2\"/>\n");
            xml.append("  <lib desc=\"#Arithmetic\" name=\"3\"/>\n  <lib desc=\"#Memory\" name=\"4\"/>\n");
            xml.append("  <main name=\"main\"/>\n  <circuit name=\"main\">\n").append(body).append("  </circuit>\n</project>\n");
            String baseName = "multi-" + circuitIndex;
            File circFile = new File(outputDirectory, baseName + ".circ");
            Files.writeString(circFile.toPath(), xml.toString(), StandardCharsets.UTF_8);
            Files.writeString(new File(outputDirectory, baseName + ".script").toPath(), randomScript(circFile, random.nextLong(), 15), StandardCharsets.UTF_8);
        }
    }

    static void appendTunnel(StringBuilder body, Location location, String label, int width) {
        body.append("    <comp lib=\"0\" loc=\"").append(location).append("\" name=\"Tunnel\">\n");
        body.append("      <a name=\"width\" val=\"").append(width).append("\"/>\n");
        body.append("      <a name=\"label\" val=\"").append(label).append("\"/>\n    </comp>\n");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void randomizeAttributes(ComponentFactory factory, AttributeSet attributes, Map<String, String> written, Random random) {
        for (int index = 0; true; index++) {
            List<Attribute<?>> list = attributes.getAttributes();
            if (index >= list.size()) break;
            Attribute attribute = list.get(index);
            Object chosen = randomValueFor(attribute, attributes.getValue(attribute), random);
            if (chosen == null) continue;
            try {
                attributes.setValue(attribute, chosen);
            } catch (RuntimeException rejected) {
                continue;
            }
            Object stored = attributes.getValue(attribute);
            if (stored == null || attribute.getName().equals("labelfont") || attribute.getName().equals("label")) continue;
            written.put(attribute.getName(), attribute.toStandardString(stored));
        }
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
    }
}
