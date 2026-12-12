package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportedFilesTest {
    // A Logisim file whose subcircuit was given a shape by hand: its ports are not where LogiCraft would put them.
    private static final String FILE_WITH_A_DRAWN_SUBCIRCUIT = """
            <?xml version="1.0" encoding="UTF-8" standalone="no"?>
            <project source="2.7.1" version="1.0">
            <lib desc="#Wiring" name="0"/>
            <lib desc="#Gates" name="1"/>
            <main name="top"/>
            <options>
              <a name="gateUndefined" val="error"/>
              <a name="simlimit" val="123"/>
            </options>
            <circuit name="top">
              <comp loc="(300,100)" name="sub"/>
              <comp lib="0" loc="(100,100)" name="Pin"><a name="tristate" val="false"/><a name="label" val="A"/></comp>
              <wire from="(100,100)" to="(260,100)"/>
            </circuit>
            <circuit name="sub">
              <appear>
                <rect fill="none" height="40" stroke="#000000" stroke-width="2" width="40" x="50" y="50"/>
                <circ-port height="8" pin="100,100" width="8" x="46" y="66"/>
                <circ-port height="10" pin="200,100" width="10" x="85" y="65"/>
                <circ-anchor facing="east" height="6" width="6" x="87" y="67"/>
              </appear>
              <comp lib="0" loc="(100,100)" name="Pin"><a name="tristate" val="false"/></comp>
              <comp lib="0" loc="(200,100)" name="Pin"><a name="facing" val="west"/><a name="output" val="true"/></comp>
              <wire from="(100,100)" to="(200,100)"/>
            </circuit>
            </project>
            """;

    private static List<GridPoint> portsOfTheSubcircuitPlacedIn(CircProject project, String circuit) {
        for (CircComponent component : project.findCircuit(circuit).orElseThrow().components()) {
            if (component.isLocalSubcircuit()) return ComponentGeometry.ports(component, project);
        }
        throw new AssertionError("no subcircuit in " + circuit);
    }

    @Test
    void aFileSplitIntoModulesKeepsWhereItsPortsAreAndItsOptions() throws Exception {
        ProjectFiles.Loaded read = ProjectFiles.assemble(Map.of(ProjectFiles.MAIN, FILE_WITH_A_DRAWN_SUBCIRCUIT));
        List<GridPoint> portsAsDrawnInLogisim = portsOfTheSubcircuitPlacedIn(read.project(), ProjectFiles.MAIN);
        assertEquals(List.of(new GridPoint(260, 100), new GridPoint(300, 100)), portsAsDrawnInLogisim);

        Map<String, String> written = ProjectFiles.write(read.project(), read.originalXml());
        ProjectFiles.Loaded reopened = ProjectFiles.assemble(written);
        assertEquals(portsAsDrawnInLogisim, portsOfTheSubcircuitPlacedIn(reopened.project(), ProjectFiles.MAIN),
                "the wire drawn in Logisim still reaches the module once the file is cut in two");
        assertEquals("error", reopened.project().options().get("gateUndefined"), "the file's options stay with the main circuit");
        assertEquals("123", reopened.project().options().get("simlimit"));
        assertTrue(!written.get("sub").contains("name=\"top\""), "each file holds its own circuit only");
        assertEquals(written, ProjectFiles.write(reopened.project(), reopened.originalXml()), "and writing it again changes nothing");
    }

    @Test
    void aModuleImportedOrRenamedInTheEditorKeepsItsShape() throws Exception {
        ProjectModel model = ProjectModel.empty();
        assertEquals(List.of("library", "sub"), model.importFile("library", FILE_WITH_A_DRAWN_SUBCIRCUIT));
        List<GridPoint> ports = portsOfTheSubcircuitPlacedIn(model.assembled(), "library");
        assertEquals("shaped", model.renameModule("sub", "shaped"));
        ProjectModel reopened = ProjectModel.open(model.toFiles());
        assertEquals(ports, portsOfTheSubcircuitPlacedIn(reopened.assembled(), "library"));
        assertTrue(reopened.toFiles().get("shaped").contains("<appear"));
    }

    @Test
    void aFileWithAShapeLogiCraftCannotReadIsRefusedLikeAnyUnreadableFile() {
        String withoutSize = FILE_WITH_A_DRAWN_SUBCIRCUIT.replace("<circ-anchor facing=\"east\" height=\"6\" width=\"6\" x=\"87\" y=\"67\"/>", "<circ-anchor facing=\"east\" x=\"87\"/>");
        String badPin = FILE_WITH_A_DRAWN_SUBCIRCUIT.replace("pin=\"100,100\"", "pin=\"somewhere\"");
        String badFacing = FILE_WITH_A_DRAWN_SUBCIRCUIT.replace("facing=\"east\" height", "facing=\"up\" height");
        for (String file : List.of(withoutSize, badPin, badFacing)) {
            assertThrows(CircFormatException.class, () -> CircFileReader.read(file));
            assertThrows(CircFormatException.class, () -> ProjectModel.empty().importFile("library", file));
        }
    }
}
