package io.github.itgourmand.logicraft.fabric;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.command.LogiCraftCommands;
import io.github.itgourmand.logicraft.project.ProjectSessions;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import io.github.itgourmand.logicraft.registry.LogiCraftContent;
import io.github.itgourmand.logicraft.registry.RegistrationSink;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;

import java.util.Map;
import java.util.function.Supplier;

public final class LogiCraftFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        LogiCraftContent.registerEverything(new ImmediateRegistration());
        registerEditorPayloads();
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> LogiCraftCommands.register(dispatcher));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS)
                .register(output -> LogiCraftContent.creativeItems().forEach(output::accept));
        LogiCraft.LOG.info("LogiCraft ready on Fabric");
    }

    private static void registerEditorPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(EditorPayloads.OpenPart.TYPE, EditorPayloads.OpenPart.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EditorPayloads.LiveState.TYPE, EditorPayloads.LiveState.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EditorPayloads.Feedback.TYPE, EditorPayloads.Feedback.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EditorPayloads.SavePart.TYPE, EditorPayloads.SavePart.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EditorPayloads.Action.TYPE, EditorPayloads.Action.STREAM_CODEC);
        ServerPlayNetworking.registerGlobalReceiver(EditorPayloads.SavePart.TYPE, (payload, context) -> ProjectSessions.receiveSavePart(payload, context.player()));
        ServerPlayNetworking.registerGlobalReceiver(EditorPayloads.Action.TYPE, (payload, context) -> ProjectSessions.receiveAction(payload, context.player()));
    }

    private static final class ImmediateRegistration implements RegistrationSink {
        private static final Map<ResourceKey<?>, Registry<?>> REGISTRIES = Map.of(
                Registries.DATA_COMPONENT_TYPE, BuiltInRegistries.DATA_COMPONENT_TYPE,
                Registries.BLOCK, BuiltInRegistries.BLOCK,
                Registries.ITEM, BuiltInRegistries.ITEM,
                Registries.BLOCK_ENTITY_TYPE, BuiltInRegistries.BLOCK_ENTITY_TYPE);

        @Override
        @SuppressWarnings("unchecked")
        public <T> void register(ResourceKey<? extends Registry<T>> registryKey, Identifier name, Supplier<T> factory) {
            Registry<T> registry = (Registry<T>) REGISTRIES.get(registryKey);
            if (registry == null) throw new IllegalArgumentException("Unexpected registry " + registryKey);
            Registry.register(registry, name, factory.get());
        }
    }
}
