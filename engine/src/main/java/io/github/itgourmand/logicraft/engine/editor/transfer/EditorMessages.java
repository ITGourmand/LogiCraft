package io.github.itgourmand.logicraft.engine.editor.transfer;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.ProjectStore;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EditorMessages {
    private static final int FORMAT_VERSION = 3;
    public static final int MAXIMUM_MESSAGE_BYTES = 2 * CircFileReader.MAXIMUM_FILE_LENGTH + 64 * 1024;
    public static final int MAXIMUM_COMPRESSED_BYTES = 8 * 1024 * 1024;
    private static final int MAXIMUM_LIVE_LOCATIONS = 200_000;
    private static final int MAXIMUM_ENTRIES = 10_000;

    private static final int OPEN_PROJECT = 1;
    private static final int PROJECT_LIST = 2;
    private static final int PORT_SETUP = 3;

    private EditorMessages() {
    }

    public enum CoreStatus {EMPTY, RUNNING, OSCILLATING, FAILED}

    public sealed interface Screen permits OpenProject, ProjectList, PortSetup {
    }

    public record OpenProject(String projectId, String projectName, Map<String, String> modules, String projectHash,
                              CoreStatus status, String failure) implements Screen {
    }

    public record ProjectSummary(String id, String name, int modules, int ports, CoreStatus status) {
    }

    public record ProjectList(List<ProjectSummary> projects) implements Screen {
    }

    public record PinChoice(String name, boolean input, int width) {
    }

    public record ProjectPins(String id, String name, List<PinChoice> pins) {
    }

    public record PortSetup(String projectId, String pinName, List<ProjectPins> projects) implements Screen {
    }

    public record SaveProject(String projectId, Map<String, String> modules) {
    }

    public record LiveSnapshot(String projectHash, CoreStatus status, String failure, long tickCount, Map<GridPoint, LocationReading> readings) {
        public LocationReading reading(GridPoint point) {
            LocationReading reading = readings.get(point);
            return reading == null ? LocationReading.ABSENT : reading;
        }
    }

    public static byte[] encode(Screen screen) {
        BinaryMessage.Writer writer = new BinaryMessage.Writer().varInt(FORMAT_VERSION);
        switch (screen) {
            case OpenProject open -> {
                writer.varInt(OPEN_PROJECT).text(open.projectId()).text(open.projectName());
                writeTexts(writer, open.modules());
                writer.text(open.projectHash()).varInt(open.status().ordinal()).text(open.failure());
            }
            case ProjectList list -> {
                writer.varInt(PROJECT_LIST).varInt(list.projects().size());
                for (ProjectSummary project : list.projects()) {
                    writer.text(project.id()).text(project.name()).varInt(project.modules()).varInt(project.ports()).varInt(project.status().ordinal());
                }
            }
            case PortSetup setup -> {
                writer.varInt(PORT_SETUP).text(setup.projectId()).text(setup.pinName()).varInt(setup.projects().size());
                for (ProjectPins project : setup.projects()) {
                    writer.text(project.id()).text(project.name()).varInt(project.pins().size());
                    for (PinChoice pin : project.pins()) writer.text(pin.name()).bool(pin.input()).varInt(pin.width());
                }
            }
        }
        return writer.toCompressedBytes();
    }

    public static Screen decodeScreen(byte[] compressed) throws IOException {
        BinaryMessage.Reader reader = reader(compressed);
        int kind = reader.varInt();
        return switch (kind) {
            case OPEN_PROJECT -> new OpenProject(reader.text(), reader.text(), readTexts(reader), reader.text(), status(reader.varInt()), reader.text());
            case PROJECT_LIST -> {
                int count = count(reader);
                List<ProjectSummary> projects = new ArrayList<>(count);
                for (int index = 0; index < count; index++) {
                    projects.add(new ProjectSummary(reader.text(), reader.text(), reader.varInt(), reader.varInt(), status(reader.varInt())));
                }
                yield new ProjectList(List.copyOf(projects));
            }
            case PORT_SETUP -> {
                String projectId = reader.text();
                String pinName = reader.text();
                int count = count(reader);
                List<ProjectPins> projects = new ArrayList<>(count);
                for (int index = 0; index < count; index++) {
                    String id = reader.text();
                    String name = reader.text();
                    int pinCount = count(reader);
                    List<PinChoice> pins = new ArrayList<>(pinCount);
                    for (int pin = 0; pin < pinCount; pin++) pins.add(new PinChoice(reader.text(), reader.bool(), reader.varInt()));
                    projects.add(new ProjectPins(id, name, List.copyOf(pins)));
                }
                yield new PortSetup(projectId, pinName, List.copyOf(projects));
            }
            default -> throw new IOException("Unknown screen " + kind);
        };
    }

    public static byte[] encode(SaveProject message) {
        BinaryMessage.Writer writer = new BinaryMessage.Writer().varInt(FORMAT_VERSION).text(message.projectId());
        writeTexts(writer, message.modules());
        return writer.toCompressedBytes();
    }

    public static SaveProject decodeSaveProject(byte[] compressed) throws IOException {
        BinaryMessage.Reader reader = reader(compressed);
        return new SaveProject(reader.text(), readTexts(reader));
    }

    public static byte[] encode(LiveSnapshot snapshot) {
        BinaryMessage.Writer writer = new BinaryMessage.Writer().varInt(FORMAT_VERSION).text(snapshot.projectHash())
                .varInt(snapshot.status().ordinal()).text(snapshot.failure()).longValue(snapshot.tickCount())
                .varInt(snapshot.readings().size());
        for (Map.Entry<GridPoint, LocationReading> entry : snapshot.readings().entrySet()) {
            writer.signedVarInt(entry.getKey().x()).signedVarInt(entry.getKey().y());
            LocationReading reading = entry.getValue();
            writer.varInt(reading.kind().ordinal());
            if (reading.kind() == LocationReading.Kind.VALUE) {
                LogicValue value = reading.value();
                writer.varInt(value.width()).varInt(value.errorBits()).varInt(value.unknownBits()).varInt(value.valueBits());
            }
        }
        return writer.toCompressedBytes();
    }

    public static LiveSnapshot decodeLiveSnapshot(byte[] compressed) throws IOException {
        BinaryMessage.Reader reader = reader(compressed);
        String hash = reader.text();
        CoreStatus status = status(reader.varInt());
        String failure = reader.text();
        long tickCount = reader.longValue();
        int count = reader.varInt();
        if (count < 0 || count > MAXIMUM_LIVE_LOCATIONS) throw new IOException("Too many locations: " + count);
        Map<GridPoint, LocationReading> readings = new LinkedHashMap<>();
        LocationReading.Kind[] kinds = LocationReading.Kind.values();
        for (int index = 0; index < count; index++) {
            GridPoint point = new GridPoint(reader.signedVarInt(), reader.signedVarInt());
            int kindIndex = reader.varInt();
            if (kindIndex < 0 || kindIndex >= kinds.length) throw new IOException("Bad reading kind");
            LocationReading reading = switch (kinds[kindIndex]) {
                case ABSENT -> LocationReading.ABSENT;
                case WIDTH_CONFLICT -> LocationReading.WIDTH_CONFLICT;
                case UNDETERMINED_WIDTH -> LocationReading.UNDETERMINED_WIDTH;
                case VALUE -> {
                    int width = reader.varInt();
                    if (width < 1 || width > LogicValue.MAXIMUM_WIDTH) throw new IOException("Bad width " + width);
                    yield LocationReading.of(LogicValue.of(width, reader.varInt(), reader.varInt(), reader.varInt()));
                }
            };
            readings.put(point, reading);
        }
        return new LiveSnapshot(hash, status, failure, tickCount, Map.copyOf(readings));
    }

    private static void writeTexts(BinaryMessage.Writer writer, Map<String, String> texts) {
        writer.varInt(texts.size());
        for (Map.Entry<String, String> entry : texts.entrySet()) writer.text(entry.getKey()).text(entry.getValue());
    }

    private static Map<String, String> readTexts(BinaryMessage.Reader reader) throws IOException {
        int count = reader.varInt();
        if (count < 0 || count > ProjectStore.MAXIMUM_MODULES) throw new IOException("Too many modules: " + count);
        Map<String, String> texts = new LinkedHashMap<>();
        for (int index = 0; index < count; index++) texts.put(reader.text(), reader.text());
        return java.util.Collections.unmodifiableMap(texts);
    }

    private static int count(BinaryMessage.Reader reader) throws IOException {
        int count = reader.varInt();
        if (count < 0 || count > MAXIMUM_ENTRIES) throw new IOException("Too many entries: " + count);
        return count;
    }

    private static BinaryMessage.Reader reader(byte[] compressed) throws IOException {
        BinaryMessage.Reader reader = new BinaryMessage.Reader(compressed, MAXIMUM_MESSAGE_BYTES);
        int version = reader.varInt();
        if (version != FORMAT_VERSION) throw new IOException("Unsupported LogiCraft editor message version " + version);
        return reader;
    }

    private static CoreStatus status(int ordinal) throws IOException {
        CoreStatus[] values = CoreStatus.values();
        if (ordinal < 0 || ordinal >= values.length) throw new IOException("Bad status");
        return values[ordinal];
    }
}
