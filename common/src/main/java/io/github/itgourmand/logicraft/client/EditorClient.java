package io.github.itgourmand.logicraft.client;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.circuit.CircuitLibrary;
import io.github.itgourmand.logicraft.engine.editor.transfer.ChunkedTransfer;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorColors;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorHost;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorPreferences;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorView;
import io.github.itgourmand.logicraft.engine.editor.ui.PortSetupView;
import io.github.itgourmand.logicraft.engine.editor.ui.ProjectListView;
import io.github.itgourmand.logicraft.engine.editor.ui.ScreenView;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import io.github.itgourmand.logicraft.platform.Services;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public final class EditorClient {
    private static final ChunkedTransfer.Assembler OPENING = new ChunkedTransfer.Assembler(EditorMessages.MAXIMUM_COMPRESSED_BYTES);
    private static final AtomicInteger UPLOAD_IDS = new AtomicInteger();
    private static final int COLORS_PROBLEMS_LOGGED = 8;
    private static EditorPreferences preferences;
    private static boolean colorsLoaded;

    private EditorClient() {
    }

    public static void receiveOpenPart(EditorPayloads.OpenPart payload) {
        byte[] whole = OPENING.accept(payload.part());
        if (whole == null) return;
        EditorMessages.Screen screen;
        try {
            screen = EditorMessages.decodeScreen(whole);
        } catch (IOException corrupted) {
            LogiCraft.LOG.warn("Cannot open a LogiCraft screen: {}", corrupted.getMessage());
            return;
        }
        BlockPos target = payload.target();
        LogiCraftScreen open = openScreen(target);
        switch (screen) {
            case EditorMessages.ProjectList list -> {
                if (open != null && open.view() instanceof ProjectListView view) view.acceptList(list);
                else show(Component.translatable("logicraft.projects.title_plain"), target, new ProjectListView(new ListHost(target), list), null);
            }
            case EditorMessages.PortSetup setup -> {
                if (open != null && open.view() instanceof PortSetupView view) view.acceptSetup(setup);
                else show(Component.translatable("block.logicraft.port"), target, new PortSetupView(new PortHost(target), setup), null);
            }
            case EditorMessages.OpenProject project -> {
                ProjectHost host = new ProjectHost(target, project.projectId());
                show(Component.translatable("logicraft.editor.title"), target, new EditorView(host, project), () -> backToList(target));
            }
        }
    }

    /** Applies the color file to the editor when the first LogiCraft screen opens. */
    static void loadColorsOnce() {
        if (!colorsLoaded) loadColors();
    }

    /**
     * Applies {@code <game>/logicraft/settings/colors.properties} to the editor, created with the defaults when it is
     * missing. Read when the first screen opens and when the settings open: Apply in the settings writes it, so nothing
     * needs to watch it.
     */
    static void loadColors() {
        colorsLoaded = true;
        Path file = colorsFile();
        try {
            if (!Files.isRegularFile(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, EditorColors.template(), StandardCharsets.UTF_8);
            }
            List<String> problems = EditorColors.load(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            for (int index = 0; index < Math.min(problems.size(), COLORS_PROBLEMS_LOGGED); index++) {
                LogiCraft.LOG.warn("Editor colors ({}): {}", file.getFileName(), problems.get(index));
            }
            if (problems.size() > COLORS_PROBLEMS_LOGGED) {
                LogiCraft.LOG.warn("Editor colors ({}): {} more problems", file.getFileName(), problems.size() - COLORS_PROBLEMS_LOGGED);
            }
        } catch (IOException unreadable) {
            LogiCraft.LOG.warn("Cannot read the editor colors, the ones in use stay: {}", unreadable.getMessage());
        }
    }

    /** The editor's preferences, read from {@code <game>/logicraft/editor.properties} the first time; shared by every screen. */
    static EditorPreferences preferences() {
        if (preferences == null) {
            try {
                Path file = preferencesFile();
                preferences = EditorPreferences.parse(Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "");
            } catch (IOException unreadable) {
                LogiCraft.LOG.warn("Cannot read the editor settings: {}", unreadable.getMessage());
                preferences = new EditorPreferences();
            }
        }
        return preferences;
    }

    static void savePreferences(EditorPreferences changed) {
        try {
            Path file = preferencesFile();
            Files.createDirectories(file.getParent());
            Files.writeString(file, changed.serialize(), StandardCharsets.UTF_8);
        } catch (IOException unwritable) {
            LogiCraft.LOG.warn("Cannot save the editor settings: {}", unwritable.getMessage());
        }
    }

    private static Path preferencesFile() {
        return Services.PLATFORM.gameDirectory().resolve(LogiCraft.MOD_ID).resolve("editor.properties");
    }

    /** Writes the colors applied in the settings to the color file. */
    static void saveColors(String colorFileText) {
        Path file = colorsFile();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, colorFileText, StandardCharsets.UTF_8);
        } catch (IOException unwritable) {
            LogiCraft.LOG.warn("Cannot save the editor colors: {}", unwritable.getMessage());
        }
    }

    private static Path colorsFile() {
        return Services.PLATFORM.gameDirectory().resolve(LogiCraft.MOD_ID).resolve("settings").resolve("colors.properties");
    }

    public static void receiveLiveState(EditorPayloads.LiveState payload) {
        if (!(openView(payload.target()) instanceof EditorView editor)) return;
        try {
            editor.acceptLiveSnapshot(EditorMessages.decodeLiveSnapshot(payload.bytes()));
        } catch (IOException corrupted) {
            LogiCraft.LOG.debug("Ignoring a corrupted live state: {}", corrupted.getMessage());
        }
    }

    public static void receiveFeedback(EditorPayloads.Feedback payload) {
        LogiCraftScreen screen = openScreen(payload.target());
        if (screen == null) return;
        if (payload.kind() == EditorPayloads.Feedback.CLOSE_SCREEN) {
            screen.closeWithoutTellingServer();
            return;
        }
        String argument = translatedOrSame(payload.argument());
        String message = payload.messageKey().isEmpty() ? argument : I18n.get(payload.messageKey(), argument);
        boolean error = payload.kind() != EditorPayloads.Feedback.INFORMATION && payload.kind() != EditorPayloads.Feedback.SAVED;
        switch (screen.view()) {
            case EditorView editor -> {
                if (payload.kind() == EditorPayloads.Feedback.SAVED) editor.acceptSaveResult(true, payload.circuitHash(), "");
                else if (payload.kind() == EditorPayloads.Feedback.SAVE_FAILED) editor.acceptSaveResult(false, "", message);
                else editor.showMessage(message, error);
            }
            case ProjectListView list -> list.showMessage(message, error);
            case PortSetupView setup -> setup.showMessage(message, error);
            default -> {
            }
        }
    }

    private static LogiCraftScreen openScreen(BlockPos target) {
        return ClientVersionBridge.currentScreen() instanceof LogiCraftScreen screen && screen.target().equals(target) ? screen : null;
    }

    private static ScreenView openView(BlockPos target) {
        LogiCraftScreen screen = openScreen(target);
        return screen == null ? null : screen.view();
    }

    private static void show(Component title, BlockPos target, ScreenView view, Runnable actionReplacingClose) {
        if (ClientVersionBridge.currentScreen() instanceof LogiCraftScreen previous) previous.replacedByServer();
        ClientVersionBridge.showScreen(new LogiCraftScreen(title, target, view, actionReplacingClose));
    }

    private static void backToList(BlockPos target) {
        LogiCraftScreen screen = openScreen(target);
        if (screen != null) screen.replacedByServer();
        Services.PLATFORM.sendToServer(EditorPayloads.Action.of(target, EditorPayloads.Action.SHOW_PROJECT_LIST, "", ""));
    }

    private static void closeScreen(BlockPos target) {
        LogiCraftScreen screen = openScreen(target);
        if (screen != null) screen.onClose();
    }

    private static String translatedOrSame(String keyOrText) {
        boolean looksLikeKey = keyOrText.matches("[a-z0-9_]+(\\.[a-z0-9_]+)+");
        return looksLikeKey ? I18n.get(keyOrText) : keyOrText;
    }

    private static void act(BlockPos target, int action, String first, String second) {
        Services.PLATFORM.sendToServer(EditorPayloads.Action.of(target, action, first, second));
    }

    private record ListHost(BlockPos target) implements ProjectListView.Host {
        @Override
        public String translate(String key, Object... arguments) {
            return I18n.get(key, arguments);
        }

        @Override
        public void createProject(String name) {
            act(target, EditorPayloads.Action.CREATE_PROJECT, name, "");
        }

        @Override
        public void renameProject(String id, String name) {
            act(target, EditorPayloads.Action.RENAME_PROJECT, id, name);
        }

        @Override
        public void deleteProject(String id) {
            act(target, EditorPayloads.Action.DELETE_PROJECT, id, "");
        }

        @Override
        public void openProject(String id) {
            act(target, EditorPayloads.Action.OPEN_PROJECT, id, "");
        }

        @Override
        public void close() {
            closeScreen(target);
        }
    }

    private record PortHost(BlockPos target) implements PortSetupView.Host {
        @Override
        public String translate(String key, Object... arguments) {
            return I18n.get(key, arguments);
        }

        @Override
        public void choose(String projectId, String pinName) {
            act(target, EditorPayloads.Action.LINK_PORT, projectId, pinName);
        }

        @Override
        public void close() {
            closeScreen(target);
        }
    }

    private record ProjectHost(BlockPos target, String projectId) implements EditorHost {
        @Override
        public String translate(String key, Object... arguments) {
            return I18n.get(key, arguments);
        }

        @Override
        public void saveProject(Map<String, String> files) {
            byte[] message = EditorMessages.encode(new EditorMessages.SaveProject(projectId, files));
            List<ChunkedTransfer.Part> parts;
            try {
                parts = ChunkedTransfer.split(UPLOAD_IDS.incrementAndGet(), message, ChunkedTransfer.SERVERBOUND_PART_BYTES);
            } catch (IllegalArgumentException tooLarge) {
                if (openView(target) instanceof EditorView editor) {
                    editor.acceptSaveResult(false, "", I18n.get("logicraft.project.error.too_large", editor.projectName()));
                }
                return;
            }
            for (ChunkedTransfer.Part part : parts) {
                Services.PLATFORM.sendToServer(new EditorPayloads.SavePart(target, part.transferId(), part.index(), part.count(), part.bytes()));
            }
        }

        @Override
        public void close() {
            backToList(target);
        }

        @Override
        public List<String> localCircuitFiles() {
            return CircuitLibrary.availableFiles();
        }

        @Override
        public String readLocalCircuit(String relativePath) throws IOException {
            return CircuitLibrary.readImportFile(relativePath);
        }

        @Override
        public String localCircuitFolder() {
            return CircuitLibrary.importFolderText();
        }

        @Override
        public EditorPreferences preferences() {
            return EditorClient.preferences();
        }

        @Override
        public void preferencesChanged(EditorPreferences changed) {
            savePreferences(changed);
        }

        @Override
        public void reloadColors() {
            loadColors();
        }

        @Override
        public void saveColors(String colorFileText) {
            EditorClient.saveColors(colorFileText);
        }
    }
}
