package io.github.itgourmand.logicraft.engine.editor.ui;

import java.util.function.Consumer;

public final class TextInput {
    private final StringBuilder text;
    private final int maximumLength;
    private final Consumer<String> onConfirm;
    private int caret;
    private long createdAtMillis = System.currentTimeMillis();
    private int[] lastArea = {0, 0, 0, 0};

    public TextInput(String initial, int maximumLength, Consumer<String> onConfirm) {
        this.text = new StringBuilder(initial);
        this.maximumLength = maximumLength;
        this.onConfirm = onConfirm;
        this.caret = initial.length();
    }

    public String text() {
        return text.toString();
    }

    public boolean keyPressed(int keycode) {
        switch (keycode) {
            case EditorInput.KEY_ENTER, EditorInput.KEY_PAD_ENTER -> {
                onConfirm.accept(text.toString());
                return true;
            }
            case EditorInput.KEY_ESCAPE -> {
                return true;
            }
            case EditorInput.KEY_BACKSPACE -> {
                int start = characterBefore(caret);
                text.delete(start, caret);
                caret = start;
            }
            case EditorInput.KEY_DELETE -> text.delete(caret, characterAfter(caret));
            case EditorInput.KEY_LEFT -> caret = characterBefore(caret);
            case EditorInput.KEY_RIGHT -> caret = characterAfter(caret);
            case EditorInput.KEY_HOME -> caret = 0;
            case EditorInput.KEY_END -> caret = text.length();
            default -> {
            }
        }
        return false;
    }

    public void charTyped(int codepoint) {
        boolean writable = Character.isValidCodePoint(codepoint) && !Character.isISOControl(codepoint)
                && (codepoint > Character.MAX_SURROGATE || codepoint < Character.MIN_SURROGATE);
        if (!writable) return;
        String typed = new String(Character.toChars(codepoint));
        if (text.length() + typed.length() > maximumLength) return;
        text.insert(caret, typed);
        caret += typed.length();
    }

    // A character such as an emoji takes two Java chars: the caret never stops between them.
    private int characterBefore(int index) {
        return index <= 0 ? 0 : text.offsetByCodePoints(index, -1);
    }

    private int characterAfter(int index) {
        return index >= text.length() ? text.length() : text.offsetByCodePoints(index, 1);
    }

    public int[] lastArea() {
        return lastArea.clone();
    }

    public void draw(Painter painter, int x, int y, int width, int height, int textColor) {
        lastArea = new int[]{x, y, width, height};
        painter.fill(x, y, x + width, y + height, 0xFF0B0C0F);
        painter.fill(x, y + height - 1, x + width, y + height, EditorColors.PANEL_ACTIVE);
        String before = text.substring(0, caret);
        int textY = y + (height - painter.lineHeight()) / 2 + 1;
        int scroll = Math.max(0, painter.textWidth(before) - (width - 6));
        painter.pushClip(x + 1, y, x + width - 1, y + height);
        painter.text(text.toString(), x + 3 - scroll, textY, textColor);
        boolean caretVisible = ((System.currentTimeMillis() - createdAtMillis) / 500) % 2 == 0;
        if (caretVisible) {
            int caretX = x + 3 - scroll + painter.textWidth(before);
            painter.fill(caretX, textY - 1, caretX + 1, textY + painter.lineHeight() - 1, textColor);
        }
        painter.popClip();
    }
}
