package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.PinChoice;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.PortSetup;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.ProjectPins;

import java.util.ArrayList;
import java.util.List;

public final class PortSetupView implements ScreenView {
    public interface Host {
        String translate(String key, Object... arguments);

        void choose(String projectId, String pinName);

        void close();
    }

    private enum Field {PROJECT, PIN}

    private static final int FIELD_HEIGHT = 14;
    private static final int OPTION_HEIGHT = 12;
    private static final int VARIABLE_TEXTURE_SIZE = 10;
    private static final int VISIBLE_OPTIONS = 8;
    private static final long BANNER_MILLIS = 4000;
    private static final int PARAGRAPH_GAP = 4;

    private final Host host;
    private PortSetup setup;
    private String projectId;
    private String pinName;
    private Field open;
    private int optionScroll;
    private int width;
    private int height;
    private static final int BASE_HEIGHT = 22 + 60 + 4;
    private int panelHeight = BASE_HEIGHT;
    private boolean showHelp;
    private String banner = "";
    private int bannerColor;
    private long bannerShownAt = -1;
    private long now;

    public PortSetupView(Host host, PortSetup setup) {
        this.host = host;
        acceptSetup(setup);
    }

    public void acceptSetup(PortSetup newSetup) {
        setup = newSetup;
        projectId = newSetup.projectId();
        pinName = newSetup.pinName();
    }

    public void showMessage(String message, boolean error) {
        banner = message;
        bannerColor = error ? EditorColors.PANEL_ERROR : EditorColors.PANEL_TEXT;
        bannerShownAt = -1;
    }

    public String projectId() {
        return projectId;
    }

    public String pinName() {
        return pinName;
    }

    @Override
    public void resize(int newWidth, int newHeight) {
        width = newWidth;
        height = newHeight;
    }

    private int[] panel() {
        int panelWidth = Math.min(240, width - 16);
        int left = (width - panelWidth) / 2;
        int top = Math.max(8, (height - BASE_HEIGHT) / 2 - 20);
        return new int[]{left, top, left + panelWidth, top + panelHeight};
    }

    private int[] field(Field field) {
        int[] box = panel();
        int top = box[1] + 22 + (field == Field.PROJECT ? 0 : 30);
        return new int[]{box[0] + 8, top + 10, box[2] - 8, top + 10 + FIELD_HEIGHT};
    }

    private int[] closeButton() {
        int[] box = panel();
        return new int[]{box[2] - 16, box[1] + 2, box[2] - 3, box[1] + 15};
    }

    private int[] helpButton() {
        int[] close = closeButton();
        return new int[]{close[0] - 14, close[1], close[0] - 1, close[3]};
    }

    private ProjectPins chosenProject() {
        for (ProjectPins project : setup.projects()) if (project.id().equals(projectId)) return project;
        return null;
    }

    private List<String> options(Field field) {
        List<String> options = new ArrayList<>();
        options.add("");
        if (field == Field.PROJECT) {
            for (ProjectPins project : setup.projects()) options.add(project.id());
        } else {
            ProjectPins project = chosenProject();
            if (project != null) for (PinChoice pin : project.pins()) options.add(pin.name());
        }
        return options;
    }

    private PinChoice pinChoice(String name) {
        ProjectPins project = chosenProject();
        if (project != null) for (PinChoice pin : project.pins()) if (pin.name().equals(name)) return pin;
        return null;
    }

    private String variableTexture(String option) {
        PinChoice pin = option.isEmpty() ? null : pinChoice(option);
        return pin == null ? IoBlockTextures.BLANK : IoBlockTextures.forVariable(pin.input(), false);
    }

    private String optionLabel(Field field, String option) {
        if (option.isEmpty()) return host.translate("logicraft.port_setup.none");
        if (field == Field.PROJECT) {
            for (ProjectPins project : setup.projects()) if (project.id().equals(option)) return project.name();
            return option;
        }
        PinChoice pin = pinChoice(option);
        if (pin == null) return option;
        return host.translate(pin.input() ? "logicraft.port_setup.pin_input" : "logicraft.port_setup.pin_output", pin.name(), pin.width());
    }

    private int[] optionsArea(Field field) {
        int[] anchor = field(field);
        int visible = Math.min(VISIBLE_OPTIONS, options(field).size());
        return new int[]{anchor[0], anchor[3], anchor[2], anchor[3] + visible * OPTION_HEIGHT + 2};
    }

    @Override
    public void render(Painter painter, int mouseX, int mouseY, long nowMillis) {
        now = nowMillis;
        List<String> helpLines = showHelp ? GuidePanel.wrap(painter, host.translate("logicraft.port_setup.help"), panel()[2] - panel()[0] - 16) : List.of();
        panelHeight = BASE_HEIGHT + (helpLines.isEmpty() ? 0 : helpLines.size() * painter.lineHeight() + PARAGRAPH_GAP);
        int[] box = panel();
        painter.fill(0, 0, width, height, EditorColors.BACKDROP);
        painter.fill(box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1, EditorColors.PANEL_BORDER);
        painter.fill(box[0], box[1], box[2], box[3], EditorColors.PANEL);
        painter.fill(box[0], box[1], box[2], box[1] + 17, EditorColors.PANEL_LIGHT);
        painter.text(host.translate("logicraft.port_setup.title"), box[0] + 6, box[1] + 5, EditorColors.PANEL_ACCENT);
        int[] close = closeButton();
        if (inside(mouseX, mouseY, close)) painter.fill(close[0], close[1], close[2], close[3], EditorColors.PANEL_HOVER);
        Icons.draw(painter, "close", close[0] + 2, close[1] + 2, EditorColors.PANEL_TEXT);
        int[] help = helpButton();
        if (showHelp || inside(mouseX, mouseY, help)) {
            painter.fill(help[0], help[1], help[2], help[3], showHelp ? EditorColors.PANEL_ACTIVE : EditorColors.PANEL_HOVER);
        }
        Icons.draw(painter, "help", help[0] + 2, help[1] + 2, EditorColors.PANEL_TEXT);

        renderField(painter, Field.PROJECT, "logicraft.port_setup.project", mouseX, mouseY);
        renderField(painter, Field.PIN, "logicraft.port_setup.variable", mouseX, mouseY);

        int lineY = field(Field.PIN)[3] + PARAGRAPH_GAP + 2;
        for (String line : helpLines) {
            painter.text(line, box[0] + 8, lineY, EditorColors.PANEL_TEXT_DIM);
            lineY += painter.lineHeight();
        }
        if (!banner.isEmpty()) {
            if (bannerShownAt < 0) bannerShownAt = now;
            if (now - bannerShownAt > BANNER_MILLIS) {
                banner = "";
            } else {
                int bannerTop = box[3] + 4;
                painter.fill(box[0], bannerTop, box[2], bannerTop + painter.lineHeight() + 6, EditorColors.PANEL);
                painter.text(TextFitting.shortened(painter, banner, box[2] - box[0] - 12), box[0] + 6, bannerTop + 3, bannerColor);
            }
        }
        if (open != null) renderOptions(painter, open, mouseX, mouseY);
    }

    private void renderField(Painter painter, Field field, String labelKey, int mouseX, int mouseY) {
        int[] area = field(field);
        painter.text(host.translate(labelKey), area[0], area[1] - 10, EditorColors.PANEL_TEXT_DIM);
        boolean enabled = field == Field.PROJECT || !projectId.isEmpty();
        boolean hovered = enabled && inside(mouseX, mouseY, area) && open == null;
        painter.fill(area[0], area[1], area[2], area[3], open == field ? EditorColors.PANEL_ACTIVE : hovered ? EditorColors.PANEL_HOVER : EditorColors.PANEL_LIGHT);
        String value = optionLabel(field, field == Field.PROJECT ? projectId : pinName);
        int textY = area[1] + (FIELD_HEIGHT - painter.lineHeight()) / 2 + 1;
        int textLeft = area[0] + 4;
        if (field == Field.PIN && enabled) {
            painter.blockTexture(variableTexture(pinName), area[0] + 2, area[1] + (FIELD_HEIGHT - VARIABLE_TEXTURE_SIZE) / 2, VARIABLE_TEXTURE_SIZE);
            textLeft += VARIABLE_TEXTURE_SIZE;
        }
        painter.text(TextFitting.shortened(painter, value, area[2] - textLeft - 12), textLeft, textY, enabled ? EditorColors.PANEL_TEXT : EditorColors.PANEL_TEXT_DIM);
        int arrowX = area[2] - 10;
        int arrowY = area[1] + FIELD_HEIGHT / 2 - 1;
        for (int row = 0; row < 3; row++) painter.fill(arrowX + row, arrowY + row, arrowX + 5 - row, arrowY + row + 1, EditorColors.PANEL_TEXT_DIM);
    }

    private void renderOptions(Painter painter, Field field, int mouseX, int mouseY) {
        List<String> options = options(field);
        int[] area = optionsArea(field);
        optionScroll = Math.max(0, Math.min(optionScroll, Math.max(0, options.size() - VISIBLE_OPTIONS)));
        painter.fill(area[0] - 1, area[1] - 1, area[2] + 1, area[3] + 1, EditorColors.PANEL_BORDER);
        painter.fill(area[0], area[1], area[2], area[3], EditorColors.PANEL);
        String current = field == Field.PROJECT ? projectId : pinName;
        int y = area[1] + 1;
        for (int index = optionScroll; index < options.size() && index < optionScroll + VISIBLE_OPTIONS; index++) {
            String option = options.get(index);
            boolean hovered = mouseX >= area[0] && mouseX < area[2] && mouseY >= y && mouseY < y + OPTION_HEIGHT;
            if (option.equals(current)) painter.fill(area[0], y, area[2], y + OPTION_HEIGHT, EditorColors.PANEL_ACTIVE);
            else if (hovered) painter.fill(area[0], y, area[2], y + OPTION_HEIGHT, EditorColors.PANEL_HOVER);
            int textLeft = area[0] + 4;
            if (field == Field.PIN) {
                painter.blockTexture(variableTexture(option), area[0] + 2, y + (OPTION_HEIGHT - VARIABLE_TEXTURE_SIZE) / 2, VARIABLE_TEXTURE_SIZE);
                textLeft += VARIABLE_TEXTURE_SIZE;
            }
            painter.text(TextFitting.shortened(painter, optionLabel(field, option), area[2] - textLeft - 4), textLeft, y + 2,
                    option.isEmpty() ? EditorColors.PANEL_TEXT_DIM : EditorColors.PANEL_TEXT);
            y += OPTION_HEIGHT;
        }
        if (options.size() > VISIBLE_OPTIONS) {
            int track = area[3] - area[1];
            int thumb = Math.max(8, track * VISIBLE_OPTIONS / options.size());
            int thumbTop = area[1] + (track - thumb) * optionScroll / Math.max(1, options.size() - VISIBLE_OPTIONS);
            painter.fill(area[2] - 2, thumbTop, area[2], thumbTop + thumb, EditorColors.PANEL_HOVER);
        }
    }

    @Override
    public boolean mousePressed(double x, double y, int button, int modifiers, boolean doubleClick) {
        if (open != null) {
            int[] area = optionsArea(open);
            if (inside(x, y, area)) {
                int index = optionScroll + (int) ((y - area[1] - 1) / OPTION_HEIGHT);
                List<String> options = options(open);
                if (index >= 0 && index < options.size()) choose(open, options.get(index));
            }
            open = null;
            return true;
        }
        if (inside(x, y, closeButton())) {
            host.close();
            return true;
        }
        if (inside(x, y, helpButton())) {
            showHelp = !showHelp;
            return true;
        }
        for (Field field : Field.values()) {
            if (inside(x, y, field(field)) && (field == Field.PROJECT || !projectId.isEmpty())) {
                open = field;
                optionScroll = Math.max(0, options(field).indexOf(field == Field.PROJECT ? projectId : pinName) - VISIBLE_OPTIONS / 2);
                return true;
            }
        }
        return true;
    }

    private void choose(Field field, String option) {
        if (field == Field.PROJECT) {
            if (option.equals(projectId)) return;
            projectId = option;
            pinName = "";
        } else {
            if (option.equals(pinName)) return;
            pinName = option;
        }
        host.choose(projectId, pinName);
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
        if (open != null) optionScroll = Math.max(0, optionScroll - (int) Math.signum(amount));
        return true;
    }

    @Override
    public boolean keyPressed(int keycode, int modifiers) {
        if (keycode == EditorInput.KEY_ESCAPE && open != null) {
            open = null;
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(int codepoint) {
        return false;
    }

    private static boolean inside(double x, double y, int[] area) {
        return x >= area[0] && x < area[2] && y >= area[1] && y < area[3];
    }
}
