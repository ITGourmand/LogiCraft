package io.github.itgourmand.logicraft.forge;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.client.EditorClient;
import io.github.itgourmand.logicraft.command.LogiCraftCommands;
import io.github.itgourmand.logicraft.project.ProjectSessions;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import io.github.itgourmand.logicraft.registry.LogiCraftContent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.registries.RegisterEvent;

@Mod(LogiCraft.MOD_ID)
public final class LogiCraftForge {
    public LogiCraftForge(FMLJavaModLoadingContext context) {
        BusGroup modBusGroup = context.getModBusGroup();
        RegisterEvent.getBus(modBusGroup).addListener(event -> LogiCraftContent.registerFor(event.getRegistryKey(), event::register));
        BuildCreativeModeTabContentsEvent.BUS.addListener(event -> {
            if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) LogiCraftContent.creativeItems().forEach(event::accept);
        });
        RegisterCommandsEvent.BUS.addListener(event -> LogiCraftCommands.register(event.getDispatcher()));
        ForgePlatformHelper.editorChannel = createEditorChannel();
        if (FMLEnvironment.dist == Dist.CLIENT) LogiCraftForgeClient.registerSettingsScreen(context);
        LogiCraft.LOG.info("LogiCraft ready on Forge");
    }

    private static Channel<CustomPacketPayload> createEditorChannel() {
        return ChannelBuilder.named(LogiCraft.id("editor"))
                .networkProtocolVersion(2)
                .payloadChannel()
                .play()
                .clientbound()
                .addMain(EditorPayloads.OpenPart.TYPE, EditorPayloads.OpenPart.STREAM_CODEC, (payload, context) -> EditorClient.receiveOpenPart(payload))
                .addMain(EditorPayloads.LiveState.TYPE, EditorPayloads.LiveState.STREAM_CODEC, (payload, context) -> EditorClient.receiveLiveState(payload))
                .addMain(EditorPayloads.Feedback.TYPE, EditorPayloads.Feedback.STREAM_CODEC, (payload, context) -> EditorClient.receiveFeedback(payload))
                .serverbound()
                .addMain(EditorPayloads.SavePart.TYPE, EditorPayloads.SavePart.STREAM_CODEC,
                        (payload, context) -> ProjectSessions.receiveSavePart(payload, context.getSender()))
                .addMain(EditorPayloads.Action.TYPE, EditorPayloads.Action.STREAM_CODEC,
                        (payload, context) -> ProjectSessions.receiveAction(payload, context.getSender()))
                .build();
    }
}
