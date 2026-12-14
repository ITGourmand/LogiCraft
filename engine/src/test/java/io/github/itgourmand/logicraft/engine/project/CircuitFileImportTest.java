package io.github.itgourmand.logicraft.engine.project;

import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.ComponentGeometry;
import io.github.itgourmand.logicraft.engine.editor.ProjectModel;
import io.github.itgourmand.logicraft.engine.editor.ProjectModelTest;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircuitFileImportTest {
    /** The files of a LogiCraft project, main.circ placing the module adder.circ, laid out in a folder of imports. */
    private static Map<String, String> folderWith(String mainPath, String adderPath) throws Exception {
        Map<String, String> files = ProjectModelTest.adderProject().toFiles();
        Map<String, String> folder = new HashMap<>();
        folder.put(mainPath, files.get("main"));
        folder.put(adderPath, files.get("adder"));
        return folder;
    }

    private static CircuitFileImport.FileSource reading(Map<String, String> folder) {
        return path -> {
            String text = folder.get(path);
            if (text == null) throw new IOException("File not found: " + path);
            return text;
        };
    }

    private static int portsOfTheModuleIn(ProjectFiles.Loaded loaded, String circuit) {
        for (CircComponent component : loaded.project().findCircuit(circuit).orElseThrow().components()) {
            if (component.isLocalSubcircuit()) return ComponentGeometry.ports(component, loaded.project()).size();
        }
        throw new AssertionError("no module placed in " + circuit);
    }

    @Test
    void aProjectFileImportsWithTheModulesItPlaces() throws Exception {
        Map<String, String> folder = folderWith("calculator.circ", "adder.circ");
        assertTrue(folder.get("calculator.circ").contains("file#adder.circ"), "the main circuit names its module's file");

        Map<String, String> files = CircuitFileImport.withLibraries("calculator.circ", reading(folder));
        assertEquals(List.of("main", "adder"), List.copyOf(files.keySet()));
        ProjectFiles.Loaded loaded = ProjectFiles.assemble(files);
        assertEquals(4, portsOfTheModuleIn(loaded, ProjectFiles.MAIN), "the module keeps its two inputs and two outputs");
        ProjectModelTest.assertAdds(CircuitDefinition.fromProject(loaded.project(), ProjectFiles.MAIN));

        ProjectModel model = ProjectModel.empty();
        assertEquals(List.of("calculator", "adder"), model.importFiles("calculator", files));
        ProjectModelTest.assertAdds(CircuitDefinition.fromProject(model.assembled(), "calculator"));
        assertEquals(List.of("calculator 2", "adder 2"), model.importFiles("calculator", files),
                "a second import takes free names, its copy of the module included");
        ProjectModelTest.assertAdds(CircuitDefinition.fromProject(model.assembled(), "calculator 2"));
    }

    @Test
    void aLibraryIsLookedForWhereLogisimSaysThenByItsNameAlone() throws Exception {
        Map<String, String> inAFolder = folderWith("calculator.circ", "parts/adder.circ");
        inAFolder.put("calculator.circ", inAFolder.get("calculator.circ").replace("file#adder.circ", "file#parts/adder.circ"));
        assertEquals(List.of("main", "adder"), List.copyOf(CircuitFileImport.withLibraries("calculator.circ", reading(inAFolder)).keySet()));

        Map<String, String> movedAway = folderWith("projects/calculator.circ", "adder.circ");
        movedAway.put("projects/calculator.circ", movedAway.get("projects/calculator.circ")
                .replace("file#adder.circ", "file#C:\\Users\\someone\\logisim\\adder.circ"));
        assertEquals(List.of("main", "adder"), List.copyOf(CircuitFileImport.withLibraries("projects/calculator.circ", reading(movedAway)).keySet()),
                "a path of another computer falls back on the name, in the folder of imports");

        Map<String, String> escaping = folderWith("calculator.circ", "adder.circ");
        escaping.put("calculator.circ", escaping.get("calculator.circ").replace("file#adder.circ", "file#../../adder.circ"));
        assertEquals(List.of("main", "adder"), List.copyOf(CircuitFileImport.withLibraries("calculator.circ", reading(escaping)).keySet()),
                "a path that leaves the folder of imports is never followed");
        assertEquals(null, CircuitFileImport.normalized("../adder.circ"));
        assertEquals("parts/adder.circ", CircuitFileImport.normalized("./parts/../parts//adder.circ"));
    }

    @Test
    void aMissingLibraryStopsTheImportAndIsNamed() throws Exception {
        Map<String, String> folder = folderWith("calculator.circ", "adder.circ");
        folder.remove("adder.circ");
        IOException missing = assertThrows(IOException.class, () -> CircuitFileImport.withLibraries("calculator.circ", reading(folder)));
        assertTrue(missing.getMessage().contains("adder.circ") && missing.getMessage().contains("calculator.circ"), missing.getMessage());
    }

    @Test
    void twoLibrariesOfTheSameNameOrALibraryNamedMainAreRefused() throws Exception {
        Map<String, String> folder = folderWith("calculator.circ", "a/adder.circ");
        folder.put("b/adder.circ", folder.get("a/adder.circ"));
        String calculator = folder.get("calculator.circ");
        folder.put("calculator.circ", calculator.replace("file#adder.circ", "file#a/adder.circ"));
        folder.put("a/adder.circ", calculator.replace("file#adder.circ", "file#../b/adder.circ"));
        assertThrows(CircFormatException.class, () -> CircuitFileImport.withLibraries("calculator.circ", reading(folder)));

        Map<String, String> named = folderWith("calculator.circ", "main.circ");
        named.put("calculator.circ", named.get("calculator.circ").replace("file#adder.circ", "file#main.circ"));
        assertThrows(CircFormatException.class, () -> CircuitFileImport.withLibraries("calculator.circ", reading(named)));
    }

    @Test
    void aFileWithoutLibrariesIsReadAlone() throws Exception {
        Map<String, String> folder = folderWith("calculator.circ", "adder.circ");
        assertEquals(List.of("main"), List.copyOf(CircuitFileImport.withLibraries("adder.circ", reading(folder)).keySet()));
    }
}
