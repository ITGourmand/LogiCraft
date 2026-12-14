package io.github.itgourmand.logicraft.engine.editor.ui;

import java.util.List;

public interface Painter {
    void fill(int x0, int y0, int x1, int y1, int argb);

    default void fill(float x0, float y0, float x1, float y1, int argb) {
        fill(Math.round(x0), Math.round(y0), Math.round(x1), Math.round(y1), argb);
    }

    void text(String text, int x, int y, int argb);

    int textWidth(String text);

    void blockTexture(String textureName, int x, int y, int size);

    int lineHeight();

    void pushClip(int x0, int y0, int x1, int y1);

    void popClip();

    void pushTransform(float translateX, float translateY, float scale);

    void popTransform();

    void tooltip(List<String> lines, int mouseX, int mouseY);

    /** How many of the screen's real pixels one unit of this painter covers, across and down. */
    default int realPixelsPerUnit() {
        return 1;
    }
}
