package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.ProjectList;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.ProjectSummary;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;

import java.util.List;

public final class ProjectListView implements ScreenView {
    public interface Host {
        String translate(String key, Object... arguments);

        void createProject(String name);

        void renameProject(String id, String name);

        void deleteProject(String id);

        void openProject(String id);

        void close();
    }

    private static final int HEADER_HEIGHT = 18;
    private static final int ROW_HEIGHT = 18;
    private static final int ICON_CELL = 13;
    private static final long CONFIRM_MILLIS = 4000;
    private static final long BANNER_MILLIS = 4000;
    private static final String[] ACTIONS = {"delete", "rename", "open"};

    private final Host host;
    private List<ProjectSummary> projects;
    private int width;
    private int height;
    private int scroll;
    private TextInput textInput;
    private String renaming;
    private String confirmDelete;
    private long confirmUntil;
    private String banner = "";
    private int bannerColor;
    private long bannerUntil;
    private long now;
    private int newButtonWidth = 70;

    public ProjectListView(Host host, ProjectList list) {
        this.host = host;
        this.projects = list.projects();
    }

    public void acceptList(ProjectList list) {
        projects = list.projects();
    }

    public void showMessage(String message, boolean error) {
        banner = message;
        bannerColor = error ? EditorColors.PANEL_ERROR : EditorColors.PANEL_ACCENT;
        bannerUntil = now + BANNER_MILLIS;
    }

    public List<ProjectSummary> projects() {
        return projects;
    }

    @Override
    public void resize(int newWidth, int newHeight) {
        width = newWidth;
        height = newHeight;
    }

    private int[] panel() {
        int panelWidth = Math.min(340, width - 16);
        int panelHeight = Math.min(height - 16, HEADER_HEIGHT + ROW_HEIGHT * Math.max(4, projects.size() + 1) + 4);
        int left = (width - panelWidth) / 2;
        int top = (height - panelHeight) / 2;
        return new int[]{left, top, left + panelWidth, top + panelHeight};
    }

    private int listTop() {
        return panel()[1] + HEADER_HEIGHT + (creating() ? ROW_HEIGHT : 0);
    }

    private int listBottom() {
        return panel()[3] - 4;
    }

    private boolean creating() {
        return textInput != null && renaming == null;
    }

    private int[] newButton() {
        int[] box = panel();
        return new int[]{box[2] - 3 - 13 - 4 - newButtonWidth, box[1] + 3, box[2] - 3 - 13 - 4, box[1] + HEADER_HEIGHT - 3};
    }

    private int[] closeButton() {
        int[] box = panel();
        return new int[]{box[2] - 3 - 13, box[1] + 3, box[2] - 3, box[1] + 3 + 13};
    }

    private int iconLeft(int slot) {
        return panel()[2] - 4 - (slot + 1) * ICON_CELL;
    }

    private int rowAt(double y) {
        if (y < listTop() || y >= listBottom()) return -1;
        int index = (int) ((y - listTop() + scroll) / ROW_HEIGHT);
        return index >= 0 && index < projects.size() ? index : -1;
    }

    @Override
    public void render(Painter painter, int mouseX, int mouseY, long nowMillis) {
        now = nowMillis;
        int[] box = panel();
        painter.fill(0, 0, width, height, EditorColors.BACKDROP);
        painter.fill(box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1, EditorColors.PANEL_BORDER);
        painter.fill(box[0], box[1], box[2], box[3], EditorColors.PANEL);
        painter.fill(box[0], box[1], box[2], box[1] + HEADER_HEIGHT, EditorColors.PANEL_LIGHT);
        int titleY = box[1] + (HEADER_HEIGHT - painter.lineHeight()) / 2 + 1;
        Icons.draw(painter, "open", box[0] + 5, box[1] + 4, EditorColors.PANEL_ACCENT);
        painter.text(host.translate("logicraft.projects.title", projects.size()), box[0] + 18, titleY, EditorColors.PANEL_ACCENT);

        String newLabel = host.translate("logicraft.projects.new");
        newButtonWidth = Math.max(40, Math.min((box[2] - box[0]) / 2, painter.textWidth(newLabel) + 18));
        int[] add = newButton();
        boolean overAdd = inside(mouseX, mouseY, add);
        painter.fill(add[0], add[1], add[2], add[3], overAdd ? EditorColors.PANEL_ACTIVE : EditorColors.PANEL_HOVER);
        Icons.draw(painter, "new", add[0] + 3, add[1] + 2, EditorColors.PANEL_TEXT);
        painter.text(TextFitting.shortened(painter, newLabel, add[2] - add[0] - 16), add[0] + 14, add[1] + 3, EditorColors.PANEL_TEXT);
        int[] close = closeButton();
        if (inside(mouseX, mouseY, close)) painter.fill(close[0], close[1], close[2], close[3], EditorColors.PANEL_HOVER);
        Icons.draw(painter, "close", close[0] + 2, close[1] + 2, EditorColors.PANEL_TEXT);

        if (creating()) {
            int rowTop = box[1] + HEADER_HEIGHT;
            textInput.draw(painter, box[0] + 14, rowTop + 2, box[2] - 20 - box[0], ROW_HEIGHT - 4, EditorColors.PANEL_TEXT);
        }

        int top = listTop();
        int bottom = listBottom();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, projects.size() * ROW_HEIGHT - (bottom - top))));
        painter.pushClip(box[0], top, box[2], bottom);
        int y = top - scroll;
        for (ProjectSummary project : projects) {
            if (y + ROW_HEIGHT >= top && y <= bottom) renderRow(painter, project, y, mouseX, mouseY);
            y += ROW_HEIGHT;
        }
        painter.popClip();

        if (!banner.isEmpty() && now <= bannerUntil) {
            String text = TextFitting.shortened(painter, banner, box[2] - box[0] - 16);
            int textWidth = painter.textWidth(text);
            int bannerX = (box[0] + box[2] - textWidth) / 2;
            int bannerY = box[3] + 6 > height - 14 ? box[1] - 16 : box[3] + 6;
            painter.fill(bannerX - 6, bannerY - 3, bannerX + textWidth + 6, bannerY + painter.lineHeight() + 2, EditorColors.BANNER);
            painter.text(text, bannerX, bannerY, bannerColor);
        }
        renderTooltip(painter, mouseX, mouseY);
    }

    private void renderRow(Painter painter, ProjectSummary project, int y, int mouseX, int mouseY) {
        int[] box = panel();
        boolean hovered = mouseX >= box[0] && mouseX < box[2] && mouseY >= Math.max(y, listTop()) && mouseY < y + ROW_HEIGHT && mouseY < listBottom();
        boolean confirming = project.id().equals(confirmDelete) && now <= confirmUntil;
        if (confirming) painter.fill(box[0], y, box[2], y + ROW_HEIGHT, 0xFF5A2626);
        else if (hovered) painter.fill(box[0], y, box[2], y + ROW_HEIGHT, EditorColors.PANEL_HOVER);
        int statusColor = switch (project.status()) {
            case RUNNING -> EditorColors.PANEL_ACCENT;
            case OSCILLATING -> EditorColors.PANEL_WARNING;
            case FAILED -> EditorColors.PANEL_ERROR;
            case EMPTY -> EditorColors.PANEL_TEXT_DIM;
        };
        painter.fill(box[0] + 6, y + 7, box[0] + 10, y + 11, statusColor);
        int textY = y + (ROW_HEIGHT - painter.lineHeight()) / 2 + 1;
        int iconsLeft = iconLeft(ACTIONS.length - 1);
        if (project.id().equals(renaming) && textInput != null) {
            textInput.draw(painter, box[0] + 14, y + 2, iconsLeft - box[0] - 18, ROW_HEIGHT - 4, EditorColors.PANEL_TEXT);
        } else {
            String detail = confirming ? host.translate("logicraft.projects.confirm_delete")
                    : host.translate("logicraft.projects.detail", project.modules(), project.ports());
            int detailWidth = Math.min(painter.textWidth(detail), (iconsLeft - box[0]) / 2);
            painter.text(TextFitting.shortened(painter, project.name(), iconsLeft - box[0] - 24 - detailWidth), box[0] + 14, textY, EditorColors.PANEL_TEXT);
            painter.text(TextFitting.shortened(painter, detail, detailWidth), iconsLeft - 6 - detailWidth, textY,
                    confirming ? EditorColors.PANEL_ERROR : EditorColors.PANEL_TEXT_DIM);
        }
        for (int slot = 0; slot < ACTIONS.length; slot++) {
            int left = iconLeft(slot);
            boolean overIcon = hovered && mouseX >= left && mouseX < left + ICON_CELL;
            if (overIcon) painter.fill(left, y + 2, left + ICON_CELL, y + ROW_HEIGHT - 2, slot == 0 ? 0xFF8A3030 : EditorColors.PANEL_ACTIVE);
            int color = slot == 0 && confirming ? EditorColors.PANEL_ERROR : EditorColors.PANEL_TEXT;
            Icons.draw(painter, ACTIONS[slot].equals("open") ? "enter" : ACTIONS[slot], left + 2, y + (ROW_HEIGHT - Icons.SIZE) / 2, color);
        }
    }

    private void renderTooltip(Painter painter, int mouseX, int mouseY) {
        int index = rowAt(mouseY);
        int[] box = panel();
        if (index < 0 || mouseX < box[0] || mouseX >= box[2]) return;
        for (int slot = 0; slot < ACTIONS.length; slot++) {
            int left = iconLeft(slot);
            if (mouseX >= left && mouseX < left + ICON_CELL) {
                painter.tooltip(List.of(host.translate("logicraft.projects." + ACTIONS[slot])), mouseX, mouseY);
                return;
            }
        }
    }

    @Override
    public boolean mousePressed(double x, double y, int button, int modifiers, boolean doubleClick) {
        int[] box = panel();
        if (textInput != null && !onTextInput(y)) commitTextInput();
        if (inside(x, y, closeButton())) {
            host.close();
            return true;
        }
        if (inside(x, y, newButton())) {
            startCreating();
            return true;
        }
        int index = rowAt(y);
        if (index < 0 || x < box[0] || x >= box[2]) return true;
        ProjectSummary project = projects.get(index);
        for (int slot = 0; slot < ACTIONS.length; slot++) {
            int left = iconLeft(slot);
            if (x < left || x >= left + ICON_CELL) continue;
            switch (ACTIONS[slot]) {
                case "delete" -> delete(project);
                case "rename" -> startRenaming(project);
                default -> host.openProject(project.id());
            }
            return true;
        }
        if (doubleClick) host.openProject(project.id());
        return true;
    }

    private boolean onTextInput(double y) {
        if (creating()) return y >= panel()[1] + HEADER_HEIGHT && y < panel()[1] + HEADER_HEIGHT + ROW_HEIGHT;
        int index = rowAt(y);
        return index >= 0 && projects.get(index).id().equals(renaming);
    }

    private void delete(ProjectSummary project) {
        if (project.id().equals(confirmDelete) && now <= confirmUntil) {
            confirmDelete = null;
            host.deleteProject(project.id());
            return;
        }
        confirmDelete = project.id();
        confirmUntil = now + CONFIRM_MILLIS;
    }

    private void startCreating() {
        renaming = null;
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (ProjectSummary project : projects) taken.add(project.name());
        String suggested = ProjectFiles.freeName(host.translate("logicraft.projects.default_name"), taken);
        textInput = new TextInput(suggested, ProjectFiles.MAXIMUM_NAME_LENGTH, typed -> {
            String name = ProjectFiles.cleanName(typed);
            if (name == null) showMessage(host.translate("logicraft.project.error.bad_name", typed.strip()), true);
            else host.createProject(name);
        });
    }

    private void startRenaming(ProjectSummary project) {
        renaming = project.id();
        String id = project.id();
        String old = project.name();
        textInput = new TextInput(old, ProjectFiles.MAXIMUM_NAME_LENGTH, typed -> {
            String name = ProjectFiles.cleanName(typed);
            if (name == null) showMessage(host.translate("logicraft.project.error.bad_name", typed.strip()), true);
            else if (!name.equals(old)) host.renameProject(id, name);
        });
    }

    private void commitTextInput() {
        TextInput finishing = textInput;
        textInput = null;
        renaming = null;
        if (finishing != null) finishing.keyPressed(EditorInput.KEY_ENTER);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button, int modifiers) {
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, int modifiers) {
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount, int modifiers) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount) * ROW_HEIGHT);
        return true;
    }

    @Override
    public boolean keyPressed(int keycode, int modifiers) {
        if (textInput != null) {
            if (textInput.keyPressed(keycode)) {
                textInput = null;
                renaming = null;
            }
            return true;
        }
        if (keycode == EditorInput.KEY_ESCAPE) return false;
        if (EditorInput.hasCommand(modifiers) && EditorInput.isLetter(keycode, 'n')) {
            startCreating();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(int codepoint) {
        if (textInput == null) return false;
        textInput.charTyped(codepoint);
        return true;
    }

    @Override
    public boolean isEditingText() {
        return textInput != null;
    }

    @Override
    public int[] textFieldArea() {
        return textInput == null ? new int[]{0, 0, 0, 0} : textInput.lastArea();
    }

    private static boolean inside(double x, double y, int[] area) {
        return x >= area[0] && x < area[2] && y >= area[1] && y < area[3];
    }
}
