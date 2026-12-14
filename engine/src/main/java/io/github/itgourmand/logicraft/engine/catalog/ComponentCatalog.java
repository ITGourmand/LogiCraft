package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.LogisimVersion;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.simulation.SubcircuitPortLayout;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.List;

public final class ComponentCatalog {
    private ComponentCatalog() {
    }

    public static ComponentModel modelFor(CircComponent component, LogisimVersion version) {
        AttributeReader attributes = new AttributeReader(component.attributes(), component.describe());
        if (component.isLocalSubcircuit()) {
            return new ComponentModel.Subcircuit(component.name(), attributes.facing("facing", Facing.EAST),
                    SubcircuitPortLayout.compactLength(component.attributes().get("size")));
        }
        String library = component.libraryDescriptor();
        String name = component.name();
        ComponentModel model = switch (library) {
            case "#Wiring" -> wiring(name, attributes, version);
            case "#Gates" -> gates(name, attributes);
            case "#Plexers" -> plexers(name, attributes, version);
            case "#Arithmetic" -> arithmetic(name, attributes);
            case "#Memory" -> memory(name, attributes);
            case "#I/O" -> inputOutput(name);
            case "#Base" -> name.equals("Text") ? new ComponentModel.Decoration() : null;
            case CircProject.LOGICRAFT_LIBRARY -> name.equals("Delay") ? TimingModels.delay(attributes) : null;
            default -> throw new UnsupportedCircuitException(
                    "Component " + component.describe() + " comes from library '" + library + "', which LogiCraft cannot load (only Logisim's built-in libraries are supported)");
        };
        if (model == null) {
            throw new UnsupportedCircuitException("Component '" + name + "' from " + library + " is not supported yet (" + component.describe() + ")");
        }
        return model;
    }

    private static ComponentModel wiring(String name, AttributeReader attributes, LogisimVersion version) {
        return switch (name) {
            case "Pin" -> WiringModels.pin(attributes);
            case "Tunnel" -> WiringModels.tunnel(attributes);
            case "Splitter" -> WiringModels.splitter(attributes, version);
            case "Probe" -> WiringModels.probe();
            case "Pull Resistor" -> WiringModels.pullResistor(attributes);
            case "Constant" -> WiringModels.constant(attributes);
            case "Power" -> WiringModels.power(attributes);
            case "Ground" -> WiringModels.ground(attributes);
            case "Clock" -> WiringModels.clock(attributes);
            case "Bit Extender" -> WiringModels.bitExtender(attributes);
            default -> null;
        };
    }

    private static ComponentModel gates(String name, AttributeReader attributes) {
        return switch (name) {
            case "AND Gate" -> GateModels.multiInputGate(GateModels.GateFunction.AND, attributes);
            case "OR Gate" -> GateModels.multiInputGate(GateModels.GateFunction.OR, attributes);
            case "NAND Gate" -> GateModels.multiInputGate(GateModels.GateFunction.NAND, attributes);
            case "NOR Gate" -> GateModels.multiInputGate(GateModels.GateFunction.NOR, attributes);
            case "XOR Gate" -> GateModels.multiInputGate(GateModels.GateFunction.XOR, attributes);
            case "XNOR Gate" -> GateModels.multiInputGate(GateModels.GateFunction.XNOR, attributes);
            case "Odd Parity" -> GateModels.multiInputGate(GateModels.GateFunction.ODD_PARITY, attributes);
            case "Even Parity" -> GateModels.multiInputGate(GateModels.GateFunction.EVEN_PARITY, attributes);
            case "NOT Gate" -> GateModels.notGate(attributes);
            case "Buffer" -> GateModels.buffer(attributes);
            case "Controlled Buffer" -> GateModels.controlledBuffer(false, attributes);
            case "Controlled Inverter" -> GateModels.controlledBuffer(true, attributes);
            default -> null;
        };
    }

    private static ComponentModel plexers(String name, AttributeReader attributes, LogisimVersion version) {
        return switch (name) {
            case "Multiplexer" -> PlexerModels.multiplexer(attributes, version);
            case "Demultiplexer" -> PlexerModels.demultiplexer(attributes, version);
            case "Decoder" -> PlexerModels.decoder(attributes, version);
            default -> null;
        };
    }

    private static ComponentModel arithmetic(String name, AttributeReader attributes) {
        return switch (name) {
            case "Adder" -> ArithmeticModels.adder(attributes);
            case "Subtractor" -> ArithmeticModels.subtractor(attributes);
            case "Multiplier" -> ArithmeticModels.multiplier(attributes);
            case "Divider" -> ArithmeticModels.divider(attributes);
            case "Negator" -> ArithmeticModels.negator(attributes);
            case "Comparator" -> ArithmeticModels.comparator(attributes);
            case "Shifter" -> ArithmeticModels.shifter(attributes);
            default -> null;
        };
    }

    private static ComponentModel memory(String name, AttributeReader attributes) {
        return switch (name) {
            case "D Flip-Flop" -> MemoryModels.flipFlop(MemoryModels.FlipFlopKind.D, attributes);
            case "T Flip-Flop" -> MemoryModels.flipFlop(MemoryModels.FlipFlopKind.T, attributes);
            case "J-K Flip-Flop" -> MemoryModels.flipFlop(MemoryModels.FlipFlopKind.JK, attributes);
            case "S-R Flip-Flop" -> MemoryModels.flipFlop(MemoryModels.FlipFlopKind.SR, attributes);
            case "Register" -> MemoryModels.register(attributes);
            case "Counter" -> MemoryModels.counter(attributes);
            default -> null;
        };
    }

    private static ComponentModel inputOutput(String name) {
        return switch (name) {
            case "LED" -> new ComponentModel.Passive(List.of(PortSpec.at(0, 0, 1)));
            case "Hex Digit Display" -> new ComponentModel.Passive(List.of(PortSpec.at(0, 0, 4), PortSpec.at(10, 0, 1)));
            case "7-Segment Display" -> new ComponentModel.Passive(List.of(
                    PortSpec.at(20, 0, 1), PortSpec.at(30, 0, 1), PortSpec.at(20, 60, 1), PortSpec.at(10, 60, 1),
                    PortSpec.at(0, 60, 1), PortSpec.at(10, 0, 1), PortSpec.at(0, 0, 1), PortSpec.at(30, 60, 1)));
            case "Button" -> new ComponentModel.Active(List.of(PortSpec.at(0, 0, 1)),
                    () -> new WiringModels.ConstantDriverBehaviour(LogicValue.FALSE));
            default -> null;
        };
    }
}
