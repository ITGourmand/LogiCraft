package io.github.itgourmand.logicraft.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.itgourmand.logicraft.client.SettingsScreens;

/** The settings button of LogiCraft in Mod Menu's list; Fabric never loads this class without Mod Menu. */
public final class LogiCraftModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SettingsScreens::create;
    }
}
