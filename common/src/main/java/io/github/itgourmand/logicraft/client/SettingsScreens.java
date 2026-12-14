package io.github.itgourmand.logicraft.client;

import io.github.itgourmand.logicraft.engine.editor.ui.EditorPreferences;
import io.github.itgourmand.logicraft.engine.editor.ui.SettingsView;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** The settings screen as the mod lists open it: Mod Menu on Fabric, the mods screen on NeoForge and Forge. */
public final class SettingsScreens {
    private SettingsScreens() {
    }

    public static Screen create(Screen parent) {
        ListedHost host = new ListedHost();
        LogiCraftScreen screen = LogiCraftScreen.withoutBlock(Component.translatable("logicraft.settings.title"), new SettingsView(host), parent);
        host.screen = screen;
        return screen;
    }

    private static final class ListedHost implements SettingsView.Host {
        private LogiCraftScreen screen;

        @Override
        public String translate(String key, Object... arguments) {
            return I18n.get(key, arguments);
        }

        @Override
        public EditorPreferences preferences() {
            return EditorClient.preferences();
        }

        @Override
        public void preferencesChanged(EditorPreferences preferences) {
            EditorClient.savePreferences(preferences);
        }

        @Override
        public void reloadColors() {
            EditorClient.loadColors();
        }

        @Override
        public void saveColors(String colorFileText) {
            EditorClient.saveColors(colorFileText);
        }

        @Override
        public void close() {
            if (screen != null) screen.onClose();
        }
    }
}
