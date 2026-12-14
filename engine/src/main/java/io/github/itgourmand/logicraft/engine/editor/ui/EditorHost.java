package io.github.itgourmand.logicraft.engine.editor.ui;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface EditorHost {
    String translate(String key, Object... arguments);

    void saveProject(Map<String, String> files);

    void close();

    List<String> localCircuitFiles();

    /** A .circ file of the folder of imports, from its path in that folder: "adder.circ" or "library/adder.circ". */
    String readLocalCircuit(String relativePath) throws IOException;

    String localCircuitFolder();

    default EditorPreferences preferences() {
        return new EditorPreferences();
    }

    default void preferencesChanged(EditorPreferences preferences) {
    }

    /** Reads the color file again when the settings open, so a file edited by hand shows there. */
    default void reloadColors() {
    }

    /** Keeps the colors chosen in the settings: the whole color file, every color written out. */
    default void saveColors(String colorFileText) {
    }
}
