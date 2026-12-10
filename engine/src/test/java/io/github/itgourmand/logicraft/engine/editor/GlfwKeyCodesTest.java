package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.editor.ui.EditorInput;
import io.github.itgourmand.logicraft.engine.editor.ui.GlfwKeyCodes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlfwKeyCodesTest {
    @Test
    void lettersBecomeLowerCaseSoShortcutsMatch() {
        assertEquals((int) 'a', GlfwKeyCodes.toEditorKeyCode('A'));
        assertEquals((int) 'z', GlfwKeyCodes.toEditorKeyCode('Z'));
        assertTrue(EditorInput.isLetter(GlfwKeyCodes.toEditorKeyCode('S'), 's'));
    }

    @Test
    void digitsAndPunctuationKeepTheirCharacter() {
        assertEquals((int) '1', GlfwKeyCodes.toEditorKeyCode('1'));
        assertEquals((int) '-', GlfwKeyCodes.toEditorKeyCode('-'));
        assertEquals((int) '=', GlfwKeyCodes.toEditorKeyCode('='));
        assertEquals((int) ' ', GlfwKeyCodes.toEditorKeyCode(' '));
    }

    @Test
    void editingAndNavigationKeysBecomeEditorKeys() {
        assertEquals(EditorInput.KEY_ESCAPE, GlfwKeyCodes.toEditorKeyCode(256));
        assertEquals(EditorInput.KEY_ENTER, GlfwKeyCodes.toEditorKeyCode(257));
        assertEquals(EditorInput.KEY_TAB, GlfwKeyCodes.toEditorKeyCode(258));
        assertEquals(EditorInput.KEY_BACKSPACE, GlfwKeyCodes.toEditorKeyCode(259));
        assertEquals(EditorInput.KEY_DELETE, GlfwKeyCodes.toEditorKeyCode(261));
        assertEquals(EditorInput.KEY_RIGHT, GlfwKeyCodes.toEditorKeyCode(262));
        assertEquals(EditorInput.KEY_LEFT, GlfwKeyCodes.toEditorKeyCode(263));
        assertEquals(EditorInput.KEY_DOWN, GlfwKeyCodes.toEditorKeyCode(264));
        assertEquals(EditorInput.KEY_UP, GlfwKeyCodes.toEditorKeyCode(265));
        assertEquals(EditorInput.KEY_HOME, GlfwKeyCodes.toEditorKeyCode(268));
        assertEquals(EditorInput.KEY_END, GlfwKeyCodes.toEditorKeyCode(269));
        assertEquals(EditorInput.KEY_PAD_MINUS, GlfwKeyCodes.toEditorKeyCode(333));
        assertEquals(EditorInput.KEY_PAD_PLUS, GlfwKeyCodes.toEditorKeyCode(334));
        assertEquals(EditorInput.KEY_PAD_ENTER, GlfwKeyCodes.toEditorKeyCode(335));
    }

    @Test
    void keysTheEditorIgnoresAreUnknown() {
        assertEquals(GlfwKeyCodes.UNKNOWN_KEY, GlfwKeyCodes.toEditorKeyCode(290));
        assertEquals(GlfwKeyCodes.UNKNOWN_KEY, GlfwKeyCodes.toEditorKeyCode(340));
        assertEquals(GlfwKeyCodes.UNKNOWN_KEY, GlfwKeyCodes.toEditorKeyCode(-1));
    }
}
