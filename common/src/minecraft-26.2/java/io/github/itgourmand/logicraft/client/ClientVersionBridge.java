package io.github.itgourmand.logicraft.client;

import io.github.itgourmand.logicraft.engine.editor.ui.GlfwKeyCodes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

final class ClientVersionBridge {
    private ClientVersionBridge() {
    }

    static Screen currentScreen() {
        return Minecraft.getInstance().gui.screen();
    }

    static void showScreen(Screen screen) {
        Minecraft.getInstance().gui.setScreen(screen);
    }

    static int editorKeyCode(KeyEvent event) {
        return GlfwKeyCodes.toEditorKeyCode(event.key());
    }
}
