package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.editor.transfer.BinaryMessage;
import io.github.itgourmand.logicraft.engine.editor.transfer.ChunkedTransfer;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorTransferTest {
    @Test
    void messagesSurviveEncodingAndChunking() throws Exception {
        String xml = CircuitDocumentTest.halfAdder().toCircXml();
        byte[] encoded = EditorMessages.encode(new EditorMessages.SaveProject("id", Map.of("main", xml, "half é", xml)));
        ChunkedTransfer.Assembler assembler = new ChunkedTransfer.Assembler(EditorMessages.MAXIMUM_COMPRESSED_BYTES);
        byte[] whole = null;
        for (ChunkedTransfer.Part part : ChunkedTransfer.split(42, encoded, 100)) whole = assembler.accept(part);
        EditorMessages.SaveProject decoded = EditorMessages.decodeSaveProject(whole);
        assertEquals("id", decoded.projectId());
        assertEquals(Map.of("main", xml, "half é", xml), decoded.modules());
        for (EditorMessages.Screen screen : List.of(
                new EditorMessages.OpenProject("id", "Calculator", Map.of("main", xml), "h", EditorMessages.CoreStatus.RUNNING, ""),
                new EditorMessages.ProjectList(List.of(new EditorMessages.ProjectSummary("id", "Calculator", 2, 3, EditorMessages.CoreStatus.FAILED))),
                new EditorMessages.PortSetup("id", "A", List.of(new EditorMessages.ProjectPins("id", "Calculator",
                        List.of(new EditorMessages.PinChoice("A", true, 4), new EditorMessages.PinChoice("S", false, 1))))))) {
            assertEquals(screen, EditorMessages.decodeScreen(EditorMessages.encode(screen)));
        }
    }

    @Test
    void liveSnapshotsKeepEveryReading() throws IOException {
        Map<GridPoint, LocationReading> readings = Map.of(
                new GridPoint(-10, 20), LocationReading.of(LogicValue.TRUE),
                new GridPoint(30, 40), LocationReading.of(LogicValue.of(4, 0b0001, 0b0010, 0b1000)),
                new GridPoint(50, 60), LocationReading.WIDTH_CONFLICT);
        EditorMessages.LiveSnapshot snapshot = new EditorMessages.LiveSnapshot("abc", EditorMessages.CoreStatus.OSCILLATING, "", 99, readings);
        EditorMessages.LiveSnapshot decoded = EditorMessages.decodeLiveSnapshot(EditorMessages.encode(snapshot));
        assertEquals(snapshot, decoded);
        assertEquals(LocationReading.ABSENT, decoded.reading(new GridPoint(0, 0)));
    }

    @Test
    void outOfOrderOrForeignPartsAreDropped() {
        byte[] message = new byte[1000];
        new Random(1).nextBytes(message);
        List<ChunkedTransfer.Part> parts = ChunkedTransfer.split(1, message, 300);
        ChunkedTransfer.Assembler assembler = new ChunkedTransfer.Assembler(10_000);
        assertEquals(null, assembler.accept(parts.get(0)));
        assertEquals(null, assembler.accept(parts.get(2)));
        assertEquals(null, assembler.accept(parts.get(3)));
        for (ChunkedTransfer.Part part : parts.subList(0, parts.size() - 1)) assertEquals(null, assembler.accept(part));
        assertTrue(Arrays.equals(message, assembler.accept(parts.get(parts.size() - 1))));
        ChunkedTransfer.Assembler small = new ChunkedTransfer.Assembler(500);
        byte[] result = null;
        for (ChunkedTransfer.Part part : parts) result = small.accept(part);
        assertEquals(null, result);
    }

    @Test
    void decompressionRefusesBombs() {
        byte[] zeros = new byte[2_000_000];
        byte[] compressed = BinaryMessage.compress(zeros);
        assertTrue(compressed.length < 10_000);
        assertThrows(IOException.class, () -> BinaryMessage.decompress(compressed, 1_000_000));
        assertThrows(IOException.class, () -> BinaryMessage.decompress(new byte[]{1, 2, 3, 4}, 1000));
    }
}
