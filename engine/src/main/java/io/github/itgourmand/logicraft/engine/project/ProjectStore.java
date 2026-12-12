package io.github.itgourmand.logicraft.engine.project;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFileWriter;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

public final class ProjectStore {
    public static final String PROPERTIES = "project.properties";
    public static final int MAXIMUM_CLOCK_TICKS = 1000;
    public static final int MAXIMUM_MODULES = 128;

    public record Project(UUID id, String name, Path folder, int clockTicks) {
    }

    public static final class ProjectException extends Exception {
        private final String messageKey;
        private final String argument;

        public ProjectException(String messageKey, String argument) {
            super(messageKey + (argument.isEmpty() ? "" : ": " + argument));
            this.messageKey = messageKey;
            this.argument = argument;
        }

        public String messageKey() {
            return messageKey;
        }

        public String argument() {
            return argument;
        }
    }

    private final Path root;
    private final Map<UUID, Project> projects = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> knownModules = new java.util.HashMap<>();
    private boolean scanned;
    private boolean healthy = true;

    public ProjectStore(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public synchronized List<Project> projects() {
        scanIfNeeded();
        List<Project> sorted = new ArrayList<>(projects.values());
        sorted.sort(Comparator.comparing(project -> project.name().toLowerCase(Locale.ROOT)));
        return sorted;
    }

    public synchronized Optional<Project> find(UUID id) {
        scanIfNeeded();
        return Optional.ofNullable(projects.get(id));
    }

    public synchronized boolean healthy() {
        scanIfNeeded();
        return healthy;
    }

    public synchronized void rescan() {
        scanned = false;
        scanIfNeeded();
    }

    public synchronized Project create(String requestedName) throws ProjectException {
        return create(requestedName, Map.of(ProjectFiles.MAIN, CircFileWriter.writeNewProject(ProjectFiles.emptyCircuit(ProjectFiles.MAIN))));
    }

    public synchronized Project create(String requestedName, Map<String, String> modules) throws ProjectException {
        scanIfNeeded();
        String name = availableName(requestedName, null);
        Project project = new Project(UUID.randomUUID(), name, folderNamed(name), 1);
        try {
            Files.createDirectories(root);
            Files.createDirectory(project.folder());
        } catch (IOException failure) {
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        }
        try {
            writeProperties(project);
            projects.put(project.id(), project);
            writeModules(project.id(), modules);
            return project;
        } catch (IOException failure) {
            discardHalfCreated(project);
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        } catch (ProjectException refused) {
            discardHalfCreated(project);
            throw refused;
        }
    }

    // The folder was created empty a moment ago, so everything in it is this project's own.
    private void discardHalfCreated(Project project) {
        projects.remove(project.id());
        knownModules.remove(project.id());
        try (Stream<Path> files = Files.walk(project.folder())) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException leftBehind) {
            // The next scan shows what is left as a project without circuits, which the player can delete.
        }
    }

    // A server whose system language is not set to UTF-8 cannot name a folder with accents or other alphabets.
    private Path folderNamed(String name) throws ProjectException {
        try {
            return root.resolve(name);
        } catch (InvalidPathException unusable) {
            throw new ProjectException("logicraft.project.error.bad_name", name);
        }
    }

    public synchronized Project rename(UUID id, String requestedName) throws ProjectException {
        Project project = existing(id);
        String name = availableName(requestedName, id);
        if (name.equals(project.name())) return project;
        Path target = folderNamed(name);
        try {
            if (ProjectFiles.sameName(name, project.name())) {
                Path step = root.resolve(project.name() + ".renaming-" + UUID.randomUUID());
                Files.move(project.folder(), step);
                Files.move(step, target);
            } else {
                Files.move(project.folder(), target);
            }
        } catch (IOException failure) {
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        }
        Project renamed = new Project(id, name, target, project.clockTicks());
        projects.put(id, renamed);
        return renamed;
    }

    public synchronized void delete(UUID id) throws ProjectException {
        Project project = existing(id);
        Path folder = project.folder().toAbsolutePath().normalize();
        if (!root.equals(folder.getParent()) || !Files.isRegularFile(folder.resolve(PROPERTIES))) {
            throw new ProjectException("logicraft.project.error.io", "refusing to delete " + folder);
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException failure) {
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        }
        projects.remove(id);
        knownModules.remove(id);
    }

    public synchronized Project setClockTicks(UUID id, int ticks) throws ProjectException {
        Project project = existing(id);
        Project changed = new Project(id, project.name(), project.folder(), Math.max(0, Math.min(MAXIMUM_CLOCK_TICKS, ticks)));
        try {
            writeProperties(changed);
        } catch (IOException failure) {
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        }
        projects.put(id, changed);
        return changed;
    }

    public synchronized Map<String, String> readModules(UUID id) throws ProjectException {
        Project project = existing(id);
        Map<String, String> modules = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(project.folder(), "*" + ProjectFiles.EXTENSION)) {
            for (Path file : files) {
                if (!Files.isRegularFile(file)) continue;
                if (modules.size() >= MAXIMUM_MODULES) throw new ProjectException("logicraft.project.error.too_many_modules", String.valueOf(MAXIMUM_MODULES));
                if (Files.size(file) > CircFileReader.MAXIMUM_FILE_LENGTH) {
                    throw new ProjectException("logicraft.project.error.too_large", file.getFileName().toString());
                }
                modules.put(moduleName(file), Files.readString(file, StandardCharsets.UTF_8));
            }
        } catch (IOException failure) {
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        }
        Set<String> known = new HashSet<>();
        for (String module : modules.keySet()) known.add(module.toLowerCase(Locale.ROOT));
        knownModules.put(id, known);
        return new LinkedHashMap<>(modules);
    }

    public synchronized void writeModules(UUID id, Map<String, String> modules) throws ProjectException {
        Project project = existing(id);
        if (modules.size() > MAXIMUM_MODULES) throw new ProjectException("logicraft.project.error.too_many_modules", String.valueOf(MAXIMUM_MODULES));
        Set<String> kept = new HashSet<>();
        try {
            Map<String, List<Path>> existingByName = new java.util.HashMap<>();
            try (DirectoryStream<Path> files = Files.newDirectoryStream(project.folder(), "*" + ProjectFiles.EXTENSION)) {
                for (Path file : files) existingByName.computeIfAbsent(moduleName(file).toLowerCase(Locale.ROOT), ignored -> new ArrayList<>()).add(file);
            }
            for (Map.Entry<String, String> module : modules.entrySet()) {
                String name = module.getKey().equals(ProjectFiles.MAIN) ? ProjectFiles.MAIN : ProjectFiles.cleanModuleName(module.getKey());
                if (name == null || !name.equals(module.getKey())) throw new ProjectException("logicraft.project.error.bad_name", module.getKey());
                kept.add(name.toLowerCase(Locale.ROOT));
                Path file = project.folder().resolve(name + ProjectFiles.EXTENSION);
                for (Path other : existingByName.getOrDefault(name.toLowerCase(Locale.ROOT), List.of())) {
                    if (!other.getFileName().toString().equals(file.getFileName().toString())) Files.deleteIfExists(other);
                }
                if (Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).equals(module.getValue())) continue;
                Path temporary = project.folder().resolve("." + name + ".writing");
                Files.writeString(temporary, module.getValue(), StandardCharsets.UTF_8);
                try {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException notAtomic) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            Set<String> previously = knownModules.getOrDefault(id, Set.of());
            try (DirectoryStream<Path> files = Files.newDirectoryStream(project.folder(), "*" + ProjectFiles.EXTENSION)) {
                for (Path file : files) {
                    String module = moduleName(file).toLowerCase(Locale.ROOT);
                    if (!kept.contains(module) && previously.contains(module)) Files.deleteIfExists(file);
                }
            }
            knownModules.put(id, kept);
        } catch (IOException failure) {
            throw new ProjectException("logicraft.project.error.io", String.valueOf(failure.getMessage()));
        } catch (InvalidPathException unusable) {
            throw new ProjectException("logicraft.project.error.bad_name", String.valueOf(unusable.getInput()));
        }
    }

    private Project existing(UUID id) throws ProjectException {
        scanIfNeeded();
        Project project = projects.get(id);
        if (project != null && !Files.isDirectory(project.folder())) {
            projects.remove(id);
            knownModules.remove(id);
            project = null;
        }
        if (project == null) throw new ProjectException("logicraft.project.error.missing", "");
        return project;
    }

    private String availableName(String requested, UUID renaming) throws ProjectException {
        String name = ProjectFiles.cleanName(requested);
        if (name == null) throw new ProjectException("logicraft.project.error.bad_name", requested == null ? "" : requested);
        for (Project other : projects.values()) {
            if (!other.id().equals(renaming) && ProjectFiles.sameName(other.name(), name)) {
                throw new ProjectException("logicraft.project.error.name_taken", name);
            }
        }
        boolean ownFolder = renaming != null && ProjectFiles.sameName(name, projects.get(renaming).name());
        if (Files.exists(folderNamed(name)) && !ownFolder) throw new ProjectException("logicraft.project.error.name_taken", name);
        return name;
    }

    private static String moduleName(Path file) {
        String fileName = file.getFileName().toString();
        String stem = fileName.substring(0, fileName.length() - ProjectFiles.EXTENSION.length());
        return stem.equalsIgnoreCase(ProjectFiles.MAIN) ? ProjectFiles.MAIN : stem;
    }

    private void scanIfNeeded() {
        if (scanned) return;
        scanned = true;
        if (!Files.exists(root)) {
            projects.clear();
            healthy = true;
            return;
        }
        List<Path> folders = new ArrayList<>();
        try (DirectoryStream<Path> children = Files.newDirectoryStream(root)) {
            for (Path child : children) if (Files.isDirectory(child) && !child.getFileName().toString().startsWith(".")) folders.add(child);
        } catch (IOException unreadable) {
            healthy = false;
            return;
        }
        healthy = true;
        folders.sort(Comparator.comparing(Path::toString));
        Map<Path, Project> previousByFolder = new java.util.HashMap<>();
        for (Project previous : projects.values()) previousByFolder.put(previous.folder(), previous);
        Map<UUID, Project> found = new LinkedHashMap<>();
        for (Path folder : folders) {
            try {
                Project project = readProject(folder);
                if (project == null) continue;
                if (found.containsKey(project.id())) {
                    project = new Project(UUID.randomUUID(), project.name(), folder, project.clockTicks());
                    writeProperties(project);
                }
                found.put(project.id(), project);
            } catch (IOException | RuntimeException unreadable) {
                Project previous = previousByFolder.get(folder);
                if (previous != null) found.putIfAbsent(previous.id(), previous);
                // Which project this folder holds is unknown: nothing may be taken for deleted until it reads again.
                else healthy = false;
            }
        }
        projects.clear();
        projects.putAll(found);
        knownModules.keySet().retainAll(found.keySet());
    }

    private Project readProject(Path folder) throws IOException {
        Path propertiesFile = folder.resolve(PROPERTIES);
        String name = folder.getFileName().toString();
        if (!name.equals(ProjectFiles.cleanName(name))) return null;
        if (!Files.isRegularFile(propertiesFile)) {
            boolean holdsCircuits;
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + ProjectFiles.EXTENSION)) {
                holdsCircuits = files.iterator().hasNext();
            }
            if (!holdsCircuits) return null;
            Project adopted = new Project(UUID.randomUUID(), name, folder, 1);
            writeProperties(adopted);
            return adopted;
        }
        Properties properties = new Properties();
        properties.load(new StringReader(Files.readString(propertiesFile, StandardCharsets.UTF_8)));
        UUID id;
        try {
            id = UUID.fromString(properties.getProperty("id", ""));
        } catch (IllegalArgumentException missing) {
            id = UUID.randomUUID();
        }
        int clock;
        try {
            clock = Math.max(0, Math.min(MAXIMUM_CLOCK_TICKS, Integer.parseInt(properties.getProperty("clock", "1").trim())));
        } catch (NumberFormatException unreadable) {
            clock = 1;
        }
        Project project = new Project(id, name, folder, clock);
        if (!properties.getProperty("id", "").equals(id.toString())) writeProperties(project);
        return project;
    }

    private static void writeProperties(Project project) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("id", project.id().toString());
        properties.setProperty("clock", String.valueOf(project.clockTicks()));
        StringWriter text = new StringWriter();
        properties.store(text, "LogiCraft project: the id links the ports of the world to this folder; keep it when copying");
        Files.writeString(project.folder().resolve(PROPERTIES), text.toString(), StandardCharsets.UTF_8);
    }
}
