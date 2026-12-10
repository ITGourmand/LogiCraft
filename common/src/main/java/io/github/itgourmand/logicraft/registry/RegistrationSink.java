package io.github.itgourmand.logicraft.registry;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import java.util.function.Supplier;

public interface RegistrationSink {
    <T> void register(ResourceKey<? extends Registry<T>> registryKey, Identifier name, Supplier<T> factory);
}
