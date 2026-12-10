package io.github.itgourmand.logicraft.engine;

import io.github.itgourmand.logicraft.engine.simulation.ScriptRunner;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GoldenTranscriptTest {
    @TestFactory
    Stream<DynamicTest> engineMatchesLogisimTranscripts() throws IOException, URISyntaxException {
        Path goldenDirectory = Path.of(GoldenTranscriptTest.class.getResource("/golden").toURI());
        List<Path> circuits;
        try (Stream<Path> files = Files.list(goldenDirectory)) {
            circuits = files.filter(path -> path.toString().endsWith(".circ")).sorted().toList();
        }
        return circuits.stream().map(circuit -> DynamicTest.dynamicTest(circuit.getFileName().toString(), () -> {
            Path script = sibling(circuit, ".script");
            Path expected = sibling(circuit, ".expected");
            String transcript = ScriptRunner.run(
                    Files.readString(circuit, StandardCharsets.UTF_8),
                    Files.readAllLines(script, StandardCharsets.UTF_8));
            assertEquals(Files.readString(expected, StandardCharsets.UTF_8), transcript);
        }));
    }

    private static Path sibling(Path circuit, String extension) {
        String name = circuit.getFileName().toString();
        return circuit.resolveSibling(name.substring(0, name.length() - ".circ".length()) + extension);
    }
}
