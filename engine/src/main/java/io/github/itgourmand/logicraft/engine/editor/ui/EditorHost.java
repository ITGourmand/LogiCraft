package io.github.itgourmand.logicraft.engine.editor.ui;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface EditorHost {
    String translate(String key, Object... arguments);

    void saveProject(Map<String, String> files);

    void close();

    List<String> localCircuitFiles();

    String readLocalCircuit(String fileName) throws IOException;

    String localCircuitFolder();

    default EditorPreferences preferences() {
        return new EditorPreferences();
    }

    default void preferencesChanged(EditorPreferences preferences) {
    }
}
