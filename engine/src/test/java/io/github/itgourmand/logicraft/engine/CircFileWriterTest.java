package io.github.itgourmand.logicraft.engine;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFileWriter;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.ScriptRunner;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircFileWriterTest {
    @TestFactory
    Stream<DynamicTest> rewritingTheMainCircuitKeepsEveryTranscript() throws IOException, URISyntaxException {
        return goldenCircuits().stream().map(circuit -> DynamicTest.dynamicTest("rewrite " + circuit.getFileName(), () -> {
            String original = Files.readString(circuit, StandardCharsets.UTF_8);
            CircProject project = CircFileReader.read(original);
            String rewritten = CircFileWriter.replaceCircuit(original, project.mainCircuit());
            assertEquals(project.mainCircuit(), CircFileReader.read(rewritten).mainCircuit());
            assertEquals(expectedTranscript(circuit), ScriptRunner.run(rewritten, script(circuit)));
        }));
    }

    @TestFactory
    Stream<DynamicTest> aNewProjectRunsLikeTheSingleCircuitOriginal() throws IOException, URISyntaxException {
        return goldenCircuits().stream().map(circuit -> DynamicTest.dynamicTest("new project " + circuit.getFileName(), () -> {
            String original = Files.readString(circuit, StandardCharsets.UTF_8);
            CircProject project = CircFileReader.read(original);
            boolean singleModernCircuit = project.circuits().size() == 1 && project.sourceVersion().isAtLeast(2, 7, 0, 0);
            if (!singleModernCircuit) return;
            String written = CircFileWriter.writeNewProject(project.mainCircuit());
            assertEquals(project.mainCircuit(), CircFileReader.read(written).mainCircuit());
            assertEquals(expectedTranscript(circuit), ScriptRunner.run(written, script(circuit)));
        }));
    }

    @Test
    void writesAttributesThatNeedEscaping() throws Exception {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("label", "A & <B> \"quoted\"\nsecond line");
        CircComponent pin = new CircComponent("#Wiring", "Pin", new GridPoint(100, 100), attributes);
        CircCircuit circuit = new CircCircuit("main & co", List.of(pin), List.of(new CircWire(new GridPoint(100, 100), new GridPoint(150, 100))), null);
        String written = CircFileWriter.writeNewProject(circuit);
        CircProject reread = CircFileReader.read(written);
        assertEquals("main & co", reread.mainCircuit().name());
        assertEquals(attributes.get("label"), reread.mainCircuit().components().get(0).attributes().get("label"));
        assertTrue(written.contains("source=\"2.7.1\""));
    }

    @Test
    void oldFilesGainAWiringLibraryWithoutChangingOtherCircuits() throws Exception {
        String legacy = """
                <?xml version="1.0" encoding="UTF-8" standalone="no"?>
                <project source="2.5.0" version="1.0">
                  <lib desc="#Base" name="0"/>
                  <lib desc="#Gates" name="1"/>
                  <main name="main"/>
                  <circuit name="main">
                    <comp lib="0" loc="(100,100)" name="Pin"><a name="label" val="A"/></comp>
                  </circuit>
                  <circuit name="other">
                    <comp lib="0" loc="(100,100)" name="Pin"><a name="label" val="B"/></comp>
                    <comp lib="1" loc="(200,100)" name="Constant"/>
                  </circuit>
                </project>
                """;
        CircProject before = CircFileReader.read(legacy);
        String rewritten = CircFileWriter.replaceCircuit(legacy, before.mainCircuit());
        CircProject after = CircFileReader.read(rewritten);
        assertEquals(before.circuits(), after.circuits());
    }

    private static List<Path> goldenCircuits() throws IOException, URISyntaxException {
        Path goldenDirectory = Path.of(CircFileWriterTest.class.getResource("/golden").toURI());
        try (Stream<Path> files = Files.list(goldenDirectory)) {
            return files.filter(path -> path.toString().endsWith(".circ")).sorted().toList();
        }
    }

    private static String expectedTranscript(Path circuit) throws IOException {
        return Files.readString(sibling(circuit, ".expected"), StandardCharsets.UTF_8);
    }

    private static List<String> script(Path circuit) throws IOException {
        return Files.readAllLines(sibling(circuit, ".script"), StandardCharsets.UTF_8);
    }

    private static Path sibling(Path circuit, String extension) {
        String name = circuit.getFileName().toString();
        return circuit.resolveSibling(name.substring(0, name.length() - ".circ".length()) + extension);
    }
}
