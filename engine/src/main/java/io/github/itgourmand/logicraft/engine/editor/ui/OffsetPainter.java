package io.github.itgourmand.logicraft.engine.editor.ui;

import java.util.List;

final class OffsetPainter implements Painter {
    private final Painter screen;
    private final int offsetX;
    private final int offsetY;
    private int transformDepth;

    OffsetPainter(Painter screen, int offsetX, int offsetY) {
        this.screen = screen;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
    }

    private int dx() {
        return transformDepth == 0 ? offsetX : 0;
    }

    private int dy() {
        return transformDepth == 0 ? offsetY : 0;
    }

    @Override
    public void fill(int x0, int y0, int x1, int y1, int argb) {
        screen.fill(x0 + dx(), y0 + dy(), x1 + dx(), y1 + dy(), argb);
    }

    @Override
    public void fill(float x0, float y0, float x1, float y1, int argb) {
        screen.fill(x0 + dx(), y0 + dy(), x1 + dx(), y1 + dy(), argb);
    }

    @Override
    public void text(String text, int x, int y, int argb) {
        screen.text(text, x + dx(), y + dy(), argb);
    }

    @Override
    public void blockTexture(String textureName, int x, int y, int size) {
        screen.blockTexture(textureName, x + dx(), y + dy(), size);
    }

    @Override
    public int textWidth(String text) {
        return screen.textWidth(text);
    }

    @Override
    public int lineHeight() {
        return screen.lineHeight();
    }

    // Clips are in untransformed pixels of the view, so they always move by the offset.
    @Override
    public void pushClip(int x0, int y0, int x1, int y1) {
        screen.pushClip(x0 + offsetX, y0 + offsetY, x1 + offsetX, y1 + offsetY);
    }

    @Override
    public void popClip() {
        screen.popClip();
    }

    @Override
    public void pushTransform(float translateX, float translateY, float scale) {
        screen.pushTransform(translateX + dx(), translateY + dy(), scale);
        transformDepth++;
    }

    @Override
    public void popTransform() {
        transformDepth--;
        screen.popTransform();
    }

    @Override
    public void tooltip(List<String> lines, int mouseX, int mouseY) {
        screen.tooltip(lines, mouseX + offsetX, mouseY + offsetY);
    }

    @Override
    public int realPixelsPerUnit() {
        return screen.realPixelsPerUnit();
    }
}
