package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import io.github.itgourmand.logicraft.engine.project.ProjectStore;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import io.github.itgourmand.logicraft.engine.simulation.CircuitSimulation;
import io.github.itgourmand.logicraft.engine.value.LogicValue;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ProjectModelTest {
    public static ProjectModel adderProject() {
        ProjectModel model = ProjectModel.empty();
        String adder = model.createModule("adder");
        CircuitDocument half = CircuitDocumentTest.halfAdder();
        model.document(adder).apply(half.components(), half.wires());
        model.refresh(ProjectModel.MAIN);
        CircuitDocument main = model.document(ProjectModel.MAIN);
        CircComponent instance = ProjectModel.instanceOf(adder, new GridPoint(300, 200));
        List<CircComponent> components = new ArrayList<>(main.components());
        components.add(instance);
        main.apply(components, main.wires());
        List<GridPoint> ports = new ArrayList<>(main.portsOf(instance));
        int west = ports.stream().mapToInt(GridPoint::x).min().orElseThrow();
        int east = ports.stream().mapToInt(GridPoint::x).max().orElseThrow();
        ports.sort(Comparator.comparingInt(GridPoint::y));
        List<GridPoint> inputs = ports.stream().filter(port -> port.x() == west).toList();
        List<GridPoint> outputs = ports.stream().filter(port -> port.x() == east).toList();
        main.addComponent(ComponentPalette.INPUT_PIN, inputs.get(0), Map.of("width", "1", "label", "X"));
        main.addComponent(ComponentPalette.INPUT_PIN, inputs.get(1), Map.of("width", "1", "label", "Y"));
        main.addComponent(ComponentPalette.OUTPUT_PIN, outputs.get(0), Map.of("width", "1", "label", "SUM"));
        main.addComponent(ComponentPalette.OUTPUT_PIN, outputs.get(1), Map.of("width", "1", "label", "CARRY"));
        return model;
    }

    static void assertAdds(CircuitDefinition definition) {
        CircuitSimulation simulation = definition.newSimulation();
        for (int first = 0; first <= 1; first++) {
            for (int second = 0; second <= 1; second++) {
                simulation.setInput(definition.findPin("X").orElseThrow(), LogicValue.known(1, first));
                simulation.setInput(definition.findPin("Y").orElseThrow(), LogicValue.known(1, second));
                assertEquals(CircuitSimulation.PropagationOutcome.STABLE, simulation.propagate());
                assertEquals(LogicValue.known(1, first ^ second), simulation.readPin(definition.findPin("SUM").orElseThrow()));
                assertEquals(LogicValue.known(1, first & second), simulation.readPin(definition.findPin("CARRY").orElseThrow()));
            }
        }
    }

    @Test
    void aModulePlacedInMainRunsAndSurvivesItsFiles() throws Exception {
        ProjectModel model = adderProject();
        assertAdds(CircuitDefinition.fromProject(model.assembled(), ProjectModel.MAIN));
        Map<String, String> files = model.toFiles();
        assertEquals(List.of("main", "adder"), List.copyOf(files.keySet()));
        assertTrue(files.get("main").contains("desc=\"file#adder.circ\""), "main refers to the module's file");
        ProjectModel reopened = ProjectModel.open(files);
        assertEquals(List.of("main", "adder"), reopened.modules());
        assertTrue(!reopened.isModified());
        assertAdds(CircuitDefinition.fromProject(reopened.assembled(), ProjectModel.MAIN));
        assertEquals(files, reopened.toFiles());
    }

    @Test
    void modulesNeverContainThemselves() {
        ProjectModel model = adderProject();
        assertTrue(!model.canPlace("adder", "adder"));
        assertTrue(!model.canPlace("adder", ProjectModel.MAIN), "main is the top, never a module");
        String inner = model.createModule("inner");
        assertTrue(model.canPlace("adder", inner));
        CircuitDocument adder = model.document("adder");
        List<CircComponent> components = new ArrayList<>(adder.components());
        components.add(ProjectModel.instanceOf(inner, new GridPoint(500, 500)));
        adder.apply(components, adder.wires());
        assertTrue(!model.canPlace(inner, "adder"), "inner is inside adder, so adder cannot go inside inner");
        assertEquals(java.util.Set.of(ProjectModel.MAIN), model.usersOf("adder"));
        assertTrue(ProjectFiles.findLoop(model.dependencies()) == null);
    }

    @Test
    void renamingAModuleRenamesItsPlacementsAndDeletingNeedsItUnused() throws Exception {
        ProjectModel model = adderProject();
        model.markSaved();
        assertEquals(null, model.renameModule("adder", "main"));
        assertEquals("plus", model.renameModule("adder", "plus"));
        assertTrue(model.isModified());
        assertTrue(model.document(ProjectModel.MAIN).components().stream().anyMatch(component -> component.name().equals("plus")));
        assertAdds(CircuitDefinition.fromProject(model.assembled(), ProjectModel.MAIN));
        assertTrue(!model.deleteModule("plus"), "still placed in main");
        String spare = model.createModule("spare");
        assertTrue(model.deleteModule(spare));
        assertEquals(List.of("main", "plus"), model.modules());
        assertTrue(model.toFiles().get("main").contains("file#plus.circ"));

        CircuitDocument main = model.document(ProjectModel.MAIN);
        while (main.canUndo()) main.undo();
        assertTrue(main.components().stream().filter(CircComponent::isLocalSubcircuit).allMatch(component -> component.name().equals("plus")),
                "undoing never brings back the old name of a renamed module");

        String extra = model.createModule("extra");
        model.document(ProjectModel.MAIN).add(ProjectModel.instanceOf(extra, new GridPoint(400, 400)));
        model.document(ProjectModel.MAIN).undo();
        assertTrue(model.deleteModule(extra));
        assertTrue(!model.document(ProjectModel.MAIN).canRedo(), "redoing never places a deleted module again");
    }

    @Test
    void aLogisimFileWithSubcircuitsImportsAsModules() throws Exception {
        io.github.itgourmand.logicraft.engine.circ.CircProject assembled = adderProject().assembled();
        String bundled = io.github.itgourmand.logicraft.engine.circ.CircFileWriter.writeNewProject(assembled.findCircuit("main").orElseThrow());
        bundled = io.github.itgourmand.logicraft.engine.circ.CircFileWriter.replaceCircuit(bundled, assembled.findCircuit("adder").orElseThrow());

        ProjectModel model = ProjectModel.empty();
        assertEquals(List.of("calc", "adder"), model.importFile("calc", bundled));
        assertAdds(CircuitDefinition.fromProject(model.assembled(), "calc"));

        ProjectModel split = ProjectModel.open(Map.of("main", bundled));
        assertEquals(List.of("main", "adder"), split.modules());
        assertTrue(split.isModified(), "the split file has to be written back as two files");
        assertAdds(CircuitDefinition.fromProject(split.assembled(), ProjectModel.MAIN));
    }

    @Test
    void aProjectFingerprintIgnoresTheOrderOfItsFiles() throws Exception {
        Map<String, String> files = adderProject().toFiles();
        Map<String, String> reversed = new java.util.LinkedHashMap<>();
        List<String> names = new java.util.ArrayList<>(files.keySet());
        java.util.Collections.reverse(names);
        for (String name : names) reversed.put(name, files.get(name));
        assertEquals(ProjectFiles.hash(files), ProjectFiles.hash(reversed));
        Map<String, String> changed = new java.util.HashMap<>(files);
        changed.put("main", files.get("main") + " ");
        assertTrue(!ProjectFiles.hash(files).equals(ProjectFiles.hash(changed)));
    }

    @Test
    void namesAreSafeForEveryFileSystem() {
        assertEquals("ab", ProjectFiles.cleanName("  a/\\b  "));
        assertEquals("My project", ProjectFiles.cleanName(" My   project "));
        assertEquals("CON_", ProjectFiles.cleanName("CON"));
        assertEquals(null, ProjectFiles.cleanName(" ... "));
        assertEquals(null, ProjectFiles.cleanModuleName("Main"));
        assertEquals("x 2", ProjectFiles.freeName("x", java.util.Set.of("X")));
    }

    @Test
    void theStoreKeepsOneFolderPerProject() throws Exception {
        Path root = Files.createTempDirectory("logicraft-projects");
        try {
            ProjectStore store = new ProjectStore(root);
            ProjectStore.Project first = store.create("Adder");
            assertTrue(Files.isRegularFile(root.resolve("Adder").resolve("main.circ")));
            assertThrows(ProjectStore.ProjectException.class, () -> store.create("adder"));
            store.writeModules(first.id(), adderProject().toFiles());
            assertEquals(List.of("adder", "main"), List.copyOf(new java.util.TreeMap<>(store.readModules(first.id())).keySet()));
            ProjectStore.Project renamed = store.rename(first.id(), "Sum");
            assertTrue(Files.isDirectory(root.resolve("Sum")) && !Files.exists(root.resolve("Adder")));
            assertEquals(first.id(), renamed.id());

            Files.writeString(renamed.folder().resolve("extra.circ"), adderProject().toFiles().get("adder"));
            store.writeModules(first.id(), Map.of("main", adderProject().toFiles().get("main")));
            assertTrue(Files.exists(renamed.folder().resolve("extra.circ")), "a file dropped in by hand is never deleted");
            assertTrue(!Files.exists(renamed.folder().resolve("adder.circ")), "a module removed in the editor loses its file");

            Map<String, String> caseRenamed = new java.util.HashMap<>(store.readModules(first.id()));
            caseRenamed.put("Extra", caseRenamed.remove("extra") + " ");
            store.writeModules(first.id(), caseRenamed);
            try (var files = Files.list(renamed.folder())) {
                assertEquals(List.of("Extra.circ", "main.circ", "project.properties"), files.map(path -> path.getFileName().toString()).sorted().toList());
            }
            assertEquals(caseRenamed.get("Extra"), store.readModules(first.id()).get("Extra"), "a module renamed in case only keeps one file");
            store.writeModules(first.id(), Map.of("main", caseRenamed.get("main"), "extra", caseRenamed.get("Extra")));

            ProjectStore reopened = new ProjectStore(root);
            assertEquals(first.id(), reopened.projects().get(0).id());
            Path manual = Files.createDirectory(root.resolve("Fait main"));
            Files.writeString(manual.resolve("main.circ"), adderProject().toFiles().get("main"));
            reopened.rescan();
            assertEquals(2, reopened.projects().size());
            assertEquals(java.util.Set.of("main", "extra"), new java.util.TreeSet<>(reopened.readModules(first.id()).keySet()));

            reopened.delete(first.id());
            assertTrue(!Files.exists(root.resolve("Sum")));
            assertEquals(1, reopened.projects().size());
            assertTrue(reopened.find(first.id()).isEmpty());

            ProjectStore.Project handMade = reopened.projects().get(0);
            try (var files = Files.walk(handMade.folder())) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
            assertTrue(reopened.find(handMade.id()).isPresent(), "ports ask every tick, so finding never touches the disk");
            assertThrows(ProjectStore.ProjectException.class, () -> reopened.readModules(handMade.id()));
            assertTrue(reopened.find(handMade.id()).isEmpty(), "a folder found gone is forgotten");
            assertTrue(reopened.healthy());
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
