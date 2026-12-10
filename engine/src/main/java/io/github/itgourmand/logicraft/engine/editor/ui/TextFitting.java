package io.github.itgourmand.logicraft.engine.editor.ui;

final class TextFitting {
    static final String ELLIPSIS = "…";

    private TextFitting() {
    }

    static String shortened(Painter painter, String text, int maximumWidth) {
        if (maximumWidth <= 0) return "";
        if (painter.textWidth(text) <= maximumWidth) return text;
        int end = text.length();
        while (end > 0) {
            end = text.offsetByCodePoints(end, -1);
            String candidate = text.substring(0, end) + ELLIPSIS;
            if (painter.textWidth(candidate) <= maximumWidth) return candidate;
        }
        return painter.textWidth(ELLIPSIS) <= maximumWidth ? ELLIPSIS : "";
    }
}
