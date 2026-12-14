package io.github.itgourmand.logicraft.engine.project;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;

import java.io.IOException;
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

/**
 * A .circ file to import, with every file it uses as a library. A subcircuit kept in another file, as a LogiCraft
 * module or a Logisim library, is a "file#" library: without that file, its block has no ports. Each library is read
 * through the folder of the file that names it, and keyed by its file name, which is how {@link ProjectFiles#assemble}
 * matches a library with its module.
 */
public final class CircuitFileImport {
    public static final int MAXIMUM_FILES = 256;
    private static final String FILE_LIBRARY = "file#";

    @FunctionalInterface
    public interface FileSource {
        /** The text of a file, from a path relative to the folder of imports, with "/" between folders. */
        String read(String relativePath) throws IOException;
    }

    private record Found(String path, String xml) {
    }

    private CircuitFileImport() {
    }

    /** The file under {@link ProjectFiles#MAIN} and each library it needs, directly or through another, under its file name. */
    public static Map<String, String> withLibraries(String rootPath, FileSource source) throws IOException, CircFormatException {
        String root = normalized(rootPath);
        if (root == null) throw new IOException("Not a file of the import folder: " + rootPath);
        Map<String, String> xmlByModule = new LinkedHashMap<>();
        Map<String, String> pathByModule = new HashMap<>();
        Set<String> visitedPaths = new HashSet<>();
        Deque<Found> pending = new ArrayDeque<>();
        String rootXml = source.read(root);
        xmlByModule.put(ProjectFiles.MAIN, rootXml);
        pathByModule.put(ProjectFiles.MAIN, root);
        visitedPaths.add(root);
        pending.add(new Found(root, rootXml));
        while (!pending.isEmpty()) {
            Found file = pending.removeFirst();
            for (String libraryPath : libraryPaths(file)) {
                Found library = readLibrary(file.path(), libraryPath, source);
                if (!visitedPaths.add(library.path())) continue;
                String module = stem(library.path());
                if (!module.equals(ProjectFiles.cleanName(module))) {
                    throw new CircFormatException(library.path() + ": the name of this file cannot be the name of a module; rename it");
                }
                String moduleKey = module.toLowerCase(Locale.ROOT);
                if (moduleKey.equals(ProjectFiles.MAIN) || pathByModule.containsKey(moduleKey)) {
                    String other = moduleKey.equals(ProjectFiles.MAIN) ? root : pathByModule.get(moduleKey);
                    throw new CircFormatException("Two files of the import are named " + module + ProjectFiles.EXTENSION + ": "
                            + other + " and " + library.path() + "; rename one of them");
                }
                if (xmlByModule.size() >= MAXIMUM_FILES) throw new CircFormatException("More than " + MAXIMUM_FILES + " library files");
                xmlByModule.put(module, library.xml());
                pathByModule.put(moduleKey, library.path());
                pending.add(library);
            }
        }
        return xmlByModule;
    }

    private static Set<String> libraryPaths(Found file) throws CircFormatException {
        CircProject project;
        try {
            project = CircFileReader.read(file.xml());
        } catch (CircFormatException unreadable) {
            throw new CircFormatException(file.path() + ": " + unreadable.getMessage());
        }
        Set<String> paths = new LinkedHashSet<>();
        for (CircCircuit circuit : project.circuits()) {
            for (CircComponent component : circuit.components()) {
                String descriptor = component.libraryDescriptor();
                if (descriptor != null && descriptor.startsWith(FILE_LIBRARY)) paths.add(descriptor.substring(FILE_LIBRARY.length()).replace('\\', '/'));
            }
        }
        return paths;
    }

    /**
     * Logisim writes where a library is from the file that uses it. A path that leaves the folder of imports, or that
     * names another computer's folders, is looked for by its name alone: next to that file, then in the folder itself.
     */
    private static Found readLibrary(String usedBy, String libraryPath, FileSource source) throws IOException {
        String name = libraryPath.substring(libraryPath.lastIndexOf('/') + 1);
        String folder = usedBy.contains("/") ? usedBy.substring(0, usedBy.lastIndexOf('/') + 1) : "";
        List<String> candidates = new ArrayList<>();
        boolean absolute = libraryPath.startsWith("/") || libraryPath.matches("^[A-Za-z]:.*");
        if (!absolute) addIfInside(candidates, folder + libraryPath);
        addIfInside(candidates, folder + name);
        addIfInside(candidates, name);
        for (String candidate : candidates) {
            try {
                return new Found(candidate, source.read(candidate));
            } catch (IOException notThere) {
                // The next place to look, if any.
            }
        }
        throw new IOException(name + ", used by " + usedBy + ", is not in the folder of imports");
    }

    private static void addIfInside(List<String> candidates, String path) {
        String clean = normalized(path);
        if (clean != null && clean.toLowerCase(Locale.ROOT).endsWith(ProjectFiles.EXTENSION) && !candidates.contains(clean)) candidates.add(clean);
    }

    /** The path without "." and ".." steps, or null when it leaves the folder of imports. */
    static String normalized(String path) {
        List<String> steps = new ArrayList<>();
        for (String step : path.replace('\\', '/').split("/")) {
            if (step.isEmpty() || step.equals(".")) continue;
            if (step.equals("..")) {
                if (steps.isEmpty()) return null;
                steps.remove(steps.size() - 1);
            } else {
                steps.add(step);
            }
        }
        return steps.isEmpty() ? null : String.join("/", steps);
    }

    private static String stem(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.substring(0, name.length() - ProjectFiles.EXTENSION.length());
    }
}
