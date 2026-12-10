package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.editor.ComponentKind;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

public final class EditorPreferences {
    private static final int MAXIMUM_VALUE_LENGTH = 64;

    private boolean autosave = true;
    private boolean fullscreen;
    private final Map<String, Map<String, String>> lastAttributes = new TreeMap<>();

    public boolean autosave() {
        return autosave;
    }

    public void setAutosave(boolean enabled) {
        autosave = enabled;
    }

    public boolean fullscreen() {
        return fullscreen;
    }

    public void setFullscreen(boolean enabled) {
        fullscreen = enabled;
    }

    public Map<String, String> attributesFor(ComponentKind kind) {
        return Map.copyOf(lastAttributes.getOrDefault(kind.id(), Map.of()));
    }

    public boolean remember(ComponentKind kind, String attribute, String value) {
        if (!isRemembered(attribute) || value == null || value.length() > MAXIMUM_VALUE_LENGTH || kind.attribute(attribute).isEmpty()) return false;
        Map<String, String> attributes = lastAttributes.computeIfAbsent(kind.id(), ignored -> new LinkedHashMap<>());
        return !value.equals(attributes.put(attribute, value));
    }

    private static boolean isRemembered(String attribute) {
        return !attribute.equals("label") && !attribute.equals("text");
    }

    public String serialize() {
        StringBuilder text = new StringBuilder("autosave=").append(autosave).append('\n');
        text.append("fullscreen=").append(fullscreen).append('\n');
        for (Map.Entry<String, Map<String, String>> kind : lastAttributes.entrySet()) {
            for (Map.Entry<String, String> attribute : kind.getValue().entrySet()) {
                text.append("attribute.").append(kind.getKey()).append('.').append(attribute.getKey()).append('=')
                        .append(attribute.getValue().replace("\n", " ")).append('\n');
            }
        }
        return text.toString();
    }

    public static EditorPreferences parse(String text) {
        EditorPreferences preferences = new EditorPreferences();
        if (text == null) return preferences;
        for (String line : text.split("\n")) {
            int equals = line.indexOf('=');
            if (equals <= 0) continue;
            String key = line.substring(0, equals).trim();
            String value = line.substring(equals + 1).trim();
            if (key.equals("autosave")) {
                preferences.autosave = !value.equalsIgnoreCase("false");
            } else if (key.equals("fullscreen")) {
                preferences.fullscreen = value.equalsIgnoreCase("true");
            } else if (key.startsWith("attribute.")) {
                String rest = key.substring("attribute.".length());
                int dot = rest.indexOf('.');
                if (dot <= 0 || dot == rest.length() - 1 || value.length() > MAXIMUM_VALUE_LENGTH) continue;
                String attribute = rest.substring(dot + 1);
                if (!isRemembered(attribute)) continue;
                preferences.lastAttributes.computeIfAbsent(rest.substring(0, dot), ignored -> new LinkedHashMap<>()).put(attribute, value);
            }
        }
        return preferences;
    }
}
