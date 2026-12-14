package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircFileWriter;
import io.github.itgourmand.logicraft.engine.circ.LogisimVersion;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class ProjectModel {
    public static final String MAIN = ProjectFiles.MAIN;

    private final Map<String, CircuitDocument> documents = new LinkedHashMap<>();
    private final Map<String, String> originalXml = new HashMap<>();
    private final LogisimVersion version;
    private final Map<String, String> options;
    private long structureVersion;
    private long savedStructureVersion;

    private ProjectModel(CircProject project, Map<String, String> originalXml) {
        this.version = project.sourceVersion();
        this.options = project.options();
        this.originalXml.putAll(originalXml);
        List<String> modules = new ArrayList<>();
        for (CircCircuit circuit : project.circuits()) if (!circuit.name().equals(MAIN)) modules.add(circuit.name());
        modules.sort(String.CASE_INSENSITIVE_ORDER);
        modules.add(0, MAIN);
        for (String module : modules) {
            CircuitDocument document = CircuitDocument.forModule(project, module);
            document.markSaved();
            documents.put(module, document);
        }
    }

    public static ProjectModel open(Map<String, String> files) throws CircFormatException {
        if (files.isEmpty()) return empty();
        ProjectFiles.Loaded loaded = ProjectFiles.assemble(files);
        ProjectModel model = new ProjectModel(loaded.project(), loaded.originalXml());
        if (loaded.rewritten()) model.structureVersion++;
        return model;
    }

    public static ProjectModel empty() {
        CircProject blank = new CircProject(LogisimVersion.parse(CircFileWriter.WRITTEN_LOGISIM_VERSION),
                List.of(ProjectFiles.emptyCircuit(MAIN)), MAIN, Map.of());
        return new ProjectModel(blank, Map.of());
    }

    public List<String> modules() {
        return List.copyOf(documents.keySet());
    }

    public boolean has(String module) {
        return documents.containsKey(module);
    }

    public CircuitDocument document(String module) {
        CircuitDocument document = documents.get(module);
        if (document == null) throw new IllegalArgumentException("No module " + module);
        return document;
    }

    public CircProject assembled() {
        List<CircCircuit> circuits = new ArrayList<>();
        for (CircuitDocument document : documents.values()) circuits.add(document.circuit());
        return new CircProject(version, List.copyOf(circuits), MAIN, options);
    }

    public void refresh(String module) {
        document(module).useContext(assembled());
    }

    public Map<String, Set<String>> dependencies() {
        return ProjectFiles.dependencies(assembled());
    }

    public boolean canPlace(String host, String module) {
        if (module.equals(MAIN) || !has(module) || !has(host)) return false;
        return !ProjectFiles.wouldLoop(dependencies(), host, module);
    }

    public Set<String> usersOf(String module) {
        return ProjectFiles.usersOf(dependencies(), module);
    }

    public static CircComponent instanceOf(String module, GridPoint location) {
        return new CircComponent(null, module, location, Map.of("facing", "east"));
    }

    public String createModule(String requested) {
        String clean = ProjectFiles.cleanModuleName(requested);
        String name = ProjectFiles.freeName(clean == null ? "module" : clean, documents.keySet());
        CircProject context = assembled();
        documents.put(name, CircuitDocument.forModule(withCircuit(context, ProjectFiles.emptyCircuit(name)), name));
        sortModules();
        structureVersion++;
        return name;
    }

    public String renameModule(String module, String requested) {
        if (module.equals(MAIN) || !has(module)) return null;
        String clean = ProjectFiles.cleanModuleName(requested);
        if (clean == null) return null;
        if (clean.equals(module)) return module;
        for (String other : documents.keySet()) {
            if (!other.equals(module) && ProjectFiles.sameName(other, clean)) return null;
        }
        for (Map.Entry<String, CircuitDocument> entry : documents.entrySet()) {
            if (!entry.getKey().equals(module)) entry.getValue().renameSubcircuit(module, clean);
        }
        CircuitDocument document = documents.remove(module);
        document.renameCircuit(clean);
        documents.put(clean, document);
        String original = originalXml.remove(module);
        if (original != null) {
            try {
                originalXml.put(clean, CircFileWriter.keepOnlyCircuit(original, module, clean));
            } catch (CircFormatException unusable) {
                originalXml.remove(clean);
            }
        }
        sortModules();
        structureVersion++;
        for (String other : documents.keySet()) refresh(other);
        return clean;
    }

    public boolean deleteModule(String module) {
        if (module.equals(MAIN) || !has(module) || !usersOf(module).isEmpty()) return false;
        documents.remove(module);
        for (CircuitDocument document : documents.values()) document.forgetSubcircuit(module);
        originalXml.remove(module);
        structureVersion++;
        return true;
    }

    public List<String> importFile(String fileStem, String xml) throws CircFormatException {
        return importFiles(fileStem, Map.of(ProjectFiles.MAIN, xml));
    }

    /**
     * Adds the circuits of a file as modules: its main circuit under the file's name, then its other circuits and the
     * library files it uses, as {@link io.github.itgourmand.logicraft.engine.project.CircuitFileImport} gathers them.
     *
     * @return the names of the new modules, the file's main circuit first; empty when the file holds no circuit
     */
    public List<String> importFiles(String fileStem, Map<String, String> xmlByModule) throws CircFormatException {
        if (CircFileReader.read(xmlByModule.get(ProjectFiles.MAIN)).circuits().isEmpty()) return List.of();
        ProjectFiles.Loaded imported = ProjectFiles.assemble(xmlByModule);
        Map<String, String> names = new LinkedHashMap<>();
        Set<String> taken = new java.util.HashSet<>(documents.keySet());
        for (CircCircuit circuit : imported.project().circuits()) {
            String base = circuit.name().equals(ProjectFiles.MAIN) ? ProjectFiles.cleanModuleName(fileStem) : circuit.name();
            String name = ProjectFiles.freeName(base == null ? "module" : base, taken);
            taken.add(name);
            names.put(circuit.name(), name);
        }
        CircProject context = assembled();
        List<CircCircuit> added = new ArrayList<>();
        for (CircCircuit circuit : imported.project().circuits()) {
            List<CircComponent> components = new ArrayList<>();
            for (CircComponent component : circuit.components()) {
                String target = component.isLocalSubcircuit() ? names.get(component.name()) : null;
                components.add(target == null ? component : new CircComponent(null, target, component.location(), component.attributes()));
            }
            CircCircuit renamed = new CircCircuit(names.get(circuit.name()), List.copyOf(components), circuit.wires(), circuit.customAppearance());
            added.add(renamed);
            context = withCircuit(context, renamed);
            String original = imported.originalXml().get(circuit.name());
            if (circuit.customAppearance() != null && original != null) {
                originalXml.put(renamed.name(), CircFileWriter.keepOnlyCircuit(original, circuit.name(), renamed.name()));
            }
        }
        for (CircCircuit circuit : added) documents.put(circuit.name(), CircuitDocument.forModule(context, circuit.name()));
        sortModules();
        structureVersion++;
        List<String> result = new ArrayList<>();
        for (CircCircuit circuit : added) result.add(circuit.name());
        return result;
    }

    private static CircProject withCircuit(CircProject project, CircCircuit circuit) {
        List<CircCircuit> circuits = new ArrayList<>();
        for (CircCircuit existing : project.circuits()) if (!existing.name().equals(circuit.name())) circuits.add(existing);
        circuits.add(circuit);
        return new CircProject(project.sourceVersion(), List.copyOf(circuits), project.mainCircuitName(), project.options());
    }

    private void sortModules() {
        Map<String, CircuitDocument> sorted = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        sorted.putAll(documents);
        CircuitDocument main = sorted.remove(MAIN);
        documents.clear();
        documents.put(MAIN, main);
        documents.putAll(sorted);
    }

    public long version() {
        long sum = structureVersion;
        for (CircuitDocument document : documents.values()) sum += document.revision();
        return sum;
    }

    public boolean isModified() {
        if (structureVersion != savedStructureVersion) return true;
        for (CircuitDocument document : documents.values()) if (document.isModified()) return true;
        return false;
    }

    public void markSaved() {
        savedStructureVersion = structureVersion;
        for (CircuitDocument document : documents.values()) document.markSaved();
    }

    public void markUnsaved() {
        structureVersion++;
    }

    public Map<String, String> toFiles() throws CircFormatException {
        Map<String, String> files = ProjectFiles.write(assembled(), originalXml);
        return files;
    }
}
