package io.github.itgourmand.logicraft.engine.editor.ui;

public final class GlfwKeyCodes {
    public static final int UNKNOWN_KEY = 0;

    private static final int GLFW_FIRST_PRINTABLE_KEY = 32;
    private static final int GLFW_LAST_PRINTABLE_KEY = 96;
    private static final int GLFW_KEY_A = 65;
    private static final int GLFW_KEY_Z = 90;
    private static final int GLFW_KEY_ESCAPE = 256;
    private static final int GLFW_KEY_ENTER = 257;
    private static final int GLFW_KEY_TAB = 258;
    private static final int GLFW_KEY_BACKSPACE = 259;
    private static final int GLFW_KEY_DELETE = 261;
    private static final int GLFW_KEY_RIGHT = 262;
    private static final int GLFW_KEY_LEFT = 263;
    private static final int GLFW_KEY_DOWN = 264;
    private static final int GLFW_KEY_UP = 265;
    private static final int GLFW_KEY_HOME = 268;
    private static final int GLFW_KEY_END = 269;
    private static final int GLFW_KEY_KEYPAD_SUBTRACT = 333;
    private static final int GLFW_KEY_KEYPAD_ADD = 334;
    private static final int GLFW_KEY_KEYPAD_ENTER = 335;

    private GlfwKeyCodes() {
    }

    public static int toEditorKeyCode(int glfwKey) {
        if (glfwKey >= GLFW_KEY_A && glfwKey <= GLFW_KEY_Z) return Character.toLowerCase(glfwKey);
        if (glfwKey >= GLFW_FIRST_PRINTABLE_KEY && glfwKey <= GLFW_LAST_PRINTABLE_KEY) return glfwKey;
        return switch (glfwKey) {
            case GLFW_KEY_ESCAPE -> EditorInput.KEY_ESCAPE;
            case GLFW_KEY_ENTER -> EditorInput.KEY_ENTER;
            case GLFW_KEY_TAB -> EditorInput.KEY_TAB;
            case GLFW_KEY_BACKSPACE -> EditorInput.KEY_BACKSPACE;
            case GLFW_KEY_DELETE -> EditorInput.KEY_DELETE;
            case GLFW_KEY_RIGHT -> EditorInput.KEY_RIGHT;
            case GLFW_KEY_LEFT -> EditorInput.KEY_LEFT;
            case GLFW_KEY_DOWN -> EditorInput.KEY_DOWN;
            case GLFW_KEY_UP -> EditorInput.KEY_UP;
            case GLFW_KEY_HOME -> EditorInput.KEY_HOME;
            case GLFW_KEY_END -> EditorInput.KEY_END;
            case GLFW_KEY_KEYPAD_SUBTRACT -> EditorInput.KEY_PAD_MINUS;
            case GLFW_KEY_KEYPAD_ADD -> EditorInput.KEY_PAD_PLUS;
            case GLFW_KEY_KEYPAD_ENTER -> EditorInput.KEY_PAD_ENTER;
            default -> UNKNOWN_KEY;
        };
    }
}
