package io.github.itgourmand.logicraft.neoforge;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.client.EditorClient;
import io.github.itgourmand.logicraft.command.LogiCraftCommands;
import io.github.itgourmand.logicraft.project.ProjectSessions;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import io.github.itgourmand.logicraft.registry.LogiCraftContent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(LogiCraft.MOD_ID)
public final class LogiCraftNeoForge {
    public LogiCraftNeoForge(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event -> LogiCraftContent.registerFor(event.getRegistryKey(), event::register));
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) LogiCraftContent.creativeItems().forEach(event::accept);
        });
        modBus.addListener(RegisterPayloadHandlersEvent.class, LogiCraftNeoForge::registerEditorPayloads);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> LogiCraftCommands.register(event.getDispatcher()));
        LogiCraft.LOG.info("LogiCraft ready on NeoForge");
    }

    private static void registerEditorPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToClient(EditorPayloads.OpenPart.TYPE, EditorPayloads.OpenPart.STREAM_CODEC, (payload, context) -> EditorClient.receiveOpenPart(payload));
        registrar.playToClient(EditorPayloads.LiveState.TYPE, EditorPayloads.LiveState.STREAM_CODEC, (payload, context) -> EditorClient.receiveLiveState(payload));
        registrar.playToClient(EditorPayloads.Feedback.TYPE, EditorPayloads.Feedback.STREAM_CODEC, (payload, context) -> EditorClient.receiveFeedback(payload));
        registrar.playToServer(EditorPayloads.SavePart.TYPE, EditorPayloads.SavePart.STREAM_CODEC,
                (payload, context) -> ProjectSessions.receiveSavePart(payload, (ServerPlayer) context.player()));
        registrar.playToServer(EditorPayloads.Action.TYPE, EditorPayloads.Action.STREAM_CODEC,
                (payload, context) -> ProjectSessions.receiveAction(payload, (ServerPlayer) context.player()));
    }
}
