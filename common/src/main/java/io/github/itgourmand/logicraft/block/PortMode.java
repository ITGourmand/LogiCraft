package io.github.itgourmand.logicraft.block;

import net.minecraft.util.StringRepresentable;

public enum PortMode implements StringRepresentable {
    BLANK("blank"),
    INPUT("input"),
    OUTPUT("output");

    private final String serializedName;

    PortMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}
