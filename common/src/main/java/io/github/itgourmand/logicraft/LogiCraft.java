package io.github.itgourmand.logicraft;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LogiCraft {
    public static final String MOD_ID = "logicraft";
    public static final String MOD_NAME = "LogiCraft";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_NAME);

    private LogiCraft() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
