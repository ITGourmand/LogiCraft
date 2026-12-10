package io.github.itgourmand.logicraft.engine.editor.ui;

public interface ScreenView {
    void resize(int width, int height);

    void render(Painter painter, int mouseX, int mouseY, long nowMillis);

    boolean mousePressed(double x, double y, int button, int modifiers, boolean doubleClick);

    boolean mouseReleased(double x, double y, int button, int modifiers);

    boolean mouseDragged(double x, double y, int button, int modifiers);

    boolean mouseScrolled(double x, double y, double amount, int modifiers);

    boolean keyPressed(int keycode, int modifiers);

    boolean charTyped(int codepoint);

    default boolean isEditingText() {
        return false;
    }

    default int[] textFieldArea() {
        return new int[]{0, 0, 0, 0};
    }

    default boolean mayClose() {
        return true;
    }
}
