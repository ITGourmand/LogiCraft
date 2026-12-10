package io.github.itgourmand.logicraft.engine.editor.ui;

public final class EditorInput {
    public static final int BUTTON_LEFT = 0;
    public static final int BUTTON_RIGHT = 1;
    public static final int BUTTON_MIDDLE = 2;

    public static final int SHIFT = 1;
    public static final int CONTROL = 2;
    public static final int ALT = 4;

    private static final int SCANCODE_MASK = 1 << 30;

    public static final int KEY_BACKSPACE = 0x08;
    public static final int KEY_TAB = 0x09;
    public static final int KEY_ENTER = 0x0D;
    public static final int KEY_ESCAPE = 0x1B;
    public static final int KEY_DELETE = 0x7F;
    public static final int KEY_RIGHT = SCANCODE_MASK | 79;
    public static final int KEY_LEFT = SCANCODE_MASK | 80;
    public static final int KEY_DOWN = SCANCODE_MASK | 81;
    public static final int KEY_UP = SCANCODE_MASK | 82;
    public static final int KEY_HOME = SCANCODE_MASK | 74;
    public static final int KEY_END = SCANCODE_MASK | 77;
    public static final int KEY_PAD_MINUS = SCANCODE_MASK | 86;
    public static final int KEY_PAD_PLUS = SCANCODE_MASK | 87;
    public static final int KEY_PAD_ENTER = SCANCODE_MASK | 88;

    private EditorInput() {
    }

    public static boolean isLetter(int keycode, char letter) {
        return keycode == Character.toLowerCase(letter);
    }

    public static boolean hasCommand(int modifiers) {
        return (modifiers & CONTROL) != 0;
    }

    public static boolean hasShift(int modifiers) {
        return (modifiers & SHIFT) != 0;
    }
}
