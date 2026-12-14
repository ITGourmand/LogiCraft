package io.github.itgourmand.logicraft.neoforge;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.client.SettingsScreens;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** The client side of LogiCraft: its settings, opened from the button of the mods screen. */
@Mod(value = LogiCraft.MOD_ID, dist = Dist.CLIENT)
public final class LogiCraftNeoForgeClient {
    public LogiCraftNeoForgeClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, modListScreen) -> SettingsScreens.create(modListScreen));
    }
}
