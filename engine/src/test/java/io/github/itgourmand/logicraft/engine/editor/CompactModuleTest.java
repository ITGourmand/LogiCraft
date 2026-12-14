package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.CircuitDefinition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompactModuleTest {
    private static final GridPoint INSTANCE_LOCATION = new GridPoint(300, 200);
    private static final String[] FACINGS = {"east", "south", "west", "north"};

    private static ProjectModel adderPlaced(Map<String, String> instanceAttributes) {
        ProjectModel model = ProjectModel.empty();
        String adder = model.createModule("adder");
        CircuitDocument half = CircuitDocumentTest.halfAdder();
        model.document(adder).apply(half.components(), half.wires());
        model.refresh(ProjectModel.MAIN);
        CircuitDocument main = model.document(ProjectModel.MAIN);
        CircComponent instance = ProjectModel.instanceOf(adder, INSTANCE_LOCATION);
        for (Map.Entry<String, String> attribute : instanceAttributes.entrySet()) {
            instance = CircuitDocument.withAttribute(instance, attribute.getKey(), attribute.getValue());
        }
        List<CircComponent> components = new ArrayList<>(main.components());
        components.add(instance);
        main.apply(components, main.wires());
        return model;
    }

    private static CircComponent onlyInstance(ProjectModel model) {
        return model.document(ProjectModel.MAIN).components().stream().filter(CircComponent::isLocalSubcircuit).findFirst().orElseThrow();
    }

    private static void connectAdderPins(ProjectModel model) {
        CircuitDocument main = model.document(ProjectModel.MAIN);
        List<GridPoint> ports = new ArrayList<>(main.portsOf(onlyInstance(model)));
        int west = ports.stream().mapToInt(GridPoint::x).min().orElseThrow();
        int east = ports.stream().mapToInt(GridPoint::x).max().orElseThrow();
        ports.sort(Comparator.comparingInt(GridPoint::y));
        List<GridPoint> inputs = ports.stream().filter(port -> port.x() == west).toList();
        List<GridPoint> outputs = ports.stream().filter(port -> port.x() == east).toList();
        main.addComponent(ComponentPalette.INPUT_PIN, inputs.get(0).plus(new GridPoint(-30, 0)), Map.of("width", "1", "label", "X"));
        main.addComponent(ComponentPalette.INPUT_PIN, inputs.get(1).plus(new GridPoint(-30, 0)), Map.of("width", "1", "label", "Y"));
        main.addComponent(ComponentPalette.OUTPUT_PIN, outputs.get(0).plus(new GridPoint(30, 0)), Map.of("width", "1", "label", "SUM"));
        main.addComponent(ComponentPalette.OUTPUT_PIN, outputs.get(1).plus(new GridPoint(30, 0)), Map.of("width", "1", "label", "CARRY"));
        for (GridPoint input : inputs) main.addWirePath(List.of(input.plus(new GridPoint(-30, 0)), input));
        for (GridPoint output : outputs) main.addWirePath(List.of(output, output.plus(new GridPoint(30, 0))));
    }

    @Test
    void aCompactModuleHasItsPinsOnFollowingGridPointsAndTheChosenLength() {
        for (String size : new String[]{"20", "30", "40"}) {
            for (String facing : FACINGS) {
                ProjectModel model = adderPlaced(Map.of("size", size, "facing", facing));
                CircuitDocument main = model.document(ProjectModel.MAIN);
                CircComponent instance = onlyInstance(model);
                List<GridPoint> ports = main.portsOf(instance);
                assertEquals(4, ports.size(), size + " " + facing);
                boolean alongX = facing.equals("east") || facing.equals("west");
                List<Integer> across = ports.stream().map(port -> alongX ? port.y() : port.x()).distinct().sorted().toList();
                List<Integer> along = ports.stream().map(port -> alongX ? port.x() : port.y()).distinct().sorted().toList();
                assertEquals(2, across.size(), "two rows " + size + " " + facing);
                assertEquals(10, across.get(1) - across.get(0), "rows on following grid points " + size + " " + facing);
                assertEquals(Integer.parseInt(size), along.get(1) - along.get(0), "length " + size + " " + facing);
                assertTrue(ports.contains(INSTANCE_LOCATION), "the instance keeps its location on a pin " + size + " " + facing);
                Box bounds = main.boundsOf(instance);
                assertEquals(Integer.parseInt(size), alongX ? bounds.width() : bounds.height(), "box length " + size + " " + facing);
                assertEquals(16, alongX ? bounds.height() : bounds.width(), "box across the two rows, apart from its neighbours " + size + " " + facing);
            }
        }
    }

    @Test
    void aCompactModuleStillAddsAndKeepsItsSizeInTheFiles() throws Exception {
        ProjectModel model = adderPlaced(Map.of("size", "20"));
        connectAdderPins(model);
        ProjectModelTest.assertAdds(CircuitDefinition.fromProject(model.assembled(), ProjectModel.MAIN));
        Map<String, String> files = model.toFiles();
        assertTrue(files.get("main").contains("<a name=\"size\" val=\"20\"/>"), files.get("main"));
        ProjectModel reopened = ProjectModel.open(files);
        ProjectModelTest.assertAdds(CircuitDefinition.fromProject(reopened.assembled(), ProjectModel.MAIN));
        assertEquals(files, reopened.toFiles());
    }

    @Test
    void aModuleWithOneInputAndOneOutputIsNoLargerThanItsLength() {
        ProjectModel model = ProjectModel.empty();
        String bud = model.createModule("bud");
        CircuitDocument inner = model.document(bud);
        inner.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1"));
        inner.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(200, 100), Map.of("width", "1"));
        inner.addWirePath(List.of(new GridPoint(100, 100), new GridPoint(200, 100)));
        model.refresh(ProjectModel.MAIN);
        CircuitDocument main = model.document(ProjectModel.MAIN);
        CircComponent logisim = main.add(ProjectModel.instanceOf(bud, new GridPoint(100, 100)));
        assertEquals(new Box(70, 80, 30, 40), main.boundsOf(logisim), "Logisim's layout, widened to the grid");
        CircComponent compact = main.add(CircuitDocument.withAttribute(ProjectModel.instanceOf(bud, new GridPoint(100, 200)), "size", "20"));
        assertEquals(new Box(-20, 192, 20, 16).translate(new GridPoint(100, 0)), main.boundsOf(compact));
        assertEquals(List.of(new GridPoint(80, 200), new GridPoint(100, 200)), main.portsOf(compact).stream().sorted().toList());
    }

    @Test
    void choosingLogisimsLayoutTakesTheAttributeOutOfTheFile() {
        ProjectModel model = adderPlaced(Map.of("size", "30"));
        CircuitDocument main = model.document(ProjectModel.MAIN);
        CircComponent instance = onlyInstance(model);
        AttributeSpec size = ComponentPalette.MODULE.attribute("size").orElseThrow();
        assertEquals("40", size.step("30", 1));
        assertEquals(ComponentPalette.LOGISIM_LAYOUT, size.step("40", 1));
        CircComponent changed = main.attributeChange(List.of(instance), "size", ComponentPalette.LOGISIM_LAYOUT).get(instance);
        assertTrue(!changed.attributes().containsKey("size"), changed.attributes().toString());
        assertEquals(ComponentPalette.MODULE, ComponentPalette.editedKindOf(instance));
        assertEquals(null, ComponentPalette.kindOf(instance));
    }

    @Test
    void aModuleTurnsLikeAComponent() {
        ProjectModel model = adderPlaced(Map.of("size", "20"));
        CircuitDocument main = model.document(ProjectModel.MAIN);
        CircComponent instance = onlyInstance(model);
        CircComponent turned = main.rotationChange(List.of(instance)).get(instance);
        assertEquals("south", turned.attributes().get("facing"));
    }

    @Test
    void aModuleWithPinsOnItsTopEdgeStaysOnTheGrid() {
        ProjectModel model = ProjectModel.empty();
        String gated = model.createModule("gated");
        CircuitDocument inner = model.document(gated);
        inner.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(100, 100), Map.of("width", "1"));
        inner.addComponent(ComponentPalette.INPUT_PIN, new GridPoint(150, 50), Map.of("width", "1", "facing", "south"));
        inner.addComponent(ComponentPalette.OUTPUT_PIN, new GridPoint(250, 100), Map.of("width", "1"));
        model.refresh(ProjectModel.MAIN);
        CircuitDocument main = model.document(ProjectModel.MAIN);
        CircComponent compact = main.add(CircuitDocument.withAttribute(ProjectModel.instanceOf(gated, new GridPoint(200, 200)), "size", "20"));
        Box bounds = main.boundsOf(compact);
        assertEquals(new Box(180, 190, 20, 20), bounds);
        assertTrue(main.portsOf(compact).contains(new GridPoint(190, 190)), main.portsOf(compact).toString());
    }
}
