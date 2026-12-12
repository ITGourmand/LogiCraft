package io.github.itgourmand.logicraft.engine;

import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitLoadException;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import io.github.itgourmand.logicraft.engine.simulation.SimulationOptions;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircuitLoadingTest {
    private static final String HEADER = """
            <?xml version="1.0" encoding="UTF-8" standalone="no"?>
            <project source="2.7.2" version="1.0">
              <lib desc="#Wiring" name="0"/>
              <lib desc="#Gates" name="1"/>
              <lib desc="#Memory" name="4"/>
              <main name="main"/>
            """;

    @Test
    void andGateDrivenByTwoLabelledPins() throws CircuitLoadException {
        String circuit = HEADER + """
                  <circuit name="main">
                    <comp lib="1" loc="(250,200)" name="AND Gate">
                      <a name="inputs" val="2"/>
                    </comp>
                    <comp lib="0" loc="(200,180)" name="Pin"><a name="label" val="A"/></comp>
                    <comp lib="0" loc="(200,220)" name="Pin"><a name="label" val="B"/></comp>
                    <comp lib="0" loc="(300,200)" name="Pin"><a name="output" val="true"/><a name="label" val="S"/></comp>
                    <wire from="(250,200)" to="(300,200)"/>
                  </circuit>
                </project>
                """;
        CircuitDefinition definition = CircuitDefinition.load(circuit);
        CircuitSimulation simulation = definition.newSimulation();
        PinDescriptor a = definition.findPin("A").orElseThrow();
        PinDescriptor b = definition.findPin("B").orElseThrow();
        PinDescriptor s = definition.findPin("S").orElseThrow();

        simulation.setInput(a, LogicValue.TRUE);
        simulation.setInput(b, LogicValue.TRUE);
        assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
        assertEquals(LogicValue.TRUE, simulation.readPin(s));

        simulation.setInput(b, LogicValue.FALSE);
        simulation.propagate();
        assertEquals(LogicValue.FALSE, simulation.readPin(s));
    }

    @Test
    void enabledInverterLoopIsReportedAsOscillating() throws CircuitLoadException {
        String circuit = HEADER + """
                  <circuit name="main">
                    <comp lib="1" loc="(300,200)" name="AND Gate"><a name="inputs" val="2"/></comp>
                    <comp lib="0" loc="(250,180)" name="Pin"><a name="label" val="EN"/></comp>
                    <comp lib="1" loc="(250,220)" name="NOT Gate"><a name="facing" val="west"/></comp>
                    <wire from="(300,200)" to="(300,220)"/>
                    <wire from="(280,220)" to="(300,220)"/>
                  </circuit>
                </project>
                """;
        CircuitDefinition definition = CircuitDefinition.load(circuit);
        CircuitSimulation simulation = definition.newSimulation();
        PinDescriptor enable = definition.findPin("EN").orElseThrow();
        simulation.setInput(enable, LogicValue.FALSE);
        assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
        simulation.setInput(enable, LogicValue.TRUE);
        assertEquals(CircuitSimulation.PropagationOutcome.OSCILLATING, simulation.propagate());
        assertTrue(simulation.isOscillating());
    }

    @Test
    void aFileCannotAskForSoManyStepsThatAnOscillationFreezesTheGame() throws CircuitLoadException {
        assertEquals(SimulationOptions.MAXIMUM_OSCILLATION_STEP_LIMIT,
                SimulationOptions.fromProjectOptions(Map.of("simlimit", "2000000000")).oscillationStepLimit(), "checked first: without it the loop below would never end");
        String circuit = HEADER + """
                  <options><a name="simlimit" val="2000000000"/></options>
                  <circuit name="main">
                    <comp lib="1" loc="(300,200)" name="AND Gate"><a name="inputs" val="2"/></comp>
                    <comp lib="0" loc="(250,180)" name="Pin"><a name="label" val="EN"/></comp>
                    <comp lib="1" loc="(250,220)" name="NOT Gate"><a name="facing" val="west"/></comp>
                    <wire from="(300,200)" to="(300,220)"/>
                    <wire from="(280,220)" to="(300,220)"/>
                  </circuit>
                </project>
                """;
        CircuitDefinition definition = CircuitDefinition.load(circuit);
        CircuitSimulation simulation = definition.newSimulation();
        PinDescriptor enable = definition.findPin("EN").orElseThrow();
        simulation.setInput(enable, LogicValue.FALSE);
        assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
        simulation.setInput(enable, LogicValue.TRUE);
        assertEquals(CircuitSimulation.PropagationOutcome.OSCILLATING, simulation.propagate(), "after the most steps Logisim offers, whatever the file asks");
    }

    @Test
    void unsupportedComponentsAreNamedInTheError() {
        String circuit = HEADER + """
                  <circuit name="main">
                    <comp lib="4" loc="(300,200)" name="RAM"/>
                  </circuit>
                </project>
                """;
        CircuitLoadException failure = assertThrows(CircuitLoadException.class, () -> CircuitDefinition.load(circuit));
        assertTrue(failure.getMessage().contains("RAM"), failure.getMessage());
    }

    @Test
    void circuitContainingItselfIsRejected() {
        String circuit = HEADER + """
                  <circuit name="main">
                    <comp loc="(300,200)" name="main"/>
                  </circuit>
                </project>
                """;
        assertThrows(CircuitLoadException.class, () -> CircuitDefinition.load(circuit));
    }

    @Test
    void documentTypeDeclarationsAreRefused() {
        String hostile = """
                <?xml version="1.0"?>
                <!DOCTYPE project [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <project source="2.7.2" version="1.0"><circuit name="&secret;"/></project>
                """;
        assertThrows(CircuitLoadException.class, () -> CircuitDefinition.load(hostile));
    }

    @Test
    void combineFollowsLogisimWireResolution() {
        assertEquals(LogicValue.TRUE, LogicValue.UNKNOWN.combine(LogicValue.TRUE));
        assertEquals(LogicValue.ERROR, LogicValue.TRUE.combine(LogicValue.FALSE));
        assertEquals("1x0E", LogicValue.parseBitString("1x0E").toBitString());
        assertEquals(LogicValue.known(4, 0b1010), LogicValue.parseBitString("1010"));
    }
}
