package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class ScriptRunner {
    private ScriptRunner() {
    }

    public static String run(String circXml, List<String> scriptLines) throws CircuitLoadException {
        CircuitDefinition definition = CircuitDefinition.load(circXml);
        CircuitSimulation simulation = definition.newSimulation();
        Map<String, PinDescriptor> inputs = new TreeMap<>();
        Map<String, PinDescriptor> outputs = new TreeMap<>();
        for (PinDescriptor pin : definition.inputPins()) inputs.put(pin.name(), pin);
        for (PinDescriptor pin : definition.outputPins()) outputs.put(pin.name(), pin);
        StringBuilder transcript = new StringBuilder();
        for (String rawLine : scriptLines) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] words = line.split("\\s+");
            switch (words[0]) {
                case "set" -> {
                    String pinName = line.substring(line.indexOf(words[1], 3) + words[1].length()).trim();
                    PinDescriptor pin = inputs.get(pinName);
                    if (pin == null) throw new IllegalArgumentException("No input pin " + pinName);
                    simulation.setInput(pin, LogicValue.parseBitString(words[1]));
                }
                case "propagate" -> transcript.append("propagate ")
                        .append(simulation.propagate() == CircuitSimulation.PropagationOutcome.OSCILLATING ? "oscillating" : "stable")
                        .append('\n');
                case "tick" -> simulation.advanceOneTick();
                case "print" -> {
                    for (Map.Entry<String, PinDescriptor> output : outputs.entrySet()) {
                        transcript.append("out ").append(output.getKey()).append('=')
                                .append(simulation.readPin(output.getValue()).toBitString()).append('\n');
                    }
                }
                default -> throw new IllegalArgumentException("Bad script line: " + line);
            }
        }
        return transcript.toString();
    }

    public static void main(String[] arguments) throws IOException, CircuitLoadException {
        if (arguments.length != 2) {
            System.err.println("usage: ScriptRunner <circuit.circ> <script>");
            System.exit(2);
        }
        String circXml = Files.readString(Path.of(arguments[0]), StandardCharsets.UTF_8);
        List<String> script = Files.readAllLines(Path.of(arguments[1]), StandardCharsets.UTF_8);
        System.out.print(run(circXml, script));
    }
}
