package io.github.itgourmand.logicraft.engine;

import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitLoadException;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DelayComponentTest {
    private static final String HEADER = """
            <?xml version="1.0" encoding="UTF-8" standalone="no"?>
            <project source="2.7.1" version="1.0">
              <lib desc="#Wiring" name="0"/>
              <lib desc="#Gates" name="1"/>
              <lib desc="#LogiCraft" name="7"/>
              <main name="main"/>
            """;

    /** An input A, a delay, an output S. */
    private static String inputThenDelay(int width, int ticksBeforeOn, int ticksBeforeOff) {
        return HEADER + """
                  <circuit name="main">
                    <comp lib="0" loc="(100,100)" name="Pin"><a name="width" val="%1$d"/><a name="label" val="A"/></comp>
                    <comp lib="7" loc="(160,100)" name="Delay"><a name="width" val="%1$d"/><a name="onDelay" val="%2$d"/><a name="offDelay" val="%3$d"/></comp>
                    <comp lib="0" loc="(200,100)" name="Pin"><a name="facing" val="west"/><a name="output" val="true"/><a name="width" val="%1$d"/><a name="label" val="S"/></comp>
                    <wire from="(100,100)" to="(130,100)"/>
                    <wire from="(160,100)" to="(200,100)"/>
                  </circuit>
                </project>
                """.formatted(width, ticksBeforeOn, ticksBeforeOff);
    }

    /** A clock seen on C, a delay after it, an output S. */
    private static String clockThenDelay(int ticksHigh, int ticksLow, int ticksBeforeOn, int ticksBeforeOff) {
        return HEADER + """
                  <circuit name="main">
                    <comp lib="0" loc="(100,100)" name="Clock"><a name="highDuration" val="%d"/><a name="lowDuration" val="%d"/></comp>
                    <comp lib="7" loc="(160,100)" name="Delay"><a name="onDelay" val="%d"/><a name="offDelay" val="%d"/></comp>
                    <comp lib="0" loc="(200,100)" name="Pin"><a name="facing" val="west"/><a name="output" val="true"/><a name="label" val="S"/></comp>
                    <comp lib="0" loc="(120,140)" name="Pin"><a name="facing" val="north"/><a name="output" val="true"/><a name="label" val="C"/></comp>
                    <wire from="(100,100)" to="(130,100)"/>
                    <wire from="(120,100)" to="(120,140)"/>
                    <wire from="(160,100)" to="(200,100)"/>
                  </circuit>
                </project>
                """.formatted(ticksHigh, ticksLow, ticksBeforeOn, ticksBeforeOff);
    }

    /** G is A or its opposite, always 1 once settled: when A falls, G drops for the time the NOT gate takes to answer. */
    private static String delayAfterASignalThatGlitches(int ticksBeforeOn, int ticksBeforeOff) {
        return HEADER + """
                  <circuit name="main">
                    <comp lib="0" loc="(100,100)" name="Pin"><a name="label" val="A"/></comp>
                    <comp lib="1" loc="(160,140)" name="NOT Gate"/>
                    <comp lib="1" loc="(200,110)" name="OR Gate"><a name="size" val="30"/><a name="inputs" val="2"/></comp>
                    <comp lib="7" loc="(240,110)" name="Delay"><a name="onDelay" val="%d"/><a name="offDelay" val="%d"/></comp>
                    <comp lib="0" loc="(280,110)" name="Pin"><a name="facing" val="west"/><a name="output" val="true"/><a name="label" val="S"/></comp>
                    <comp lib="0" loc="(200,150)" name="Pin"><a name="facing" val="north"/><a name="output" val="true"/><a name="label" val="G"/></comp>
                    <wire from="(100,100)" to="(120,100)"/>
                    <wire from="(120,100)" to="(170,100)"/>
                    <wire from="(120,100)" to="(120,140)"/>
                    <wire from="(120,140)" to="(130,140)"/>
                    <wire from="(160,140)" to="(170,140)"/>
                    <wire from="(170,120)" to="(170,140)"/>
                    <wire from="(200,110)" to="(210,110)"/>
                    <wire from="(200,110)" to="(200,150)"/>
                    <wire from="(240,110)" to="(280,110)"/>
                  </circuit>
                </project>
                """.formatted(ticksBeforeOn, ticksBeforeOff);
    }

    private static final class Bench {
        private final CircuitDefinition definition;
        private final CircuitSimulation simulation;

        Bench(String circuit) throws CircuitLoadException {
            definition = CircuitDefinition.load(circuit);
            simulation = definition.newSimulation();
            assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
        }

        /** What the player does in the editor's test: the input changes between two ticks. */
        void set(String bits) {
            simulation.setInput(definition.findPin("A").orElseThrow(), LogicValue.parseBitString(bits));
            assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
        }

        String read(String pin) {
            return simulation.readPin(definition.findPin(pin).orElseThrow()).toBitString();
        }

        List<String> shownOverTicks(int ticks) {
            List<String> shown = new ArrayList<>();
            for (int tick = 0; tick < ticks; tick++) {
                simulation.advanceOneTick();
                assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
                shown.add(read("S"));
            }
            return shown;
        }

        /** What the world does at every game tick: it reads its inputs, then lets the circuit live that tick. */
        String shownAfterStepOfTheWorld(String inputBitsOrNull, int ticksInStep) {
            if (inputBitsOrNull != null) simulation.setInput(definition.findPin("A").orElseThrow(), LogicValue.parseBitString(inputBitsOrNull));
            assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.advanceOneStepOfTheWorld(ticksInStep));
            return read("S");
        }
    }

    @Test
    void theOutputFollowsOnceTheInputHasHeldForItsDelay() throws Exception {
        Bench bench = new Bench(inputThenDelay(1, 3, 5));
        assertEquals("0", bench.read("S"));
        bench.set("1");
        assertEquals("0", bench.read("S"), "nothing before time passes");
        assertEquals(List.of("0", "0", "1", "1"), bench.shownOverTicks(4), "on at the third tick");
        bench.set("0");
        assertEquals(List.of("1", "1", "1", "1", "0", "0"), bench.shownOverTicks(6), "off at the fifth tick");
    }

    @Test
    void whatDoesNotLastItsDelayIsNeverShown() throws Exception {
        Bench bench = new Bench(inputThenDelay(1, 3, 5));
        bench.set("1");
        bench.shownOverTicks(2);
        bench.set("0");
        assertTrue(bench.shownOverTicks(10).stream().allMatch("0"::equals), "a 1 of two ticks does not pass a delay of three");

        bench.set("1");
        assertEquals("1", bench.shownOverTicks(3).get(2));
        bench.set("0");
        bench.shownOverTicks(4);
        bench.set("1");
        assertTrue(bench.shownOverTicks(10).stream().allMatch("1"::equals), "nor a 0 of four ticks a delay of five");

        bench.set("0");
        bench.shownOverTicks(4);
        bench.set("1");
        bench.shownOverTicks(1);
        bench.set("0");
        assertEquals(List.of("1", "1", "1", "1", "0"), bench.shownOverTicks(5), "the wait starts over each time the input comes back");
    }

    @Test
    void aGlitchShorterThanATickDoesNotStartTheWaitOver() throws Exception {
        Bench bench = new Bench(delayAfterASignalThatGlitches(5, 1));
        bench.set("1");
        assertEquals("1", bench.read("G"));
        assertEquals(List.of("0", "0"), bench.shownOverTicks(2));
        bench.set("0");
        assertEquals("1", bench.read("G"), "once settled, the delay is asked the same 1 as before");
        assertEquals(List.of("0", "0", "1"), bench.shownOverTicks(3), "on at the fifth tick since that 1 was first asked");

        Bench offAtOnce = new Bench(delayAfterASignalThatGlitches(5, 0));
        offAtOnce.set("1");
        offAtOnce.shownOverTicks(2);
        offAtOnce.set("0");
        assertEquals(List.of("0", "0", "0", "0", "1"), offAtOnce.shownOverTicks(5), "a delay of zero is a wire: it saw the 0 of the glitch, so the wait began again");
    }

    @Test
    void aBusIsDelayedAsOneValueAndNeverShowsANumberItWasNotSent() throws Exception {
        Bench bench = new Bench(inputThenDelay(4, 4, 1));
        bench.set("1100");
        assertEquals(List.of("0000", "0000", "0000", "1100"), bench.shownOverTicks(4));
        bench.set("0011");
        assertEquals(List.of("1100", "1100", "1100", "0011"), bench.shownOverTicks(4), "no 0000 nor 1111 on the way from 12 to 3");
        bench.set("0101");
        bench.shownOverTicks(2);
        bench.set("0110");
        assertEquals(List.of("0011", "0011", "0011", "0110"), bench.shownOverTicks(4), "a number replaced before its delay is over is skipped");
        bench.set("0000");
        assertEquals(List.of("0000"), bench.shownOverTicks(1), "only 0 counts as off");
    }

    @Test
    void aDelayOfZeroTicksAnswersAtOnce() throws Exception {
        Bench onAtOnce = new Bench(inputThenDelay(1, 0, 4));
        onAtOnce.set("1");
        assertEquals("1", onAtOnce.read("S"));
        onAtOnce.set("0");
        assertEquals("1", onAtOnce.read("S"));
        assertEquals(List.of("1", "1", "1", "0"), onAtOnce.shownOverTicks(4));

        Bench plainWire = new Bench(inputThenDelay(2, 0, 0));
        for (String bits : List.of("11", "01", "00", "10")) {
            plainWire.set(bits);
            assertEquals(bits, plainWire.read("S"));
        }
    }

    @Test
    void whatIsNotAOneTakesTheOffDelayAndIsShownAsItIs() throws Exception {
        String floatingInput = inputThenDelay(1, 2, 3).replace("<a name=\"label\" val=\"A\"/>", "<a name=\"tristate\" val=\"true\"/><a name=\"label\" val=\"A\"/>");
        Bench bench = new Bench(floatingInput);
        bench.set("1");
        assertEquals(List.of("0", "1"), bench.shownOverTicks(2));
        bench.set("x");
        assertEquals(List.of("1", "1", "x"), bench.shownOverTicks(3));
    }

    @Test
    void inTheWorldAWaitLastsExactlyAsManyGameTicksAsAsked() throws Exception {
        for (int delay : new int[]{0, 1, 2, 7}) {
            Bench bench = new Bench(inputThenDelay(1, delay, delay));
            for (int warmUp = 0; warmUp < 3; warmUp++) assertEquals("0", bench.shownAfterStepOfTheWorld("0", 1));
            List<String> shown = new ArrayList<>();
            for (int step = 0; step <= delay + 1; step++) shown.add(bench.shownAfterStepOfTheWorld("1", 1));
            List<String> expected = new ArrayList<>();
            for (int step = 0; step <= delay + 1; step++) expected.add(step < delay ? "0" : "1");
            assertEquals(expected, shown, "a lever read at one game tick lights the output " + delay + " game ticks later");
            shown.clear();
            for (int step = 0; step <= delay + 1; step++) shown.add(bench.shownAfterStepOfTheWorld("0", 1));
            expected.replaceAll(bit -> bit.equals("0") ? "1" : "0");
            assertEquals(expected, shown, "and puts it out as late");
        }
    }

    @Test
    void theWaitIsCountedInTicksOfTheCircuitWhateverTheirPaceInTheWorld() throws Exception {
        Bench twoTicksAStep = new Bench(inputThenDelay(1, 4, 4));
        twoTicksAStep.shownAfterStepOfTheWorld("0", 2);
        assertEquals(List.of("0", "0", "1"),
                List.of(twoTicksAStep.shownAfterStepOfTheWorld("1", 2), twoTicksAStep.shownAfterStepOfTheWorld("1", 2), twoTicksAStep.shownAfterStepOfTheWorld("1", 2)),
                "four ticks at two ticks a game tick are two game ticks");

        Bench stoppedTime = new Bench(inputThenDelay(1, 2, 2));
        for (int step = 0; step < 5; step++) assertEquals("0", stoppedTime.shownAfterStepOfTheWorld("1", 0), "no tick, no wait that ends");
        assertEquals("0", stoppedTime.shownAfterStepOfTheWorld("1", 1), "the first of its two ticks");
        assertEquals("1", stoppedTime.shownAfterStepOfTheWorld("1", 1), "the second");
    }

    @Test
    void afterAClockOfTheCircuitTheWaitIsTheSame() throws Exception {
        int delay = 3;
        Bench bench = new Bench(clockThenDelay(5, 4, delay, delay));
        List<String> clock = new ArrayList<>();
        List<String> delayed = new ArrayList<>();
        for (int step = 0; step < 60; step++) {
            delayed.add(bench.shownAfterStepOfTheWorld(null, 1));
            clock.add(bench.read("C"));
        }
        assertTrue(clock.contains("1") && clock.contains("0"));
        for (int step = delay + 9; step < 60; step++) {
            assertEquals(clock.get(step - delay), delayed.get(step), "at step " + step + " the output shows the clock of " + delay + " game ticks before");
        }
    }

    @Test
    void aLoopThroughADelayMakesAClockWithItsTwoDelays() throws Exception {
        String loop = HEADER + """
                  <circuit name="main">
                    <comp lib="7" loc="(160,100)" name="Delay"><a name="onDelay" val="2"/><a name="offDelay" val="3"/></comp>
                    <comp lib="1" loc="(150,140)" name="NOT Gate"><a name="facing" val="west"/></comp>
                    <comp lib="0" loc="(200,100)" name="Pin"><a name="facing" val="west"/><a name="output" val="true"/><a name="label" val="S"/></comp>
                    <wire from="(160,100)" to="(200,100)"/>
                    <wire from="(180,100)" to="(180,140)"/>
                    <wire from="(130,140)" to="(150,140)"/>
                    <wire from="(130,100)" to="(130,140)"/>
                  </circuit>
                </project>
                """;
        Bench bench = new Bench(loop);
        assertEquals(List.of("0", "1", "1", "1", "0", "0", "1", "1", "1", "0", "0", "1"), bench.shownOverTicks(12),
                "on two ticks after the output went off, off three ticks after it went on");
    }

    @Test
    void theEditorWritesItInTheLibraryOfLogiCraftAndReadsItBack() throws Exception {
        CircuitDocument document = CircuitDocument.empty();
        CircComponent delay = document.addComponent(ComponentPalette.byId("delay"), new GridPoint(160, 100), Map.of("onDelay", "40"));
        assertEquals(List.of(new GridPoint(160, 100), new GridPoint(130, 100)), document.portsOf(delay), "the output, then the input behind it");
        String written = document.toCircXml();
        assertTrue(written.contains("desc=\"" + CircProject.LOGICRAFT_LIBRARY + "\""), "the file names the library the delay comes from");

        CircuitDocument reopened = CircuitDocument.open(written);
        CircComponent read = reopened.components().get(0);
        assertEquals("delay", ComponentPalette.kindOf(read).id());
        assertEquals("40", read.attributes().get("onDelay"));
        assertEquals("20", read.attributes().get("offDelay"));
        assertEquals(written, reopened.toCircXml(), "written again, the file is the same");

        reopened.delete(List.of(read), List.of());
        assertTrue(!reopened.toCircXml().contains(CircProject.LOGICRAFT_LIBRARY), "without the delay the file opens in Logisim again");
    }
}
