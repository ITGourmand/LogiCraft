package io.github.itgourmand.logicraft.circuit;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.platform.Services;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class CircuitLibrary {
    private CircuitLibrary() {
    }

    public static Path importFolder() throws IOException {
        Path folder = Services.PLATFORM.gameDirectory().resolve(LogiCraft.MOD_ID).resolve("circuits");
        Files.createDirectories(folder);
        return folder;
    }

    public static String importFolderText() {
        try {
            return importFolder().toAbsolutePath().toString();
        } catch (IOException unavailable) {
            return "logicraft/circuits";
        }
    }

    public static List<String> availableFiles() {
        try (Stream<Path> files = Files.list(importFolder())) {
            return files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.toLowerCase(Locale.ROOT).endsWith(".circ"))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    /** A .circ file of the folder of imports or of one of its folders, from its path there, such as "library/adder.circ". */
    public static String readImportFile(String relativePath) throws IOException {
        Path folder = importFolder().toAbsolutePath().normalize();
        Path file = folder.resolve(relativePath).normalize();
        if (!file.startsWith(folder) || file.equals(folder) || !relativePath.toLowerCase(Locale.ROOT).endsWith(".circ")) {
            throw new IOException("Only .circ files inside " + folder + " can be read");
        }
        if (!Files.isRegularFile(file)) throw new IOException("File not found: " + file);
        if (Files.size(file) > CircFileReader.MAXIMUM_FILE_LENGTH) throw new IOException("File too large: " + relativePath);
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    public static String readLegacyCircuit(MinecraftServer server, String hash) {
        if (hash == null || !hash.matches("[0-9a-f]{64}")) return "";
        Path stored = server.getWorldPath(LevelResource.DATA).resolve("logicraft-circuits").resolve(hash + ".circ");
        try {
            return Files.isRegularFile(stored) ? Files.readString(stored, StandardCharsets.UTF_8) : "";
        } catch (IOException unreadable) {
            LogiCraft.LOG.warn("Cannot read the stored circuit {}: {}", hash, unreadable.getMessage());
            return "";
        }
    }
}
