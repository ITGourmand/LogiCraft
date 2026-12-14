package io.github.itgourmand.logicraft.forge;

import io.github.itgourmand.logicraft.client.SettingsScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Loaded on the client only: the settings, opened from the button of the mods screen. */
final class LogiCraftForgeClient {
    private LogiCraftForgeClient() {
    }

    static void registerSettingsScreen(FMLJavaModLoadingContext context) {
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((Screen modListScreen) -> SettingsScreens.create(modListScreen)));
    }
}
