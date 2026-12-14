package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.catalog.MinimalVariant;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec;
import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class GuidePanel {
    enum Tab {HELP, COMPONENTS}

    private static final int HEADER_HEIGHT = 15;
    private static final int LIST_ROW_HEIGHT = 11;
    private static final int MAXIMUM_HELP_LINES = 30;
    private static final CircuitDocument PREVIEW_DOCUMENT = CircuitDocument.empty();

    private record ListRow(ComponentKind.Category category, ComponentKind kind) {
    }

    private final EditorHost host;
    private boolean open;
    private Tab tab = Tab.HELP;
    private ComponentKind selected = ComponentPalette.INPUT_PIN;
    private int listScroll;
    private int textScroll;
    private final int[] tabLeft = new int[Tab.values().length];
    private final int[] tabRight = new int[Tab.values().length];
    private int left;
    private int top;
    private int right;
    private int bottom;

    GuidePanel(EditorHost host) {
        this.host = host;
    }

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    void open(ComponentKind kind) {
        open = true;
        textScroll = 0;
        if (kind == null) {
            tab = Tab.HELP;
            return;
        }
        tab = Tab.COMPONENTS;
        selected = kind;
        scrollListTo(kind);
    }

    boolean contains(double x, double y) {
        return open && x >= left && x < right && y >= top && y < bottom;
    }

    void render(Painter painter, int areaLeft, int areaTop, int areaRight, int areaBottom, int mouseX, int mouseY) {
        left = areaLeft;
        top = areaTop;
        right = areaRight;
        bottom = areaBottom;
        painter.fill(left, top, right, bottom, EditorColors.PANEL);
        painter.fill(left, top, right, top + HEADER_HEIGHT, EditorColors.PANEL_LIGHT);
        painter.fill(left, top + HEADER_HEIGHT - 1, right, top + HEADER_HEIGHT, EditorColors.PANEL_BORDER);
        int textY = top + (HEADER_HEIGHT - painter.lineHeight()) / 2 + 1;
        Icons.draw(painter, "help", left + 4, top + 3, EditorColors.PANEL_ACCENT);
        int x = left + 17;
        for (Tab candidate : Tab.values()) {
            String label = host.translate("logicraft.editor.guide.tab." + candidate.name().toLowerCase(Locale.ROOT));
            int labelWidth = painter.textWidth(label);
            tabLeft[candidate.ordinal()] = x - 4;
            tabRight[candidate.ordinal()] = x + labelWidth + 4;
            boolean active = candidate == tab;
            boolean hovered = mouseY >= top && mouseY < top + HEADER_HEIGHT && mouseX >= x - 4 && mouseX < x + labelWidth + 4;
            if (active || hovered) painter.fill(x - 4, top + 1, x + labelWidth + 4, top + HEADER_HEIGHT - 1, active ? EditorColors.PANEL_ACTIVE : EditorColors.PANEL_HOVER);
            painter.text(label, x, textY, EditorColors.PANEL_TEXT);
            x += labelWidth + 12;
        }
        int closeLeft = right - Icons.SIZE - 6;
        if (mouseY >= top && mouseY < top + HEADER_HEIGHT && mouseX >= closeLeft - 3 && mouseX < right) {
            painter.fill(closeLeft - 3, top + 1, right - 1, top + HEADER_HEIGHT - 1, EditorColors.PANEL_HOVER);
        }
        Icons.draw(painter, "close", closeLeft, top + 3, EditorColors.PANEL_TEXT);
        if (tab == Tab.COMPONENTS) renderComponents(painter, mouseX, mouseY);
        else renderHelp(painter);
    }

    private int listRight() {
        return left + Math.max(80, Math.min(130, (right - left) / 3));
    }

    private List<ListRow> listRows() {
        List<ListRow> rows = new ArrayList<>();
        for (ComponentKind.Category category : ComponentKind.Category.values()) {
            rows.add(new ListRow(category, null));
            for (ComponentKind kind : ComponentPalette.kindsIn(category)) rows.add(new ListRow(category, kind));
        }
        return rows;
    }

    private void renderComponents(Painter painter, int mouseX, int mouseY) {
        int listTop = top + HEADER_HEIGHT;
        int listRight = listRight();
        painter.fill(listRight - 1, listTop, listRight, bottom, EditorColors.PANEL_BORDER);
        List<ListRow> rows = listRows();
        int contentHeight = rows.size() * LIST_ROW_HEIGHT;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, contentHeight - (bottom - listTop))));
        painter.pushClip(left, listTop, listRight - 1, bottom);
        int y = listTop - listScroll;
        for (ListRow row : rows) {
            int textY = y + (LIST_ROW_HEIGHT - painter.lineHeight()) / 2 + 1;
            if (y + LIST_ROW_HEIGHT >= listTop && y <= bottom) {
                if (row.kind() == null) {
                    String name = host.translate("logicraft.category." + row.category().name().toLowerCase(Locale.ROOT));
                    painter.text(TextFitting.shortened(painter, name, listRight - left - 8), left + 4, textY, EditorColors.PANEL_ACCENT);
                } else {
                    boolean chosen = row.kind() == selected;
                    boolean hovered = mouseX >= left && mouseX < listRight - 1 && mouseY >= Math.max(y, listTop) && mouseY < y + LIST_ROW_HEIGHT;
                    if (chosen || hovered) painter.fill(left, y, listRight - 1, y + LIST_ROW_HEIGHT, chosen ? EditorColors.PANEL_ACTIVE : EditorColors.PANEL_HOVER);
                    painter.text(TextFitting.shortened(painter, host.translate(row.kind().translationKey()), listRight - left - 16), left + 10, textY, EditorColors.PANEL_TEXT);
                }
            }
            y += LIST_ROW_HEIGHT;
        }
        painter.popClip();

        int pageLeft = listRight + 8;
        int pageRight = right - 8;
        int pageWidth = pageRight - pageLeft;
        if (pageWidth < 40) return;
        painter.pushClip(listRight, listTop, right, bottom);
        int lineHeight = painter.lineHeight() + 1;
        int lineY = listTop + 6 - textScroll;
        painter.text(TextFitting.shortened(painter, host.translate(selected.translationKey()), pageWidth), pageLeft, lineY, EditorColors.PANEL_ACCENT);
        lineY += lineHeight;
        String origin = CircProject.LOGICRAFT_LIBRARY.equals(selected.libraryDescriptor())
                ? host.translate("logicraft.editor.guide.only_logicraft") : "Logisim: " + selected.logisimName();
        painter.text(TextFitting.shortened(painter, origin, pageWidth), pageLeft, lineY, EditorColors.PANEL_TEXT_DIM);
        lineY += lineHeight + 3;
        int previewHeight = 64;
        renderPreview(painter, pageLeft, lineY, pageRight, lineY + previewHeight);
        lineY += previewHeight + 6;
        lineY = renderParagraph(painter, host.translate("logicraft.guide." + selected.id()), pageLeft, lineY, pageWidth, EditorColors.PANEL_TEXT) + 4;
        if (selected.attribute(MinimalVariant.ATTRIBUTE).isPresent()) {
            lineY = renderParagraph(painter, host.translate("logicraft.guide.minimal." + selected.id()), pageLeft, lineY, pageWidth, EditorColors.PANEL_TEXT) + 4;
        }
        List<String> settings = new ArrayList<>();
        for (AttributeSpec spec : selected.editableAttributes()) settings.add(host.translate("logicraft.attribute." + spec.name()));
        if (!settings.isEmpty()) {
            lineY = renderParagraph(painter, host.translate("logicraft.editor.guide.settings", String.join(", ", settings)), pageLeft, lineY, pageWidth,
                    EditorColors.PANEL_TEXT_DIM) + 4;
        }
        painter.popClip();
    }

    private void renderPreview(Painter painter, int boxLeft, int boxTop, int boxRight, int boxBottom) {
        painter.fill(boxLeft, boxTop, boxRight, boxBottom, EditorColors.CANVAS);
        CircComponent component = selected.create(new GridPoint(0, 0), selected.isPin() ? Map.of("label", "") : Map.of());
        Box body = PREVIEW_DOCUMENT.boundsOf(component);
        for (GridPoint port : PREVIEW_DOCUMENT.portsOf(component)) body = body.include(port);
        float scale = Math.min(2.5f, Math.min((boxRight - boxLeft - 16f) / Math.max(10, body.width()), (boxBottom - boxTop - 12f) / Math.max(10, body.height())));
        painter.pushClip(boxLeft, boxTop, boxRight, boxBottom);
        float centerX = (boxLeft + boxRight) / 2f;
        float centerY = (boxTop + boxBottom) / 2f;
        painter.pushTransform(centerX - (body.x() + body.width() / 2f) * scale, centerY - (body.y() + body.height() / 2f) * scale, scale);
        new CircuitPainter(painter, point -> LocationReading.ABSENT, 1f / scale).component(PREVIEW_DOCUMENT, component, false, selected.logisimName());
        painter.popTransform();
        painter.popClip();
    }

    private void renderHelp(Painter painter) {
        int pageTop = top + HEADER_HEIGHT;
        painter.pushClip(left, pageTop, right, bottom);
        int lineY = pageTop + 6 - textScroll;
        for (int index = 1; index <= MAXIMUM_HELP_LINES; index++) {
            String key = "logicraft.editor.help." + index;
            String line = host.translate(key);
            if (line.equals(key)) continue;
            painter.fill(left + 8, lineY + 3, left + 10, lineY + 5, EditorColors.PANEL_ACCENT);
            lineY = renderParagraph(painter, line, left + 14, lineY, right - left - 22, EditorColors.PANEL_TEXT) + 3;
        }
        painter.popClip();
    }

    private static int renderParagraph(Painter painter, String text, int x, int y, int maxWidth, int color) {
        int lineHeight = painter.lineHeight() + 1;
        for (String line : wrap(painter, text, maxWidth)) {
            painter.text(line, x, y, color);
            y += lineHeight;
        }
        return y;
    }

    // Words too long for a line are broken too: Chinese and Japanese texts have no spaces.
    static List<String> wrap(Painter painter, String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (painter.textWidth(candidate) <= maxWidth) {
                    line = new StringBuilder(candidate);
                    continue;
                }
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder();
                }
                for (int index = 0; index < word.length(); ) {
                    String character = new String(Character.toChars(word.codePointAt(index)));
                    if (!line.isEmpty() && painter.textWidth(line + character) > maxWidth) {
                        lines.add(line.toString());
                        line = new StringBuilder();
                    }
                    line.append(character);
                    index += character.length();
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }

    boolean mousePressed(double x, double y) {
        if (!contains(x, y)) return false;
        if (y < top + HEADER_HEIGHT) {
            if (x >= right - Icons.SIZE - 9) {
                open = false;
                return true;
            }
            for (Tab candidate : Tab.values()) {
                if (x >= tabLeft[candidate.ordinal()] && x < tabRight[candidate.ordinal()]) {
                    tab = candidate;
                    textScroll = 0;
                }
            }
            return true;
        }
        if (tab == Tab.COMPONENTS && x < listRight()) {
            int index = (int) ((y - top - HEADER_HEIGHT + listScroll) / LIST_ROW_HEIGHT);
            List<ListRow> rows = listRows();
            if (index >= 0 && index < rows.size() && rows.get(index).kind() != null) {
                selected = rows.get(index).kind();
                textScroll = 0;
            }
        }
        return true;
    }

    void mouseScrolled(double x, double amount) {
        int step = (int) Math.signum(amount) * 22;
        if (tab == Tab.COMPONENTS && x < listRight()) listScroll = Math.max(0, listScroll - step);
        else textScroll = Math.max(0, Math.min(2000, textScroll - step));
    }

    private void scrollListTo(ComponentKind kind) {
        List<ListRow> rows = listRows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).kind() == kind) {
                int rowTop = index * LIST_ROW_HEIGHT;
                int visible = Math.max(LIST_ROW_HEIGHT, bottom - top - HEADER_HEIGHT);
                if (rowTop < listScroll || rowTop + LIST_ROW_HEIGHT > listScroll + visible) listScroll = Math.max(0, rowTop - visible / 2);
                return;
            }
        }
    }
}
