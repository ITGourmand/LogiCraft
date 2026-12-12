package io.github.itgourmand.logicraft.engine.project;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFileWriter;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.LogisimVersion;
import io.github.itgourmand.logicraft.engine.text.WholeCharacters;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class ProjectFiles {
    public static final String MAIN = "main";
    public static final String EXTENSION = ".circ";
    public static final int MAXIMUM_NAME_LENGTH = 32;
    private static final String FILE_LIBRARY = "file#";
    private static final Set<String> RESERVED_FILE_NAMES = Set.of("con", "prn", "aux", "nul",
            "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    public record Loaded(CircProject project, Map<String, String> originalXml, boolean rewritten) {
    }

    private ProjectFiles() {
    }

    public static String cleanName(String requested) {
        if (requested == null) return null;
        String cleaned = WholeCharacters.withoutHalves(requested).replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]", "").replaceAll("\\s+", " ").strip();
        if (cleaned.length() > MAXIMUM_NAME_LENGTH) cleaned = WholeCharacters.first(cleaned, MAXIMUM_NAME_LENGTH).strip();
        while (cleaned.startsWith(".")) cleaned = cleaned.substring(1).strip();
        while (cleaned.endsWith(".")) cleaned = cleaned.substring(0, cleaned.length() - 1).strip();
        if (cleaned.isEmpty()) return null;
        if (RESERVED_FILE_NAMES.contains(cleaned.toLowerCase(Locale.ROOT))) cleaned = cleaned + "_";
        return cleaned;
    }

    public static String cleanModuleName(String requested) {
        String cleaned = cleanName(requested);
        return cleaned == null || cleaned.equalsIgnoreCase(MAIN) ? null : cleaned;
    }

    public static boolean sameName(String first, String second) {
        return first.toLowerCase(Locale.ROOT).equals(second.toLowerCase(Locale.ROOT));
    }

    public static String freeName(String base, Set<String> taken) {
        Set<String> lowered = new HashSet<>();
        for (String name : taken) lowered.add(name.toLowerCase(Locale.ROOT));
        if (!lowered.contains(base.toLowerCase(Locale.ROOT))) return base;
        for (int number = 2; ; number++) {
            String suffix = " " + number;
            String stem = base.length() + suffix.length() > MAXIMUM_NAME_LENGTH ? WholeCharacters.first(base, MAXIMUM_NAME_LENGTH - suffix.length()) : base;
            String candidate = stem.strip() + suffix;
            if (!lowered.contains(candidate.toLowerCase(Locale.ROOT))) return candidate;
        }
    }

    public static Loaded assemble(Map<String, String> xmlByModule) throws CircFormatException {
        Map<String, CircProject> parsed = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map.Entry<String, String> file : xmlByModule.entrySet()) {
            try {
                parsed.put(file.getKey(), CircFileReader.read(file.getValue()));
            } catch (CircFormatException unreadable) {
                throw new CircFormatException(file.getKey() + EXTENSION + ": " + unreadable.getMessage());
            }
        }
        Set<String> taken = new HashSet<>(parsed.keySet());
        if (!parsed.containsKey(MAIN)) taken.add(MAIN);
        Map<String, Map<String, String>> moduleByFileAndCircuit = new HashMap<>();
        boolean rewritten = false;
        for (Map.Entry<String, CircProject> file : parsed.entrySet()) {
            String fileModule = file.getKey().equalsIgnoreCase(MAIN) ? MAIN : file.getKey();
            CircProject content = file.getValue();
            Map<String, String> names = new HashMap<>();
            if (content.circuits().isEmpty()) continue;
            CircCircuit first = content.mainCircuit();
            names.put(first.name(), fileModule);
            for (CircCircuit circuit : content.circuits()) {
                if (circuit == first) continue;
                String module = freeName(cleanModuleName(circuit.name()) == null ? "module" : cleanModuleName(circuit.name()), taken);
                taken.add(module);
                names.put(circuit.name(), module);
                rewritten = true;
            }
            moduleByFileAndCircuit.put(file.getKey().toLowerCase(Locale.ROOT), names);
        }

        List<CircCircuit> circuits = new ArrayList<>();
        Map<String, String> originalXml = new LinkedHashMap<>();
        LogisimVersion version = LogisimVersion.parse(CircFileWriter.WRITTEN_LOGISIM_VERSION);
        Map<String, String> options = Map.of();
        for (Map.Entry<String, CircProject> file : parsed.entrySet()) {
            CircProject content = file.getValue();
            Map<String, String> names = moduleByFileAndCircuit.getOrDefault(file.getKey().toLowerCase(Locale.ROOT), Map.of());
            for (CircCircuit circuit : content.circuits()) {
                String module = names.get(circuit.name());
                List<CircComponent> components = new ArrayList<>();
                for (CircComponent component : circuit.components()) components.add(toModuleReference(component, names, moduleByFileAndCircuit));
                CircCircuit renamed = new CircCircuit(module, List.copyOf(components), circuit.wires(), circuit.customAppearance());
                if (module.equals(MAIN)) {
                    circuits.add(0, renamed);
                    version = content.sourceVersion();
                    options = content.options();
                } else {
                    circuits.add(renamed);
                }
            }
            // Later saves rewrite this text, so the circuit's appearance and its file's options survive.
            String fileXml = xmlByModule.get(file.getKey());
            CircCircuit only = content.circuits().size() == 1 ? content.circuits().get(0) : null;
            if (only != null && only.name().equals(names.get(only.name())) && only.name().equals(content.mainCircuitName())) {
                originalXml.put(only.name(), fileXml);
                continue;
            }
            for (CircCircuit circuit : content.circuits()) {
                String module = names.get(circuit.name());
                boolean textHoldsMoreThanTheCircuit = module.equals(MAIN) || circuit.customAppearance() != null;
                if (textHoldsMoreThanTheCircuit) originalXml.putIfAbsent(module, CircFileWriter.keepOnlyCircuit(fileXml, circuit.name(), module));
            }
        }
        if (circuits.isEmpty() || !circuits.get(0).name().equals(MAIN)) circuits.add(0, emptyCircuit(MAIN));
        return new Loaded(new CircProject(version, List.copyOf(circuits), MAIN, options), Map.copyOf(originalXml), rewritten);
    }

    private static CircComponent toModuleReference(CircComponent component, Map<String, String> sameFileNames,
                                                   Map<String, Map<String, String>> moduleByFileAndCircuit) {
        if (component.isLocalSubcircuit()) {
            String module = sameFileNames.get(component.name());
            return module == null ? component : new CircComponent(null, module, component.location(), component.attributes());
        }
        String descriptor = component.libraryDescriptor();
        if (!descriptor.startsWith(FILE_LIBRARY)) return component;
        String path = descriptor.substring(FILE_LIBRARY.length()).replace('\\', '/');
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        if (fileName.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) fileName = fileName.substring(0, fileName.length() - EXTENSION.length());
        Map<String, String> names = moduleByFileAndCircuit.get(fileName.toLowerCase(Locale.ROOT));
        if (names == null || !names.containsKey(component.name())) return component;
        return new CircComponent(null, names.get(component.name()), component.location(), component.attributes());
    }

    public static String hash(Map<String, String> xmlByModule) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            List<String> names = new ArrayList<>(xmlByModule.keySet());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            for (String name : names) {
                digest.update(name.toLowerCase(Locale.ROOT).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(xmlByModule.get(name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static CircCircuit emptyCircuit(String name) {
        return new CircCircuit(name, List.of(), List.of(), null);
    }

    public static Map<String, String> write(CircProject project, Map<String, String> originalXml) throws CircFormatException {
        Set<String> modules = new HashSet<>();
        for (CircCircuit circuit : project.circuits()) modules.add(circuit.name());
        Map<String, String> files = new LinkedHashMap<>();
        for (CircCircuit circuit : project.circuits()) {
            List<CircComponent> components = new ArrayList<>();
            for (CircComponent component : circuit.components()) {
                boolean usesModule = component.isLocalSubcircuit() && modules.contains(component.name()) && !component.name().equals(circuit.name());
                components.add(usesModule
                        ? new CircComponent(FILE_LIBRARY + component.name() + EXTENSION, component.name(), component.location(), component.attributes())
                        : component);
            }
            CircCircuit written = new CircCircuit(circuit.name(), List.copyOf(components), circuit.wires(), circuit.customAppearance());
            String original = originalXml.get(circuit.name());
            files.put(circuit.name(), original != null ? CircFileWriter.replaceCircuit(original, written) : CircFileWriter.writeNewProject(written));
        }
        return files;
    }

    public static Map<String, Set<String>> dependencies(CircProject project) {
        Set<String> modules = new HashSet<>();
        for (CircCircuit circuit : project.circuits()) modules.add(circuit.name());
        Map<String, Set<String>> uses = new LinkedHashMap<>();
        for (CircCircuit circuit : project.circuits()) {
            Set<String> used = new LinkedHashSet<>();
            for (CircComponent component : circuit.components()) {
                if (component.isLocalSubcircuit() && modules.contains(component.name())) used.add(component.name());
            }
            uses.put(circuit.name(), used);
        }
        return uses;
    }

    public static boolean wouldLoop(Map<String, Set<String>> dependencies, String host, String used) {
        if (host.equals(used)) return true;
        Deque<String> pending = new ArrayDeque<>(List.of(used));
        Set<String> seen = new HashSet<>();
        while (!pending.isEmpty()) {
            String module = pending.pop();
            if (!seen.add(module)) continue;
            for (String inner : dependencies.getOrDefault(module, Set.of())) {
                if (inner.equals(host)) return true;
                pending.push(inner);
            }
        }
        return false;
    }

    public static String findLoop(Map<String, Set<String>> dependencies) {
        for (Map.Entry<String, Set<String>> module : dependencies.entrySet()) {
            for (String used : module.getValue()) {
                if (wouldLoop(dependencies, module.getKey(), used)) return module.getKey();
            }
        }
        return null;
    }

    public static Set<String> usersOf(Map<String, Set<String>> dependencies, String module) {
        Set<String> users = new LinkedHashSet<>();
        for (Map.Entry<String, Set<String>> entry : dependencies.entrySet()) {
            if (entry.getValue().contains(module)) users.add(entry.getKey());
        }
        return users;
    }
}
