package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorInput;
import io.github.itgourmand.logicraft.engine.editor.ui.PortSetupView;
import io.github.itgourmand.logicraft.engine.editor.ui.ProjectListView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectScreensTest {
    private static final int WIDTH = 427;
    private static final int HEIGHT = 240;

    static final class ListHost implements ProjectListView.Host {
        final List<String> calls = new ArrayList<>();
        @Override public String translate(String key, Object... arguments) { return key; }
        @Override public void createProject(String name) { calls.add("create " + name); }
        @Override public void renameProject(String id, String name) { calls.add("rename " + id + " " + name); }
        @Override public void deleteProject(String id) { calls.add("delete " + id); }
        @Override public void openProject(String id) { calls.add("open " + id); }
        @Override public void close() { calls.add("close"); }
    }

    private static void render(io.github.itgourmand.logicraft.engine.editor.ui.ScreenView view) {
        view.resize(WIDTH, HEIGHT);
        view.render(new EditorViewTest.CountingPainter(), 0, 0, 1000);
    }

    @Test
    void theProjectListCreatesOpensRenamesAndDeletesWithIcons() {
        ListHost host = new ListHost();
        EditorMessages.ProjectList list = new EditorMessages.ProjectList(List.of(
                new EditorMessages.ProjectSummary("a", "Adder", 2, 4, EditorMessages.CoreStatus.RUNNING),
                new EditorMessages.ProjectSummary("b", "Traffic lights", 1, 0, EditorMessages.CoreStatus.EMPTY)));
        ProjectListView view = new ProjectListView(host, list);
        render(view);
        int panelWidth = Math.min(340, WIDTH - 16);
        int panelHeight = Math.min(HEIGHT - 16, 18 + 18 * 4 + 4);
        int left = (WIDTH - panelWidth) / 2;
        int right = left + panelWidth;
        int top = (HEIGHT - panelHeight) / 2;
        double firstRow = top + 18 + 9;
        double secondRow = firstRow + 18;
        double deleteIcon = right - 4 - 13 + 6;
        double renameIcon = right - 4 - 26 + 6;
        double openIcon = right - 4 - 39 + 6;

        view.mousePressed(openIcon, firstRow, EditorInput.BUTTON_LEFT, 0, false);
        view.mousePressed(left + 40, secondRow, EditorInput.BUTTON_LEFT, 0, true);
        view.mousePressed(deleteIcon, secondRow, EditorInput.BUTTON_LEFT, 0, false);
        assertTrue(!host.calls.contains("delete b"), "the first click only asks");
        view.mousePressed(deleteIcon, secondRow, EditorInput.BUTTON_LEFT, 0, false);

        view.mousePressed(renameIcon, firstRow, EditorInput.BUTTON_LEFT, 0, false);
        assertTrue(view.isEditingText());
        for (int index = 0; index < 20; index++) view.keyPressed(EditorInput.KEY_BACKSPACE, 0);
        for (char letter : "Sum".toCharArray()) view.charTyped(letter);
        view.keyPressed(EditorInput.KEY_ENTER, 0);

        view.mousePressed(right - 3 - 13 - 4 - 30, top + 9, EditorInput.BUTTON_LEFT, 0, false);
        assertTrue(view.isEditingText());
        view.keyPressed(EditorInput.KEY_ENTER, 0);
        assertEquals(List.of("open a", "open b", "delete b", "rename a Sum", "create logicraft.projects.default_name"), host.calls);
        assertTrue(!view.keyPressed(EditorInput.KEY_ESCAPE, 0), "Escape closes the list");
    }

    @Test
    void aPortChoosesItsProjectThenItsVariable() {
        List<String> choices = new ArrayList<>();
        PortSetupView.Host host = new PortSetupView.Host() {
            @Override public String translate(String key, Object... arguments) { return key; }
            @Override public void choose(String projectId, String pinName) { choices.add(projectId + "/" + pinName); }
            @Override public void close() { choices.add("close"); }
        };
        EditorMessages.PortSetup setup = new EditorMessages.PortSetup("", "", List.of(
                new EditorMessages.ProjectPins("a", "Adder", List.of(new EditorMessages.PinChoice("A", true, 4))),
                new EditorMessages.ProjectPins("b", "Traffic lights", List.of(new EditorMessages.PinChoice("R", true, 1), new EditorMessages.PinChoice("G", false, 1)))));
        PortSetupView view = new PortSetupView(host, setup);
        EditorViewTest.TextPainter painter = new EditorViewTest.TextPainter();
        view.resize(WIDTH, HEIGHT);
        view.render(painter, 0, 0, 1000);
        int[] projectLabel = painter.positions.get("logicraft.port_setup.project");
        int[] pinLabel = painter.positions.get("logicraft.port_setup.variable");
        double projectField = projectLabel[1] + 10 + 7;
        double pinField = pinLabel[1] + 10 + 7;
        double x = projectLabel[0] + 30;

        view.mousePressed(x, pinField, EditorInput.BUTTON_LEFT, 0, false);
        render(view);
        view.mousePressed(x, projectField, EditorInput.BUTTON_LEFT, 0, false);
        render(view);
        double firstOption = projectLabel[1] + 10 + 14 + 1 + 6;
        view.mousePressed(x, firstOption + 2 * 12, EditorInput.BUTTON_LEFT, 0, false);
        assertEquals("b", view.projectId());
        view.mousePressed(x, pinField, EditorInput.BUTTON_LEFT, 0, false);
        render(view);
        double firstPin = pinLabel[1] + 10 + 14 + 1 + 6;
        view.mousePressed(x, firstPin + 2 * 12, EditorInput.BUTTON_LEFT, 0, false);
        assertEquals(List.of("b/", "b/G"), choices);
        view.acceptSetup(new EditorMessages.PortSetup("b", "", setup.projects()));
        assertEquals("", view.pinName(), "the server cleared a variable that disappeared");
    }
}
